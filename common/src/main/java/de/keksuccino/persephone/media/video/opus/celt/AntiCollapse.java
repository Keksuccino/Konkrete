package de.keksuccino.persephone.media.video.opus.celt;

import org.jetbrains.annotations.NotNull;

/**
 * Fills blocks of transient frames that have no sound at all in a band with quiet noise (RFC 6716, section 4.3.5). Holes in the spectrum that are this short can be heard.
 */
final class AntiCollapse {

    private AntiCollapse() {
    }

    /**
     * Fills the empty blocks of all bands with noise. Has to run after {@link EnergyEnvelope#readFinal(de.keksuccino.persephone.media.video.opus.RangeDecoder, FrameSettings, BitAllocation)}, because
     * it needs the complete energies, but before they get applied to the spectra.
     *
     * @param masks For every channel and band, a bit mask of the blocks that have any sound.
     * @param spectra The normalized spectra. They get changed, and stay normalized.
     * @param seed What {@link SpectrumDecoder#read} returned. With any other value, the noise would be different from the one of other decoders.
     */
    static void apply(@NotNull FrameSettings frame, @NotNull BitAllocation allocation, @NotNull EnergyEnvelope envelope, int @NotNull [] @NotNull [] masks, float @NotNull [] @NotNull [] spectra, int seed) {
        int blocks = frame.getBlocks();
        int allBlocks = (1 << blocks) - 1;
        for (int band = frame.startBand; band < frame.endBand; band++) {
            int blockSize = Bands.EDGES[band + 1] - Bands.EDGES[band];
            int size = blockSize << frame.sizeShift;
            int start = Bands.EDGES[band] << frame.sizeShift;
            // In eighths of a bit per bin. Every bit halves the steps between the possible values, and only sounds with less than half a step get lost, so the noise doesn't get louder than that
            int depth = ((allocation.shapeBits[band] + 1) / blockSize) >> frame.sizeShift;
            float limit = 0.5F * (float) Math.pow(2.0D, -0.125D * depth);
            for (int channel = 0; channel < frame.channels; channel++) {
                int mask = masks[channel][band];
                if ((mask & allBlocks) == allBlocks) continue;
                float rise = Math.max(envelope.energies[channel][band] - envelope.getRecentMinimum(frame.channels, channel, band), 0.0F);
                // Every block with noise gets the energy that the whole band had when it was the quietest in the last two frames
                float noise = (float) (Math.sqrt(blocks) * Math.pow(2.0D, -rise));
                noise = Math.min(noise, limit) / (float) Math.sqrt(size);
                float[] spectrum = spectra[channel];
                for (int block = 0; block < blocks; block++) {
                    if (((mask >> block) & 1) != 0) continue;
                    for (int i = start + block; i < (start + size); i += blocks) {
                        seed = UnitVectors.nextRandom(seed);
                        spectrum[i] = ((seed & 0x8000) != 0) ? noise : -noise;
                    }
                }
                UnitVectors.normalize(spectrum, start, size, 1.0F);
            }
        }
    }

}
