package de.keksuccino.persephone.rendering.transform;

import de.keksuccino.persephone.window.GuiScale;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.jetbrains.annotations.NotNull;
import org.joml.Matrix3x2fc;

/**
 * Splits the pose of the GUI into scale, translation and rotation, for everything that has to know how big it really is on the screen, like smooth shapes, blurred areas and fonts.
 *
 * <pre>{@code
 * GuiTransform transform = GuiTransform.of(graphics);
 * GuiArea area = transform.transformArea(x, y, width, height);
 * float screenRadius = radius * transform.scale();
 * }</pre>
 *
 * <p>This is a snapshot. It doesn't change when the pose changes.</p>
 *
 * @param scale how much bigger things get drawn. If the axes have different scales, this is the bigger one. Doesn't contain the GUI scale, see {@link #pixelScale()}.
 * @param translationX where the pose moves the origin to, in GUI units of the screen
 * @param translationY where the pose moves the origin to, in GUI units of the screen
 * @param shapeRotation maps the distance of a pixel to the center of a shape back into the unrotated shape, for shaders that work with the size of the shape multiplied by {@link #scale()}
 */
public record GuiTransform(float scale, float translationX, float translationY, float m00, float m01, float m10, float m11, @NotNull Rotation2D shapeRotation) {

    private static final float MIN_RELATIVE_DETERMINANT = 1.0E-6F;

    @NotNull
    public static GuiTransform of(@NotNull GuiGraphicsExtractor graphics) {
        return of(graphics.pose());
    }

    @NotNull
    public static GuiTransform of(@NotNull Matrix3x2fc pose) {
        float scale = resolveScale(pose);
        float translationX = Float.isFinite(pose.m20()) ? pose.m20() : 0.0F;
        float translationY = Float.isFinite(pose.m21()) ? pose.m21() : 0.0F;
        return new GuiTransform(scale, translationX, translationY, pose.m00(), pose.m01(), pose.m10(), pose.m11(), resolveShapeRotation(pose, scale));
    }

    /**
     * Returns the largest singular value of the 2x2 part, which is the largest stretch of the pose. Don't replace this with the length of the axes: a tilt compresses the content in one direction,
     * which must not make the sizes of a shape smaller, because the rotation matrix compresses the shape already.
     */
    private static float resolveScale(@NotNull Matrix3x2fc pose) {
        // The normal case, which doesn't need the roots
        if ((pose.m01() == 0.0F) && (pose.m10() == 0.0F) && (pose.m00() == pose.m11()) && (pose.m00() > 0.0F) && Float.isFinite(pose.m00())) return pose.m00();
        double e = ((double)pose.m00() + pose.m11()) * 0.5D;
        double f = ((double)pose.m00() - pose.m11()) * 0.5D;
        double g = ((double)pose.m01() + pose.m10()) * 0.5D;
        double h = ((double)pose.m01() - pose.m10()) * 0.5D;
        float scale = (float)(Math.sqrt((e * e) + (h * h)) + Math.sqrt((f * f) + (g * g)));
        return (Float.isFinite(scale) && (scale > 0.0F)) ? scale : 1.0F;
    }

    /**
     * Returns the inverse of the 2x2 part without its scale. The signs of the mixed entries are flipped, because the Y axis of the shape shaders points up.
     */
    @NotNull
    private static Rotation2D resolveShapeRotation(@NotNull Matrix3x2fc pose, float scale) {
        if ((pose.m01() == 0.0F) && (pose.m10() == 0.0F) && (pose.m00() == scale) && (pose.m11() == scale)) return Rotation2D.IDENTITY;
        float determinant = (pose.m00() * pose.m11()) - (pose.m10() * pose.m01());
        float factor = scale / determinant;
        // Content that is seen exactly from the side has no size on the screen and can't be mapped back
        if (!Float.isFinite(factor) || (Math.abs(determinant) <= (scale * scale * MIN_RELATIVE_DETERMINANT))) return Rotation2D.IDENTITY;
        return new Rotation2D(pose.m11() * factor, pose.m10() * factor, pose.m01() * factor, pose.m00() * factor);
    }

    /**
     * Returns the unrotated area with the center and the size the given one has on the screen. Together with {@link #shapeRotation()}, this describes the rotated area.
     */
    @NotNull
    public GuiArea transformArea(float x, float y, float width, float height) {
        float centerX = x + (width * 0.5F);
        float centerY = y + (height * 0.5F);
        float screenWidth = width * this.scale;
        float screenHeight = height * this.scale;
        return new GuiArea(this.transformX(centerX, centerY) - (screenWidth * 0.5F), this.transformY(centerX, centerY) - (screenHeight * 0.5F), screenWidth, screenHeight);
    }

    /**
     * Where a point of the pose is on the screen, as X coordinate in GUI units. Needs both coordinates of the point, because the X position on the screen also depends on Y in rotated poses.
     */
    public float transformX(float x, float y) {
        return (x * this.m00) + (y * this.m10) + this.translationX;
    }

    /**
     * Where a point of the pose is on the screen, as Y coordinate in GUI units. Needs both coordinates of the point, because the Y position on the screen also depends on X in rotated poses.
     */
    public float transformY(float x, float y) {
        return (x * this.m01) + (y * this.m11) + this.translationY;
    }

    /**
     * How many pixels of the window one unit covers, which is {@link #scale()} multiplied by the GUI scale.
     */
    public float pixelScale() {
        return this.scale * (float)GuiScale.get();
    }

    /**
     * Same as {@link #translationX()}, but in pixels of the window.
     */
    public float pixelTranslationX() {
        return this.translationX * (float)GuiScale.get();
    }

    /**
     * Same as {@link #translationY()}, but in pixels of the window.
     */
    public float pixelTranslationY() {
        return this.translationY * (float)GuiScale.get();
    }

    /**
     * Moves a coordinate to the start of the pixel of the window it is in, which keeps things like bitmap fonts sharp. Only works for poses without rotation.
     *
     * @param pixelScale see {@link #pixelScale()}
     * @param pixelTranslation {@link #pixelTranslationX()} or {@link #pixelTranslationY()}, depending on the axis
     * @return the coordinate itself if one of the values is invalid
     */
    public static float floorToPixel(float coordinate, float pixelScale, float pixelTranslation) {
        if (!Float.isFinite(coordinate) || !Float.isFinite(pixelScale) || (pixelScale <= 0.0F) || !Float.isFinite(pixelTranslation)) return coordinate;
        double pixel = (coordinate * (double)pixelScale) + pixelTranslation;
        return (float)((Math.floor(pixel) - pixelTranslation) / pixelScale);
    }

}
