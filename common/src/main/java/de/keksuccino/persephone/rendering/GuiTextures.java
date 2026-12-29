package de.keksuccino.persephone.rendering;

import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import de.keksuccino.persephone.rendering.texture.RenderableTexture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.texture.TextureHandle;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.NotNull;
import org.joml.Matrix3x2f;

/**
 * Draws textures to the GUI. In contrast to the methods of {@link GuiGraphicsExtractor}, the coordinates can have decimals, and there are more ways to fit a texture into an area.
 *
 * <pre>{@code
 * GuiTextures.blit(graphics, LOGO, x, y, 64.0F, 32.0F, DrawableColor.WHITE.withOpacity(0.5F).argb());
 * }</pre>
 *
 * <p>Colors are ARGB and tint the texture, so {@code -1} shows it as it is. {@link GuiShaderColor} gets applied on top of that.</p>
 */
public final class GuiTextures {

    private GuiTextures() {
    }

    /**
     * Stretches the whole texture to the area.
     */
    public static void blit(@NotNull GuiGraphicsExtractor graphics, @NotNull Identifier texture, float x, float y, float width, float height, int color) {
        TextureHandle handle = getHandle(texture);
        blit(graphics, GuiPipeline.TEXTURED, handle.textureView(), TextureSamplers.clampToEdge(handle.sampler()), x, y, x + width, y + height, 0.0F, 1.0F, 0.0F, 1.0F, color);
    }

    /**
     * Draws a part of the texture in its original size.
     *
     * @param u where the part starts in the texture, in pixels
     * @param v where the part starts in the texture, in pixels
     * @param textureWidth the size of the whole texture, in pixels
     * @param textureHeight the size of the whole texture, in pixels
     */
    public static void blit(@NotNull GuiGraphicsExtractor graphics, @NotNull Identifier texture, float x, float y, float u, float v, float width, float height, float textureWidth, float textureHeight, int color) {
        blit(graphics, GuiPipeline.TEXTURED, texture, x, y, u, v, width, height, width, height, textureWidth, textureHeight, color);
    }

    /**
     * Draws a part of the texture and stretches it to the area.
     *
     * @param u where the part starts in the texture, in pixels
     * @param v where the part starts in the texture, in pixels
     * @param width the size on the screen, in GUI units
     * @param height the size on the screen, in GUI units
     * @param regionWidth the size of the part in the texture, in pixels
     * @param regionHeight the size of the part in the texture, in pixels
     * @param textureWidth the size of the whole texture, in pixels
     * @param textureHeight the size of the whole texture, in pixels
     */
    public static void blit(@NotNull GuiGraphicsExtractor graphics, @NotNull GuiPipeline pipeline, @NotNull Identifier texture, float x, float y, float u, float v, float width, float height, float regionWidth, float regionHeight, float textureWidth, float textureHeight, int color) {
        TextureHandle handle = getHandle(texture);
        blit(graphics, pipeline, handle.textureView(), handle.sampler(), x, y, x + width, y + height, u / textureWidth, (u + regionWidth) / textureWidth, v / textureHeight, (v + regionHeight) / textureHeight, color);
    }

    /**
     * Draws a texture that doesn't have to be in the texture manager. Unlike the other methods, this one takes the edges of the area and not its size.
     *
     * <p>The GPU reads the texture later in the frame, so never close it right after this call. Free it with {@link de.keksuccino.persephone.rendering.texture.TextureReleaser#close(AutoCloseable)},
     * which waits until the frame is done.</p>
     *
     * @param sampler how the GPU reads the texture, for example {@code RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR)}. See also {@link TextureSamplers}.
     * @param maxX the right edge of the area. Nothing shows up if it's smaller than {@code minX}, so swap {@code minU} and {@code maxU} to mirror the texture, and never the edges.
     * @param maxY the bottom edge of the area. Nothing shows up if it's smaller than {@code minY}.
     * @param minU from 0 to 1. Bigger than {@code maxU} to mirror the texture.
     * @param minV from 0 to 1. Bigger than {@code maxV} to turn the texture upside down.
     */
    public static void blit(@NotNull GuiGraphicsExtractor graphics, @NotNull GuiPipeline pipeline, @NotNull GpuTextureView texture, @NotNull GpuSampler sampler, float minX, float minY, float maxX, float maxY, float minU, float maxU, float minV, float maxV, int color) {
        GuiElements.add(graphics, new FloatBlitRenderState(pipeline, TextureSetup.singleTexture(texture, sampler), new Matrix3x2f(graphics.pose()), minX, minY, maxX, maxY, minU, maxU, minV, maxV, GuiShaderColor.apply(color), GuiElements.getScissor(graphics)));
    }

