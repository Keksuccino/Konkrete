package de.keksuccino.persephone.rendering.texture;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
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
 * A GPU texture with a copy of its pixels in the memory, that can get changed and uploaded at any time:
 *
 * <pre>{@code
 * Identifier location = Identifier.fromNamespaceAndPath("mymod", "dynamic/map_" + id);
 * DynamicGpuTexture texture = new DynamicGpuTexture(location, new NativeImage(128, 128, true));
 * texture.getPixels().setPixel(5, 5, 0xFFFF0000);
 * texture.upload();
 * graphics.blit(GuiPipeline.TEXTURED, location, x, y, 0.0F, 0.0F, 128, 128, 128, 128);
 * texture.close();
 * }</pre>
 *
 * <p>It's available in the texture manager from the moment it gets created until it gets closed. Only {@link #close()} works in every thread, everything else needs the main thread.</p>
 */
public final class DynamicGpuTexture implements AutoCloseable {

    /** If an area covers at least this share of its rows, the complete rows get uploaded, because that needs no copy. */
    private static final int FULL_ROWS_MIN_PERCENT = 50;

    private final NativeImage pixels;
    private final WritableGpuTexture texture;

    /**
     * Repeats and doesn't smooth its pixels when it gets scaled, like normal textures of Minecraft.
     *
     * @see #DynamicGpuTexture(Identifier, NativeImage, GpuSampler)
     */
    public DynamicGpuTexture(@NotNull Identifier location, @NotNull NativeImage pixels) {
        this(location, pixels, RenderSystem.getSamplerCache().getRepeat(FilterMode.NEAREST));
    }

    /**
     * Uploads all pixels of the image right away.
     *
     * @param location Replaces what is there already, but doesn't close it.
     * @param pixels Has to be an RGBA image. Belongs to the texture from now on, which closes it, also if creating the texture fails.
     * @param sampler For example from {@link RenderSystem#getSamplerCache()}. Never gets closed by the texture.
     */
    public DynamicGpuTexture(@NotNull Identifier location, @NotNull NativeImage pixels, @NotNull GpuSampler sampler) {
        this.pixels = pixels;
        WritableGpuTexture texture = null;
        try {
            texture = new WritableGpuTexture(location, pixels.getWidth(), pixels.getHeight(), GpuFormat.RGBA8_UNORM, sampler);
            texture.write(pixels.getPixelBytes(), 0, 0, pixels.getWidth(), pixels.getHeight());
        } catch (RuntimeException ex) {
            if (texture != null) texture.close();
            pixels.close();
            throw ex;
        }
        this.texture = texture;
        // Writes the pixels in texture dumps (F3 + S), which vanilla can't do, because it can't copy the texture back from the GPU
        texture.register(new ExternalTextureProvider(texture.getResources(), this::dumpContents));
    }

    /**
     * Changes only get visible after {@link #upload()}. The image is closed as soon as the texture is.
     */
    @NotNull
    public NativeImage getPixels() {
        return this.pixels;
    }

    /**
     * Uploads all pixels. Does nothing if the texture is closed.
     */
    public void upload() {
        this.upload(0, 0, this.getWidth(), this.getHeight());
    }

    /**
     * Only uploads the pixels in this area, which is faster if only a small part changed. The area has to be inside the texture. Does nothing if the texture is closed.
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
