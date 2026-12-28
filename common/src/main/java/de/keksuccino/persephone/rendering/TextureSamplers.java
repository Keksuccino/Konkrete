package de.keksuccino.persephone.rendering;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.AddressMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import org.jetbrains.annotations.NotNull;

/**
 * Changes what a texture shows outside of its edges. The filter and the mipmaps of the sampler stay the same.
 */
public final class TextureSamplers {

    private TextureSamplers() {
    }

    /**
     * Repeats the last pixel at the edges. Everything that draws a whole texture smoothly should use this, or the edges get mixed with the color of the opposite edge.
     */
    @NotNull
    public static GpuSampler clampToEdge(@NotNull GpuSampler sampler) {
        return withAddressMode(sampler, AddressMode.CLAMP_TO_EDGE);
    }

    /**
     * Repeats the whole texture, for example to fill a big area with it.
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