    /**
     * Draws a part of the texture, mirrored horizontally, and stretches it to the area. A negative width or a negative scale in the pose doesn't work for that, because the GPU doesn't draw the back
     * of textures.
     *
     * @param u where the part starts in the texture, in pixels
     * @param v where the part starts in the texture, in pixels
     * @param width the size on the screen, in GUI units
     * @param height the size on the screen, in GUI units
     * @param regionWidth the size of the part in the texture, in pixels
     * @param regionHeight the size of the part in the texture, in pixels
     * @param textureWidth the size of the whole texture, in pixels
     * @param textureHeight the size of the whole texture, in pixels
     */
    public static void blitMirrored(@NotNull GuiGraphicsExtractor graphics, @NotNull Identifier texture, float x, float y, float u, float v, float width, float height, float regionWidth, float regionHeight, float textureWidth, float textureHeight, int color) {
        blit(graphics, GuiPipeline.TEXTURED, texture, x, y, u + regionWidth, v, width, height, -regionWidth, regionHeight, textureWidth, textureHeight, color);
    }

    /**
     * Fills the area with repetitions of the texture, starting in the top left corner.
     *
     * @param tileWidth the size of one repetition, which is the size of the texture for its original size
     * @param tileHeight the size of one repetition, which is the size of the texture for its original size
     */
    public static void blitTiled(@NotNull GuiGraphicsExtractor graphics, @NotNull Identifier texture, float x, float y, float width, float height, float tileWidth, float tileHeight, int color) {
        if (!(tileWidth > 0.0F) || !(tileHeight > 0.0F)) return;
        TextureHandle handle = getHandle(texture);
        blit(graphics, GuiPipeline.TEXTURED, handle.textureView(), TextureSamplers.repeat(handle.sampler()), x, y, x + width, y + height, 0.0F, width / tileWidth, 0.0F, height / tileHeight, color);
    }

    /**
     * Fills the area with the texture without distorting its corners, for example for the background of a panel or a button that can have any size.
     */
    public static void blitNineSliced(@NotNull GuiGraphicsExtractor graphics, @NotNull Identifier texture, @NotNull NineSlice slice, float x, float y, float width, float height, int color) {
        if (!(width > 0.0F) || !(height > 0.0F)) return;
        Matrix3x2f pose = new Matrix3x2f(graphics.pose());
        ScreenRectangle scissor = GuiElements.getScissor(graphics);
        ScreenRectangle bounds = GuiElements.getBounds(pose, x, y, x + width, y + height, scissor);
        if (bounds == null) return;
        TextureHandle handle = getHandle(texture);
        TextureSetup setup = TextureSetup.singleTexture(handle.textureView(), handle.sampler());
        GuiElements.add(graphics, new NineSliceRenderState(GuiPipeline.TEXTURED, setup, pose, slice.getColumns(x, width), slice.getRows(y, height), GuiShaderColor.apply(color), scissor, bounds));
    }

    /**
     * Fills the whole area with the texture without distorting it. What doesn't fit gets cut off equally on both sides.
     *
     * @return False if nothing got drawn, because one of the sizes isn't positive.
     */
    public static boolean blitCover(@NotNull GuiGraphicsExtractor graphics, @NotNull Identifier texture, float x, float y, float width, float height, float textureWidth, float textureHeight, int color) {
        if (!(width > 0.0F) || !(height > 0.0F) || !(textureWidth > 0.0F) || !(textureHeight > 0.0F)) return false;
        float hiddenU = getHiddenPart(width, height, textureWidth, textureHeight) * 0.5F;
        float hiddenV = getHiddenPart(height, width, textureHeight, textureWidth) * 0.5F;
        TextureHandle handle = getHandle(texture);
        blit(graphics, GuiPipeline.TEXTURED, handle.textureView(), TextureSamplers.clampToEdge(handle.sampler()), x, y, x + width, y + height, hiddenU, 1.0F - hiddenU, hiddenV, 1.0F - hiddenV, color);
        return true;
    }

    /**
     * Same as {@link #blitCover(GuiGraphicsExtractor, Identifier, float, float, float, float, float, float, int)}, but also draws nothing while the texture isn't ready.
     */
    public static boolean blitCover(@NotNull GuiGraphicsExtractor graphics, @NotNull RenderableTexture texture, float x, float y, float width, float height, int color) {
        Identifier location = texture.getTextureLocation();
        return (location != null) && blitCover(graphics, location, x, y, width, height, texture.getWidth(), texture.getHeight(), color);
    }

    /**
     * Which part of a side of the texture doesn't fit when the texture covers the area, from 0 to 1.
     *
     * @param size the size of the area along the side
     * @param otherSize the size of the area along the other side
     */
    static float getHiddenPart(float size, float otherSize, float textureSize, float otherTextureSize) {
        float coverSize = textureSize * Math.max(size / textureSize, otherSize / otherTextureSize);
        return Math.max(0.0F, 1.0F - (size / coverSize));
    }

    @NotNull
    private static TextureHandle getHandle(@NotNull Identifier texture) {
        return Minecraft.getInstance().getTextureManager().getTexture(texture);
    }

}
