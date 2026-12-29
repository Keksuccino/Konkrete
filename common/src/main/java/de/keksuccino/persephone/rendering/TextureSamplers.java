package de.keksuccino.persephone.rendering;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.AddressMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import org.jetbrains.annotations.NotNull;

/**
 * Finds the right sampler for a texture that gets drawn with an own {@link net.minecraft.client.gui.render.TextureSetup}, or with the {@code blit} of {@link GuiTextures} that takes a GPU texture. A
 * sampler tells the GPU how to read a texture, and here it's about what the texture shows outside of its edges.
 *
 * <pre>{@code
 * TextureHandle handle = Minecraft.getInstance().getTextureManager().getTexture(texture);
 * TextureSetup setup = TextureSetup.singleTexture(handle.textureView(), TextureSamplers.clampToEdge(handle.sampler()));
 * }</pre>
 *
 * <p>The methods don't change the given sampler. They return another one with the same filter and mipmaps, which Minecraft shares with everything else in the game. So <b>never close it</b>, or
 * textures break everywhere. All of these samplers already exist, so calling this in every frame costs nearly nothing.</p>
 */
public final class TextureSamplers {

    private TextureSamplers() {
    }

    /**
     * Returns a sampler that repeats the last pixel at the edges of the texture. Everything that draws a whole texture smoothly should use this, or the edges get mixed with the color of the opposite
     * edge.
     */
    @NotNull
    public static GpuSampler clampToEdge(@NotNull GpuSampler sampler) {
        return withAddressMode(sampler, AddressMode.CLAMP_TO_EDGE);
    }

    /**
     * Returns a sampler that repeats the whole texture, for example to fill a big area with it. The texture coordinates have to go above 1 for that: with 0 to 3, it shows up three times.
     */
    @NotNull
    public static GpuSampler repeat(@NotNull GpuSampler sampler) {
        return withAddressMode(sampler, AddressMode.REPEAT);
    }

    @NotNull
    private static GpuSampler withAddressMode(@NotNull GpuSampler sampler, @NotNull AddressMode mode) {
        if ((sampler.getAddressModeU() == mode) && (sampler.getAddressModeV() == mode)) return sampler;
        // Vanilla creates samplers with mipmaps without a maximum level of detail
        return RenderSystem.getSamplerCache().getSampler(mode, mode, sampler.getMinFilter(), sampler.getMagFilter(), sampler.getMaxLod().isEmpty());
    }

}
