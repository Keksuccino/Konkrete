package de.keksuccino.persephone.rendering.texture;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.device.DeviceLimits;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import de.keksuccino.persephone.lifecycle.ClientHooks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.ExternalTextureProvider;
import net.minecraft.client.renderer.texture.TextureResources;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.NotNull;
import java.nio.ByteBuffer;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A GPU texture that gets its pixels from the memory, but keeps no copy of them there. Good for images that never change and for everything that streams its pixels, like animations.
 * Use {@link DynamicGpuTexture} to change single pixels.
 *
 * <p>It's available in the texture manager from the moment it gets created until it gets closed. Only {@link #close()} works in every thread, everything else needs the main thread.</p>
 */
public final class WritableGpuTexture implements ImageTarget {

    /** The texture that is at a location right now. It can be another one than the texture that gets closed if someone replaced it with a new one at the same location. */
    private static final Map<Identifier, WritableGpuTexture> TEXTURES = new ConcurrentHashMap<>();

    static {
        ClientHooks.onShutdown(() -> TEXTURES.values().forEach(WritableGpuTexture::close));
    }

    private final Identifier location;
    private final int width;
    private final int height;
    private final TextureResources resources;
    private volatile boolean closed;

    /**
     * Repeats and doesn't smooth its pixels when it gets scaled, like normal textures of Minecraft.
     *
     * @see #WritableGpuTexture(Identifier, int, int, GpuFormat, GpuSampler)
     */
    public WritableGpuTexture(@NotNull Identifier location, int width, int height) {
        this(location, width, height, GpuFormat.RGBA8_UNORM, RenderSystem.getSamplerCache().getRepeat(FilterMode.NEAREST));
    }

    /**
     * The content of the texture is undefined until all of its pixels got written once.
     *
     * @param location Replaces what is there already, but doesn't close it.
     * @param sampler For example from {@link RenderSystem#getSamplerCache()}. Never gets closed by the texture.
     * @throws IllegalArgumentException If the GPU doesn't support textures of this size.
     */
    public WritableGpuTexture(@NotNull Identifier location, int width, int height, @NotNull GpuFormat format, @NotNull GpuSampler sampler) {
        RenderSystem.assertOnRenderThread();
        this.location = Objects.requireNonNull(location);
        this.width = width;
        this.height = height;
        GpuDevice device = RenderSystem.getDevice();
        DeviceLimits limits = device.getDeviceInfo().limits();
        // Vanilla doesn't check this, and the Vulkan driver is allowed to crash then
        if ((Math.max(width, height) > limits.maxTextureSize()) || (((long) width * height * format.blockSize()) > limits.maxMemoryAllocationSize())) {
            throw new IllegalArgumentException("The GPU doesn't support textures with the size " + width + "x" + height);
        }
        GpuTexture texture = device.createTexture(location.toString(), GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING, format, width, height, 1, 1);
        try {
            GpuTextureView view = device.createTextureView(texture);
            this.resources = new TextureResources(texture, view, Objects.requireNonNull(sampler));
        } catch (RuntimeException ex) {
            texture.close();
            throw ex;
        }
        TEXTURES.put(location, this);
        this.register(new ExternalTextureProvider(this.resources));
    }

    /**
     * Replaces the provider in the texture manager. It has to be an {@link ExternalTextureProvider} for {@link #getResources()}, because the texture closes itself.
     */
    void register(@NotNull ExternalTextureProvider provider) {
        Minecraft.getInstance().getTextureManager().registerProvider(this.location, provider);
    }

    /**
     * Uploads pixels to a part of the texture. They get copied right away, so the buffer can get used for something else afterwards. Does nothing if the texture is closed.
     *
     * @param pixels A direct buffer. The pixels start at its position, row by row from top to bottom and without gaps. RGBA textures need the bytes in the order red, green, blue, alpha.
     */
    @Override
    public void write(@NotNull ByteBuffer pixels, int x, int y, int width, int height) {
        if (this.closed) return;
        RenderSystem.getDevice().createCommandEncoder().writeToTexture(this.resources.texture(), pixels, 0, 0, x, y, width, height);
    }

    @Override
    @NotNull
    public Identifier getLocation() {
        return this.location;
    }

    public int getWidth() {
        return this.width;
    }

    public int getHeight() {
        return this.height;
    }

    /**
     * For own render passes. Never close anything of it.
     */
    @NotNull
    public TextureResources getResources() {
        return this.resources;
    }

    public boolean isClosed() {
        return this.closed;
    }

    /**
     * Frees the texture at the start of the next frame, see {@link TextureReleaser}. Closing it again does nothing.
     */
    @Override
    public void close() {
        synchronized (this) {
            if (this.closed) return;
            this.closed = true;
        }
        TextureReleaser.run(this::free);
    }

    private void free() {
        if (TEXTURES.remove(this.location, this)) Minecraft.getInstance().getTextureManager().release(this.location);
        this.resources.close();
    }

}
