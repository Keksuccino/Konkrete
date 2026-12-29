package de.keksuccino.persephone.media.video.opus.celt;

import org.jetbrains.annotations.NotNull;

/**
 * Continues tones and voices when frames are missing, by repeating the last period of the signal.
 */
final class PeriodicExtension {

    /** The search first uses every 4 samples as one. */
    private static final int COARSE_STEP = 4;
    private static final int COARSE_LENGTH = ChannelOutput.HISTORY / COARSE_STEP;
    private static final int MIN_PERIOD = 100;
    private static final int MAX_PERIOD = 1000;
    /** How many of the last samples get compared with the ones a period before them. */
    private static final int WINDOW = ChannelOutput.HISTORY / 2;
    /** Signals that are less similar to the ones a period before them aren't periodic. */
    private static final float MIN_SIMILARITY = 0.4F;

    private final float[] coarse = new float[COARSE_LENGTH];
    private final float[] extension = new float[Bands.MAX_FRAME + Bands.SHORT_BLOCK];
    /** The mirrored end of the block before the gap. */
    private final float[] lastBlock = new float[ChannelOutput.HALF_OVERLAP];
    /** All channels have the same period, otherwise the direction of the sound would change. */
    private int period;
    /** The last period of every channel. */
    private final float[][] periods = new float[2][MAX_PERIOD];
    /** Where the next frame starts in the period, and how loud it is there. */
    private int phase;
    private float level;

    /**
     * Has to be called at the start of every gap.
     *
     * @return false if the signal isn't periodic.
     */
    boolean start(@NotNull ChannelOutput @NotNull [] outputs) {
        if (!this.findPeriod(outputs)) return false;
        int blend = this.period / 4;
        for (int channel = 0; channel < outputs.length; channel++) {
            float[] signal = outputs[channel].signal;
            float[] target = this.periods[channel];
            int start = outputs[channel].position - this.period;
            System.arraycopy(signal, start, target, 0, this.period);
            // The end of the period moves over to what came before its start, otherwise there would be a jump whenever it starts again
            for (int i = this.period - blend; i < this.period; i++) {
                float weight = (i - (this.period - blend) + 1) / (float) (blend + 1);
                target[i] += (signal[start - this.period + i] - target[i]) * weight;
            }
        }
        this.phase = 0;
        this.level = 1.0F;
        return true;
    }

    private boolean findPeriod(@NotNull ChannelOutput @NotNull [] outputs) {
        float[] coarse = this.coarse;
        for (int i = 0; i < COARSE_LENGTH; i++) {
            float sum = 0.0F;
            for (ChannelOutput output : outputs) {
                int position = output.position - ChannelOutput.HISTORY + (i * COARSE_STEP);
                for (int j = 0; j < COARSE_STEP; j++) sum += output.signal[position + j];
            }
            coarse[i] = sum;
        }
        int window = WINDOW / COARSE_STEP;
        int start = COARSE_LENGTH - window;
        float energy = UnitVectors.getProduct(coarse, start, coarse, start, window);
        float best = 0.0F;
        int bestLag = 0;
        for (int lag = MIN_PERIOD / COARSE_STEP; lag <= (MAX_PERIOD / COARSE_STEP); lag++) {
            float product = UnitVectors.getProduct(coarse, start, coarse, start - lag, window);
            float similarity = product / (float) Math.sqrt((energy * UnitVectors.getProduct(coarse, start - lag, coarse, start - lag, window)) + 1.0F);
            if (similarity > best) {
                best = similarity;
                bestLag = lag;
            }
        }
        if (best < MIN_SIMILARITY) return false;

        best = Float.NEGATIVE_INFINITY;
        for (int period = Math.max((bestLag - 1) * COARSE_STEP, MIN_PERIOD); period <= Math.min((bestLag + 1) * COARSE_STEP, MAX_PERIOD); period++) {
            float product = 0.0F;
            float energyBefore = 1.0F;
            for (ChannelOutput output : outputs) {
                int position = output.position - WINDOW;
                product += UnitVectors.getProduct(output.signal, position, output.signal, position - period, WINDOW);
                energyBefore += UnitVectors.getProduct(output.signal, position - period, output.signal, position - period, WINDOW);
            }
            float similarity = product / (float) Math.sqrt(energyBefore);
            if (similarity > best) {
                best = similarity;
                this.period = period;
            }
        }
        return true;
    }

    /**
     * Writes a frame to the signals of all channels, as if it came from the inverse MDCT and the post-filter. The end of the last block gets faded into it, and the next frame can overlap it like any other.
     *
     * @param samples Up to 960.
     * @param fade How loud the end of the frame is, compared to its start.
     */
    void write(@NotNull ChannelOutput @NotNull [] outputs, int samples, float fade) {
        for (int channel = 0; channel < outputs.length; channel++) this.write(outputs[channel], this.periods[channel], samples, fade);
        this.phase = (this.phase + samples) % this.period;
        this.level *= fade;
    }

    private void write(@NotNull ChannelOutput output, float @NotNull [] period, int samples, float fade) {
        output.startFrame(samples);
        float[] signal = output.signal;
        float[] extension = this.extension;
        int start = output.position;
        int phase = this.phase;
        float level = this.level;
        float step = (level * (1.0F - fade)) / samples;
        for (int i = 0; i < (samples + Bands.SHORT_BLOCK); i++) {
            extension[i] = level * period[phase];
            level -= step;
            if (++phase == this.period) phase = 0;
        }

        // The end of the last block isn't filtered yet, so the start of the extension must not be filtered either until both are mixed
        System.arraycopy(signal, start, this.lastBlock, 0, this.lastBlock.length);
        System.arraycopy(extension, 0, signal, start, samples);
        output.postFilter.remove(signal, start);
        // What the encoder and the inverse MDCT do with the overlapping parts of a block
        float[] window = ChannelOutput.WINDOW;
        int last = Bands.SHORT_BLOCK - 1;
        for (int i = 0; i < ChannelOutput.HALF_OVERLAP; i++) {
            float low = window[i];
            float high = window[last - i];
            signal[start + last - i] = (high * signal[start + last - i]) - (low * signal[start + i]);
            signal[start + samples + i] = (high * extension[samples + i]) + (low * extension[samples + last - i]);
        }
        System.arraycopy(this.lastBlock, 0, signal, start, this.lastBlock.length);
        output.overlap(0);
        output.postFilter.finish(signal, start);
    }

}
