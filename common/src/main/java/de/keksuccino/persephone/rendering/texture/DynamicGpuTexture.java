package de.keksuccino.persephone.rendering.texture;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import de.keksuccino.persephone.util.CloseableUtils;
import net.minecraft.client.renderer.texture.ExternalTextureProvider;
import net.minecraft.client.renderer.texture.TextureResources;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.NotNull;
import org.lwjgl.system.MemoryUtil;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.file.Path;

/**
 * A GPU texture with a copy of its pixels in the memory. Use it for images that code paints or changes, like a map:
 *
 * <pre>{@code
 * Identifier location = Identifier.fromNamespaceAndPath("mymod", "dynamic/map_" + id);
 * DynamicGpuTexture texture = new DynamicGpuTexture(location, new NativeImage(128, 128, true));
 *
 * // Whenever something changes. Colors are ARGB, so this is an opaque red
 * texture.getPixels().setPixel(5, 5, 0xFFFF0000);
 * texture.upload();
 *
 * // In every frame
 * graphics.blit(GuiPipeline.TEXTURED, location, x, y, 0.0F, 0.0F, 128, 128, 128, 128);
 *
 * // When it's not needed anymore
 * texture.close();
 * }</pre>
 *
 * <ul>
 *     <li>It's available in the texture manager from the moment it gets created until it gets closed. Always close it, because nothing else frees its memory before the game exits.</li>
 *     <li>Only {@link #close()} works in every thread, everything else needs the main thread.</li>
 *     <li>Minecraft draws the whole GUI at the end of the frame. A texture that gets changed and drawn several times per frame shows its last content everywhere, so use one texture per image.</li>
 * </ul>
 *
 * <p>{@link WritableGpuTexture} needs less memory if the pixels never have to be read or changed one by one. {@link ImageTexture} is for image files.</p>
 */
public final class DynamicGpuTexture implements AutoCloseable {

    /** If an area covers at least this share of its rows, the complete rows get uploaded, because that needs no copy. */
    private static final int FULL_ROWS_MIN_PERCENT = 50;

    private final NativeImage pixels;
    private final WritableGpuTexture texture;

    /**
     * Creates the texture and uploads all pixels of the image right away. Like normal textures of Minecraft, its pixels stay sharp when it gets scaled, and it repeats if the drawn area of the texture
     * is bigger than the image. For smooth scaling, use {@link #DynamicGpuTexture(Identifier, NativeImage, GpuSampler)}.
     *
     * @param location Replaces what is there already. Another {@code DynamicGpuTexture} or {@link WritableGpuTexture} doesn't get closed by that, so close it yourself. Textures that Minecraft
     * loaded from a file get closed.
     * @param pixels Has to be an RGBA image, like {@code new NativeImage(width, height, true)}. Belongs to the texture from now on, which closes it, also if creating the texture fails.
     */
    public DynamicGpuTexture(@NotNull Identifier location, @NotNull NativeImage pixels) {
        this(location, pixels, RenderSystem.getSamplerCache().getRepeat(FilterMode.NEAREST));
    }

    /**
     * Creates the texture and uploads all pixels of the image right away.
     *
     * @param location Replaces what is there already. Another {@code DynamicGpuTexture} or {@link WritableGpuTexture} doesn't get closed by that, so close it yourself. Textures that Minecraft
     * loaded from a file get closed.
     * @param pixels Has to be an RGBA image, like {@code new NativeImage(width, height, true)}. Belongs to the texture from now on, which closes it, also if creating the texture fails.
     * @param sampler How the texture gets scaled, for example {@code RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR)} for smooth scaling. Never gets closed by the texture.
     */
    public DynamicGpuTexture(@NotNull Identifier location, @NotNull NativeImage pixels, @NotNull GpuSampler sampler) {
        this.pixels = pixels;
        WritableGpuTexture texture = null;
        try {
            texture = new WritableGpuTexture(location, pixels.getWidth(), pixels.getHeight(), GpuFormat.RGBA8_UNORM, sampler);
            texture.write(pixels.getPixelBytes(), 0, 0, pixels.getWidth(), pixels.getHeight());
        } catch (RuntimeException ex) {
            CloseableUtils.closeAfterProblem(texture, ex);
            CloseableUtils.closeAfterProblem(pixels, ex);
            throw ex;
        }
        this.texture = texture;
        // Writes the pixels in texture dumps (F3 + S), which vanilla can't do, because it can't copy the texture back from the GPU
        texture.register(new ExternalTextureProvider(texture.getResources(), this::dumpContents));
    }

