package de.keksuccino.persephone.rendering.glsl;

import de.keksuccino.persephone.rendering.GuiRenderAction;
import de.keksuccino.persephone.rendering.scissor.ScissorShapes;
import de.keksuccino.persephone.rendering.shape.CornerRadii;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3x2f;
import org.joml.Matrix3x2fc;

/**
 * A shader that waits until the GUI renderer reaches it.
 *
 * @param closeCount How often the shader was closed when this got created. If it got closed again since then, it doesn't get rendered anymore.
 */
record GlslRenderAction(@NotNull GlslShader shader, int closeCount, @NotNull Matrix3x2fc pose, float x, float y, float width, float height, float opacity, @NotNull CornerRadii cornerRadii, @Nullable ScreenRectangle scissor, @NotNull ScreenRectangle bounds) implements GuiRenderAction {

    @Override
    @Nullable
    public GuiRenderAction transform(@NotNull Matrix3x2fc outerPose, float outerOpacity) {
        Matrix3x2f newPose = outerPose.mul(this.pose, new Matrix3x2f());
        ScreenRectangle newScissor = (this.scissor != null) ? ScissorShapes.transform(outerPose, this.scissor) : null;
        ScreenRectangle newBounds = GlslArea.getBounds(newPose, this.x, this.y, this.width, this.height, newScissor);
        if (newBounds == null) return null;
        return new GlslRenderAction(this.shader, this.closeCount, newPose, this.x, this.y, this.width, this.height, this.opacity * outerOpacity, this.cornerRadii, newScissor, newBounds);
    }

    @Override
    public void execute() {
        this.shader.renderNow(this);
    }

}
