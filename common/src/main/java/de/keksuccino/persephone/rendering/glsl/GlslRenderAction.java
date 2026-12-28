package de.keksuccino.persephone.rendering.glsl;

import de.keksuccino.persephone.rendering.GuiRenderAction;
import de.keksuccino.persephone.rendering.shape.CornerRadii;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3x2fc;

/**
 * A shader that waits until the GUI renderer reaches it.
 *
 * @param closeCount How often the shader was closed when this got created. If it got closed again since then, it doesn't get rendered anymore.
 */
record GlslRenderAction(@NotNull GlslShader shader, int closeCount, @NotNull Matrix3x2fc pose, float x, float y, float width, float height, float opacity, @NotNull CornerRadii cornerRadii, float partialTick, @Nullable ScreenRectangle scissor, @NotNull ScreenRectangle bounds) implements GuiRenderAction {

    @Override
    public void execute() {
        this.shader.renderNow(this);
    }

}
