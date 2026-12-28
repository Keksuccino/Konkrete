package de.keksuccino.persephone.rendering.glsl;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector4f;
import java.util.Objects;

/**
 * The two textures of a buffer. The buffer renders into one of them, while the other one still has its last image. After every frame, both get swapped.
 */
final class GlslPingPongTarget implements AutoCloseable {

    /** Buffers often store numbers that are no colors, so they need more than 8 bits and values outside of 0 to 1. */
    static final GpuFormat FORMAT = GpuFormat.RGBA16_FLOAT;

    private final String name;
    @Nullable
    private TextureTarget lastImage;
    @Nullable
    private TextureTarget newImage;
    private int width;
    private int height;

    GlslPingPongTarget(@NotNull String name) {
        this.name = name;
    }

    /**
     * Creates new, empty textures if the size changed.
     *
     * @return If the last image is gone.
     */
    boolean resize(int width, int height) {
        if ((this.lastImage != null) && (this.newImage != null) && (this.width == width) && (this.height == height)) return false;
        this.close();
        this.width = width;
        this.height = height;
        this.lastImage = new TextureTarget(this.name + " 1", width, height, FORMAT, null);
        this.newImage = new TextureTarget(this.name + " 2", width, height, FORMAT, null);
        CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
        encoder.clearColorTexture(Objects.requireNonNull(this.lastImage.getColorTexture()), new Vector4f(0.0F));
        encoder.clearColorTexture(Objects.requireNonNull(this.newImage.getColorTexture()), new Vector4f(0.0F));
        return true;
    }

    /**
     * The image of the last frame. Only call this after {@link #resize(int, int)}.
     */
    @NotNull
    GpuTextureView getLastImage() {
        return Objects.requireNonNull(Objects.requireNonNull(this.lastImage).getColorTextureView());
    }

    /**
     * The image of the current frame. Only call this after {@link #resize(int, int)}.
     */
    @NotNull
    GpuTextureView getNewImage() {
        return Objects.requireNonNull(Objects.requireNonNull(this.newImage).getColorTextureView());
    }

    int getWidth() {
        return this.width;
    }

    int getHeight() {
        return this.height;
    }

    void swap() {
        TextureTarget oldImage = this.lastImage;
        this.lastImage = this.newImage;
        this.newImage = oldImage;
    }

    @Override
    public void close() {
        if (this.lastImage != null) this.lastImage.destroyBuffers();
        if (this.newImage != null) this.newImage.destroyBuffers();
        this.lastImage = null;
        this.newImage = null;
    }

}
