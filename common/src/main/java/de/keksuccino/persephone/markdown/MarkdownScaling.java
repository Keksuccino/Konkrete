package de.keksuccino.persephone.markdown;

import de.keksuccino.persephone.window.GuiScale;
import org.jetbrains.annotations.NotNull;
import org.joml.Matrix3x2fc;
import java.util.function.DoubleSupplier;

/**
 * Turns the sizes and positions of a {@link MarkdownRenderer} into what gets drawn: it scales the sizes of the style with the text,
 * and it rounds text scales and positions to whole screen pixels where the style asks for that.
 *
 * <p>Rounding needs to know how many screen pixels a GUI pixel covers and where the pose puts the origin. The pose is only known while rendering, so sizes that get asked for before the first frame
 * are the ones for a pose that doesn't scale. The renderer lays out its lines again when the scale changed.</p>
 */
final class MarkdownScaling {

    /** Rotating a pose changes its scale by tiny amounts, which must not cause a new layout in every frame of an animation. */
    private static final float SCALE_TOLERANCE = 1.0E-4F;

    private final MarkdownRenderer renderer;
    /** Tests replace it, because the GUI scale belongs to the window. */
    @NotNull
    DoubleSupplier guiScale = GuiScale::get;
    /** What the pose of the last frame did. */
    private float poseScale = 1.0F;
    private float poseTranslationX = 0.0F;
    private float poseTranslationY = 0.0F;
    /** Screen pixels per GUI pixel, with the scale of the pose. */
    private float renderScale = 1.0F;

    MarkdownScaling(@NotNull MarkdownRenderer renderer) {
        this.renderer = renderer;
    }

    /**
     * Has to run at the start of every frame, before anything gets measured or positioned.
     */
    void updatePose(@NotNull Matrix3x2fc pose) {
        float scaleX = (float) Math.hypot(pose.m00(), pose.m01());
        float scaleY = (float) Math.hypot(pose.m10(), pose.m11());
        this.poseScale = (Math.abs(scaleX - scaleY) < SCALE_TOLERANCE) ? scaleX : ((scaleX + scaleY) * 0.5F);
        this.poseTranslationX = pose.m20();
        this.poseTranslationY = pose.m21();
    }

    /**
     * Reads the scale things get rendered with right now.
     *
     * @return If the scale changed in a way that changes the size of text, which makes the lines outdated.
     */
    boolean updateRenderScale() {
        float scale = this.guiScale() * this.poseScale;
        if (!Float.isFinite(scale) || (scale <= 0.0F) || (Math.abs(scale - this.renderScale) <= (this.renderScale * SCALE_TOLERANCE))) return false;
        this.renderScale = scale;
        return this.renderer.style.snapTextScale.get();
    }

    /**
     * Returns the GUI scale the renderer gets drawn at, without what the pose scales on top of it.
     */
    float guiScale() {
        return (float) this.guiScale.getAsDouble();
    }

    /**
     * Returns the scale of text whose size is the given factor of the size of normal text.
     */
    float textScale(float factor) {
        float scale = factor * this.renderer.textScale;
        if (!Float.isFinite(scale) || (scale <= 0.0F)) return 0.0F;
        if (!this.renderer.style.snapTextScale.get()) return scale;
        // One pixel of the font covers at least one screen pixel, and never a fraction of one
        return Math.max(1, Math.round(scale * this.renderScale)) / this.renderScale;
    }

    /**
     * Returns the scale of normal text. The sizes in the style are in pixels of normal text, so this is also how many GUI pixels one of these pixels has, without the scale of the pose.
     */
    float bodyScale() {
        return this.textScale(1.0F);
    }

    /**
     * Converts a size of the style to GUI pixels, for things that belong to the letters and grow with them in every look, like an indent. Use {@link #sized(float)} for the space around the text.
     */
    float scaled(float size) {
        return size * this.bodyScale();
    }

    /**
     * Converts a size of the style to GUI pixels, for things that only grow with the text if {@link de.keksuccino.persephone.markdown.style.MarkdownStyle#scaleSizesWithText} is on, like the padding
     * and the line spacing. If it's off, the size stays the same. Use {@link #scaled(float)} for things that belong to the letters.
     */
    float sized(float size) {
        return this.renderer.style.scaleSizesWithText.get() ? (size * this.bodyScale()) : size;
    }

    float padding() {
        return this.sized(this.renderer.style.padding.get());
    }

    float lineSpacing() {
        return this.sized(this.renderer.style.lineSpacing.get());
    }

    /**
     * Returns the distance rounded down to whole pixels of the style, if the style rounds positions.<br>
     * Things that get centered or aligned to the right end up a fraction of a pixel away from everything around them otherwise,
     * which keeps them off the grid all other pixels of the text share.
     */
    float snapOffset(float offset) {
        float pixel = this.bodyScale();
        if (!this.renderer.style.snapPositions.get() || (pixel <= 0.0F)) return offset;
        return (float) Math.floor(offset / pixel) * pixel;
    }

    /**
     * Returns the X position rounded down to a whole screen pixel, if the style rounds positions.
     */
    float snapX(float x) {
        return this.renderer.style.snapPositions.get() ? this.snapToPixel(x, this.poseTranslationX) : x;
    }

    /**
     * Returns the Y position rounded down to a whole screen pixel, if the style rounds positions.
     */
    float snapY(float y) {
        return this.renderer.style.snapPositions.get() ? this.snapToPixel(y, this.poseTranslationY) : y;
    }

    /**
     * Returns the Y position rounded to the closest screen pixel, which is what smooth fonts always do with the baseline of their text.
     */
    float roundY(float y) {
        return this.snapToPixel(y + (0.5F / this.renderScale), this.poseTranslationY);
    }

    /**
     * Returns how far right of the renderer the line starts when it gets drawn, which is where the layout put it,
     * moved to a position the font of the renderer stays sharp at.
     */
    float lineOffsetX(@NotNull MarkdownTextLine line) {
        MarkdownRenderer renderer = this.renderer;
        // Lines with an odd width can land on half GUI pixels when they get centered. Only fonts made of pixels need whole screen pixels there.
        boolean centered = (line.alignment == MarkdownAlignment.CENTERED) && line.isAlignmentAllowed(line.alignment) && renderer.textFont.metrics().pixelFont();
        if (!centered && !renderer.style.snapPositions.get()) return line.layoutOffsetX;
        return this.snapToPixel(renderer.x + line.layoutOffsetX, this.poseTranslationX) - renderer.x;
    }

    private float snapToPixel(float coordinate, float poseTranslation) {
        double translation = this.guiScale() * poseTranslation;
        double pixel = (coordinate * (double) this.renderScale) + translation;
        return Double.isFinite(pixel) ? (float) ((Math.floor(pixel) - translation) / this.renderScale) : coordinate;
    }

}