    /**
     * The pixels in the memory, for reading and changing them. Changes only get visible after {@link #upload()}. {@link NativeImage#setPixel(int, int, int)} takes ARGB colors.
     *
     * <p>The image gets closed together with the texture. Never close it yourself, because the texture can't upload anything after that.</p>
     */
    @NotNull
    public NativeImage getPixels() {
        return this.pixels;
    }

    /**
     * Uploads all pixels, which makes changes visible. Does nothing if the texture is closed.
     *
     * <p>Only call this in the main thread, and never inside of a render pass, because Minecraft throws an exception there. Screens, the HUD and ticks are fine.</p>
     */
    public void upload() {
        this.upload(0, 0, this.getWidth(), this.getHeight());
    }

    /**
     * Only uploads the pixels in this area, which is faster than {@link #upload()} if only a small part changed. Does nothing if the texture is closed.
     *
     * <p>Only call this in the main thread, and never inside of a render pass, because Minecraft throws an exception there. Screens, the HUD and ticks are fine.</p>
     *
     * @throws IllegalArgumentException If a part of the area is outside of the texture.
     */
    public void upload(int x, int y, int width, int height) {
        if (this.isClosed()) return;
        int textureWidth = this.getWidth();
        if ((x < 0) || (y < 0) || (width < 0) || (height < 0) || (width > (textureWidth - x)) || (height > (this.getHeight() - y))) {
            throw new IllegalArgumentException("The area " + x + ", " + y + ", " + width + "x" + height + " is outside of the texture with the size " + textureWidth + "x" + this.getHeight());
        }
        if ((width == 0) || (height == 0)) return;
        ByteBuffer source = this.pixels.getPixelBytes();
        int bytesPerRow = textureWidth * 4;
        // Whole rows lie in the memory without gaps
        if (((long) width * 100L) >= ((long) textureWidth * FULL_ROWS_MIN_PERCENT)) {
            this.texture.write(source.slice(y * bytesPerRow, height * bytesPerRow), 0, y, textureWidth, height);
            return;
        }
        int copiedBytesPerRow = width * 4;
        ByteBuffer copy = MemoryUtil.memAlloc(copiedBytesPerRow * height);
        try {
            long sourceAddress = this.pixels.getPointer() + ((((long) y * textureWidth) + x) * 4L);
            long copyAddress = MemoryUtil.memAddress(copy);
            for (int row = 0; row < height; row++) {
                MemoryUtil.memCopy(sourceAddress + ((long) row * bytesPerRow), copyAddress + ((long) row * copiedBytesPerRow), copiedBytesPerRow);
            }
            this.texture.write(copy, x, y, width, height);
        } finally {
            MemoryUtil.memFree(copy);
        }
    }

    private void dumpContents(@NotNull Identifier location, @NotNull Path directory) {
        if (this.pixels.isClosed()) return;
        try {
            this.pixels.writeToFile(directory.resolve(location.toDebugFileName() + ".png"));
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    @NotNull
    public Identifier getLocation() {
        return this.texture.getLocation();
    }

    public int getWidth() {
        return this.texture.getWidth();
    }

    public int getHeight() {
        return this.texture.getHeight();
    }

    /**
     * For own render passes. Never close anything of it.
     */
    @NotNull
    public TextureResources getResources() {
        return this.texture.getResources();
    }

    public boolean isClosed() {
        return this.texture.isClosed();
    }

    /**
     * Frees the texture and its pixels at the start of the next frame, see {@link TextureReleaser}. Closing it again does nothing.
     */
    @Override
    public void close() {
        this.texture.close();
        TextureReleaser.close(this.pixels);
    }

}
