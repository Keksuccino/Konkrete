package de.keksuccino.persephone.rendering.glsl;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import de.keksuccino.persephone.rendering.texture.RenderableTexture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureHandle;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * What a sampler of a shader reads from.
 *
 * @param width The size the shader gets told, 0 if there is no real texture.
 */
record GlslTexture(@NotNull GpuTextureView view, @NotNull GpuSampler sampler, int width, int height) {

    /**
     * Every sampler needs a texture, so the ones without one get the missing texture of Minecraft.
     */
    @NotNull
    static GlslTexture missing() {
        TextureHandle texture = Minecraft.getInstance().getTextureManager().getTexture(RenderableTexture.MISSING_TEXTURE);
        return new GlslTexture(texture.textureView(), texture.sampler(), 0, 0);
    }

    @NotNull
    static GlslTexture of(@Nullable RenderableTexture texture, @NotNull GlslTexture missing) {
        Identifier location = (texture != null) ? texture.getTextureLocation() : null;
        if (location == null) return missing;
        TextureHandle handle = Minecraft.getInstance().getTextureManager().getTexture(location);
        if (handle.textureView().isClosed()) return missing;
        return new GlslTexture(handle.textureView(), handle.sampler(), Math.max(0, texture.getWidth()), Math.max(0, texture.getHeight()));
    }

    @NotNull
    static GlslTexture ofBuffer(@NotNull GlslPingPongTarget buffer, boolean currentFrame) {
        return new GlslTexture(currentFrame ? buffer.getNewImage() : buffer.getLastImage(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR), buffer.getWidth(), buffer.getHeight());
    }

}
