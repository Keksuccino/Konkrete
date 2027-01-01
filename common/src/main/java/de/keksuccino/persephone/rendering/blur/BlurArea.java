package de.keksuccino.persephone.rendering.blur;

import de.keksuccino.persephone.rendering.GuiElements;
import de.keksuccino.persephone.rendering.GuiRenderAction;
import de.keksuccino.persephone.rendering.scissor.ScissorShape;
import de.keksuccino.persephone.rendering.scissor.ScissorShapes;
import de.keksuccino.persephone.rendering.transform.GuiArea;
import de.keksuccino.persephone.rendering.transform.GuiTransform;
import de.keksuccino.persephone.rendering.transform.Rotation2D;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3x2f;
import org.joml.Matrix3x2fc;

/**
 * A blurred area that waits until the GUI renderer reaches it. Everything is in GUI units of the screen, so the pose is already part of it.
 *
 * @param halfWidth half of the width without the rotation
 * @param extentX how far the rotated area reaches from its center to the left and to the right
 * @param rotation see {@link GuiTransform#shapeRotation()}
 * @param scale see {@link GuiTransform#scale()}, for the sizes in the style
 * @param source where it was before the pose got applied
 * @param scissorShape the exact shape of the scissor if it's rotated. The scissor area is only the rectangle around it then.
 */
record BlurArea(float centerX, float centerY, float halfWidth, float halfHeight, float extentX, float extentY, @NotNull Rotation2D rotation, float scale, @NotNull BlurStyle style, @NotNull Source source, @Nullable ScreenRectangle scissorArea, @Nullable ScissorShape scissorShape, @NotNull ScreenRectangle bounds) implements GuiRenderAction {

    private static final float MIN_RELATIVE_DETERMINANT = 1.0E-6F;

    /**
     * @return NULL if nothing of the area is visible
     */
    @Nullable
    static BlurArea of(@NotNull Matrix3x2fc pose, float x, float y, float width, float height, @NotNull BlurStyle style, @Nullable ScreenRectangle scissorArea, @Nullable ScissorShape scissorShape) {
        if (!(width > 0.0F) || !(height > 0.0F) || !style.isVisible()) return null;
        if ((scissorShape != null) && scissorShape.isEmpty()) return null;
        ScreenRectangle bounds = GuiElements.getBounds(pose, x, y, x + width, y + height, scissorArea);
        if (bounds == null) return null;

        GuiTransform transform = GuiTransform.of(pose);
        // If the pose squeezes the area into a line, for example with a tilt of 90 degrees, its rotation can't get inverted, so the shader would draw the area in its full size
        float determinant = (transform.m00() * transform.m11()) - (transform.m10() * transform.m01());
        if (!(Math.abs(determinant) > (transform.scale() * transform.scale() * MIN_RELATIVE_DETERMINANT))) return null;

        GuiArea area = transform.transformArea(x, y, width, height);
        float halfWidth = area.width() * 0.5F;
        float halfHeight = area.height() * 0.5F;
        float centerX = area.x() + halfWidth;
        float centerY = area.y() + halfHeight;
        float extentX = ((Math.abs(transform.m00()) * width) + (Math.abs(transform.m10()) * height)) * 0.5F;
        float extentY = ((Math.abs(transform.m01()) * width) + (Math.abs(transform.m11()) * height)) * 0.5F;
        if (!Float.isFinite(centerX) || !Float.isFinite(centerY) || !Float.isFinite(halfWidth) || !Float.isFinite(halfHeight)) return null;
        return new BlurArea(centerX, centerY, halfWidth, halfHeight, extentX, extentY, transform.shapeRotation(), transform.scale(), style, new Source(new Matrix3x2f(pose), x, y, width, height), scissorArea, scissorShape, bounds);
    }

    @Override
    @Nullable
    public GuiRenderAction transform(@NotNull Matrix3x2fc outerPose, float outerOpacity) {
        ScreenRectangle newScissor = (this.scissorArea != null) ? ScissorShapes.transform(outerPose, this.scissorArea) : null;
        Source s = this.source;
        return of(outerPose.mul(s.pose, new Matrix3x2f()), s.x, s.y, s.width, s.height, this.style.withOpacity(this.style.opacity() * outerOpacity), newScissor, ScissorShapes.getShape(newScissor));
    }

    @Override
    public void execute() {
        BlurRenderer.render(this);
    }

    private record Source(@NotNull Matrix3x2fc pose, float x, float y, float width, float height) {
    }

}
