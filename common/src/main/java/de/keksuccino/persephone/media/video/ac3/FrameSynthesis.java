package de.keksuccino.persephone.media.video.ac3;

import org.jetbrains.annotations.NotNull;

/**
 * Finishes the spectrums of a frame, and turns them into samples.<br><br>
 *
 * <b>All of this must stay behind {@link FrameReader}, and go through the frame channel by channel, for legal reasons.</b> There are two patents (US 8891776 and US 9620132, until 2031) on decoding
 * frames with the {@link HybridTransform} block by block in a single pass, where the second transform already gets undone while the first block is decoded. So never move {@link #undoHybridTransform}
 * into the reader, and never put the loops over the channels in here into one over the blocks. Only {@link #undoRematrixing} needs two channels at once, but the second transform is already undone in
 * all blocks then.<br><br>
 *
 * The other rule is the one of {@link Ac3Decoder}: every channel gets decoded completely.
 */
final class FrameSynthesis {

    private final NoiseGenerator noise;
    private final BlockSynthesis blockSynthesis = new BlockSynthesis();
    private final TransientRepair transientRepair = new TransientRepair();

    /**
     * @param noise Fills bins without a mantissa.
     */
    FrameSynthesis(@NotNull NoiseGenerator noise) {
        this.noise = noise;
    }

    /**
     * Forgets the last frame. The next one fades in then.
     */
    void reset() {
        this.blockSynthesis.reset();
        this.transientRepair.reset();
    }

    /**
     * Calculates the samples of a frame.
     *
     * @param frame The frame. Its spectrums get changed.
     * @param samples Gets the samples of every channel, with the range of 16-bit samples.
     */
    void write(@NotNull FrameReader frame, float @NotNull [] @NotNull [] samples) {
        for (int channel = 0; channel < frame.channels.length; channel++) {
            if (frame.settings.hybrid[channel]) this.undoHybridTransform(frame, channel);
        }
        for (int channel = 0; channel < frame.header.mode.channels; channel++) this.decouple(frame, channel);
        if (frame.header.mode == ChannelMode.STEREO) undoRematrixing(frame);
        for (int channel = 0; channel < frame.header.getChannels(); channel++) this.synthesize(frame, channel, samples[channel]);
        if (frame.header.extended) {
            this.transientRepair.process(samples, frame.header.mode.channels, frame.header.blocks * BlockSynthesis.BLOCK_SAMPLES, frame.settings);
        } else {
            this.transientRepair.reset();
        }
    }

    private void undoHybridTransform(@NotNull FrameReader frame, int channel) {
        CodedChannel coded = frame.channels[channel];
        float[][] spectrums = frame.spectrums[channel];
        HybridTransform.undo(spectrums, coded.start, coded.end);
        // The channels that use the coupling channel get their own noise
        if (channel == FrameReader.COUPLING) return;
        for (int block = 0; block < frame.header.blocks; block++) {
            if (frame.blocks[block].noisy[channel]) this.addNoise(coded, spectrums[block]);
        }
    }

    /**
     * Fills the bins without a mantissa. For other channels, {@link MantissaReader} already does it.
     */
    private void addNoise(@NotNull CodedChannel coded, float @NotNull [] spectrum) {
        for (int bin = coded.start; bin < coded.end; bin++) {
            if (coded.quantizers[bin] == 0) spectrum[bin] = this.noise.next() * (HybridTransform.NOISE_SCALE * MantissaReader.getScale(coded.exponents[bin]));
        }
    }

    private void decouple(@NotNull FrameReader frame, int channel) {
        for (int i = 0; i < frame.header.blocks; i++) {
            Block block = frame.blocks[i];
            if (!block.coupling.coupled[channel]) continue;
            block.coupling.decouple(channel, frame.spectrums[FrameReader.COUPLING][i], frame.couplingNoiseLevels[i], frame.spectrums[channel][i], block.noisy[channel] ? this.noise : null);
        }
    }

    /**
     * Section 6.5.4: calculates left and right from their sum and their difference. That only works for bins that both channels have.
     */
    private static void undoRematrixing(@NotNull FrameReader frame) {
        for (int i = 0; i < frame.header.blocks; i++) {
            Block block = frame.blocks[i];
            float[] left = frame.spectrums[0][i];
            float[] right = frame.spectrums[1][i];
            for (int band = 0; band < block.rematrixingBands; band++) {
                if (!block.rematrixed[band]) continue;
                int end = Math.min(Block.REMATRIXING_BANDS[band + 1], block.rematrixingEnd);
                for (int bin = Block.REMATRIXING_BANDS[band]; bin < end; bin++) {
                    float sum = left[bin];
                    float difference = right[bin];
                    left[bin] = sum + difference;
                    right[bin] = sum - difference;
                }
            }
        }
    }

    /**
     * Does the last steps for all blocks of a channel: the spectral extension, the volume and the transform.
     */
    private void synthesize(@NotNull FrameReader frame, int channel, float @NotNull [] samples) {
        boolean secondProgram = (frame.header.mode == ChannelMode.TWO_PROGRAMS) && (channel == 1);
        for (int i = 0; i < frame.header.blocks; i++) {
            Block block = frame.blocks[i];
            float[] spectrum = frame.spectrums[channel][i];
            if ((channel < ChannelMode.MAX_CHANNELS) && block.extension.extended[channel]) block.extension.extend(channel, spectrum, frame.settings.borderCodes[channel], this.noise);
            float gain = block.gains[secondProgram ? 1 : 0];
            if (gain != 1.0F) multiply(spectrum, gain);
            this.blockSynthesis.write(channel, spectrum, block.shortBlocks[channel], samples, i * BlockSynthesis.BLOCK_SAMPLES);
        }
    }

    private static void multiply(float @NotNull [] spectrum, float factor) {
        for (int bin = 0; bin < spectrum.length; bin++) spectrum[bin] *= factor;
    }

}
