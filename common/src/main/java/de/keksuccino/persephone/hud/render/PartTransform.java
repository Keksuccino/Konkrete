package de.keksuccino.persephone.hud.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import de.keksuccino.persephone.rendering.GuiRenderAction;
import de.keksuccino.persephone.rendering.scissor.ScissorShape;
import de.keksuccino.persephone.rendering.scissor.ScissorShapes;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3x2f;
import org.joml.Matrix3x2fc;
import org.joml.Matrix4f;
import org.joml.Vector2f;
import org.joml.Vector4f;

/**
 * How everything that belongs to one part of the HUD looks different than what its mod wanted: another place, size, rotation and color.
 *
 * <p>This gets applied to the finished vertices of the GUI, right before they go to the GPU. So it works for everything that Minecraft and mods can draw into the GUI, and nobody has to support it.</p>
 */
@ApiStatus.Internal
public final class PartTransform {

    /** Where vanilla puts the GUI, see {@code GuiRenderer#draw}. */
    private static final float GUI_DEPTH = -11000.0F;

    private final Matrix3x2f matrix = new Matrix3x2f();
    private float red = 1.0F;
    private float green = 1.0F;
    private float blue = 1.0F;
    private float opacity = 1.0F;
    private boolean moves;
    private boolean colors;
    private boolean mirrors;
    /** Most elements of a part share the same scissor object, so the last result is enough to not calculate it again for every one of them. */
    @Nullable
    private ScreenRectangle lastScissor;
    @Nullable
    private ScreenRectangle lastTransformedScissor;

    /**
     * @param matrix from where the mod drew something to where it should be, in GUI units of the screen
     * @param rgb gets multiplied with all colors
     */
    public void set(@NotNull Matrix3x2fc matrix, int rgb, float opacity) {
        this.matrix.set(matrix);
        this.red = ((rgb >> 16) & 0xFF) / 255.0F;
        this.green = ((rgb >> 8) & 0xFF) / 255.0F;
        this.blue = (rgb & 0xFF) / 255.0F;
        this.opacity = opacity;
        this.moves = (matrix.m00() != 1.0F) || (matrix.m01() != 0.0F) || (matrix.m10() != 0.0F) || (matrix.m11() != 1.0F) || (matrix.m20() != 0.0F) || (matrix.m21() != 0.0F);
        this.colors = ((rgb & 0xFFFFFF) != 0xFFFFFF) || (opacity != 1.0F);
        this.mirrors = ((matrix.m00() * matrix.m11()) - (matrix.m10() * matrix.m01())) < 0.0F;
        this.lastScissor = null;
        this.lastTransformedScissor = null;
    }

    public boolean isIdentity() {
        return !this.moves && !this.colors;
    }

    boolean hasMovement() {
        return this.moves;
    }

    boolean hasColor() {
        return this.colors;
    }

    /**
     * True if the part shows its back, so the corners of everything are in the other order. The GPU doesn't draw such faces.
     */
    boolean isMirrored() {
        return this.mirrors;
    }

    float transformX(float x, float y) {
        return (this.matrix.m00() * x) + (this.matrix.m10() * y) + this.matrix.m20();
    }

    float transformY(float x, float y) {
        return (this.matrix.m01() * x) + (this.matrix.m11() * y) + this.matrix.m21();
    }

    /**
     * Does the opposite: finds out what the mod drew at a point of the screen.
     *
     * @return False if the part is so small that nothing is there.
     */
    public boolean toOriginalPosition(@NotNull Vector2f point) {
        if (this.matrix.determinant() == 0.0F) return false;
        if (this.moves) this.matrix.invert(new Matrix3x2f()).transformPosition(point);
        return true;
    }

    /**
     * Changes the color of a vertex.
     *
     * @param abgr the color how it is in the memory of the GPU
     */
    int transformColor(int abgr, @NotNull FadeMode mode) {
        float colorFactor = mode.fadesColor ? this.opacity : 1.0F;
        float alphaFactor = mode.fadesAlpha ? this.opacity : 1.0F;
        return scale(abgr, 0, this.red * colorFactor) | scale(abgr, 8, this.green * colorFactor) | scale(abgr, 16, this.blue * colorFactor) | scale(abgr, 24, alphaFactor);
    }

    private static int scale(int color, int shift, float factor) {
        return Math.clamp((int)((((color >>> shift) & 0xFF) * factor) + 0.5F), 0, 255) << shift;
    }

    /**
     * Does the same as all other methods, but in the vertex shader. This is the {@code DynamicTransforms} uniform of vanilla.
     */
    @NotNull
    GpuBufferSlice createUniform(@NotNull FadeMode mode) {
        Matrix4f modelView = new Matrix4f().setTranslation(0.0F, 0.0F, GUI_DEPTH);
        modelView.m00(this.matrix.m00()).m01(this.matrix.m01()).m10(this.matrix.m10()).m11(this.matrix.m11()).m30(this.matrix.m20()).m31(this.matrix.m21());
        float colorFactor = mode.fadesColor ? this.opacity : 1.0F;
        return RenderSystem.getDynamicUniforms().writeTransform(modelView, new Vector4f(this.red * colorFactor, this.green * colorFactor, this.blue * colorFactor, mode.fadesAlpha ? this.opacity : 1.0F));
    }

    /**
     * Moves a scissor together with the part. Scissors in a rotated part get a {@link ScissorShape}.
     */
    @Nullable
    public ScreenRectangle transformScissor(@Nullable ScreenRectangle scissor) {
        if ((scissor == null) || !this.moves) return scissor;
        if (scissor != this.lastScissor) {
            this.lastScissor = scissor;
            this.lastTransformedScissor = ScissorShapes.transform(this.matrix, scissor);
        }
        return this.lastTransformedScissor;
    }

    /**
     * @return NULL if nothing of the action is visible.
     */
    @Nullable
    GuiRenderAction transformAction(@NotNull GuiRenderAction action) {
        return this.isIdentity() ? action : action.transform(this.matrix, this.opacity);
    }

}
