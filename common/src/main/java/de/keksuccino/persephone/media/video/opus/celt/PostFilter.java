package de.keksuccino.persephone.media.video.opus.celt;

import org.jetbrains.annotations.NotNull;

/**
 * The post-filter (RFC 6716, section 4.3.7.1). It makes the harmonics of a tone louder that the encoder made quieter, by adding what came one period before. Every channel needs its own instance.<br><br>
 *
 * New parameters start 120 samples after the start of a frame, because the samples before that are still mixed with the last block. They get faded in over the next 120 samples. In the shortest frames,
 * that's already the next frame.
 */
final class PostFilter {

    /** The filter reads up to this many samples before the current one. */
    static final int MAX_DISTANCE = 1024;
    /**
     * The factors g0, g1 and g2 of all tapsets. g0 is for the sample one period before, g1 and g2 are for its neighbors on both sides. So the higher the tapset, the less these neighbors count.
     */
    private static final float[][] TAPS = {{0.3066406250F, 0.2170410156F, 0.1296386719F}, {0.4638671875F, 0.2680664062F, 0.0F}, {0.7998046875F, 0.1000976562F, 0.0F}};
    private static final int FADE = Bands.SHORT_BLOCK;

    /** The filter of the last sample. The period is only important if there is a gain. */
    private int period;
    private float gain;
    private int tapset;
    /** The filter for the start of the next frame. */
    private int nextPeriod;
    private float nextGain;
    private int nextTapset;

    void reset() {
        this.gain = 0.0F;
        this.nextGain = 0.0F;
    }

    /**
     * Filters one frame. The samples before it have to be the filtered ones. The first 120 samples still use the parameters of the last call.
     *
     * @param period 15 to 1022 samples. With a gain of 0, it can be anything.
     * @param gain 0 switches the filter off.
     * @param tapset 0 to 2, see {@link #TAPS}.
     */
    void apply(float @NotNull [] signal, int start, int samples, int period, float gain, int tapset) {
        this.applyNext(signal, start, FADE);
        this.nextPeriod = period;
        this.nextGain = gain;
        this.nextTapset = tapset;
        if (samples > FADE) this.applyNext(signal, start + FADE, samples - FADE);
    }

    /**
     * Filters the first 120 samples of a frame and switches the filter off behind them.
     */
    void finish(float @NotNull [] signal, int start) {
        this.applyNext(signal, start, FADE);
        this.gain = 0.0F;
        this.nextGain = 0.0F;
    }

    /**
     * Undoes the filter for 120 finished samples, so that {@link #finish(float[], int)} gives the same samples again.
     */
    void remove(float @NotNull [] signal, int start) {
        if ((this.gain == 0.0F) && (this.nextGain == 0.0F)) return;
        // Backwards, because the filter needs finished samples before the current one
        for (int i = FADE - 1; i >= 0; i--) signal[start + i] -= this.getFaded(signal, start, i);
    }

    private void applyNext(float @NotNull [] signal, int start, int samples) {
        int faded = 0;
        if ((this.gain != this.nextGain) || ((this.gain != 0.0F) && ((this.period != this.nextPeriod) || (this.tapset != this.nextTapset)))) {
            for (int i = 0; i < FADE; i++) signal[start + i] += this.getFaded(signal, start, i);
            faded = FADE;
            this.period = this.nextPeriod;
            this.gain = this.nextGain;
            this.tapset = this.nextTapset;
        }
        if (this.gain != 0.0F) filter(signal, start + faded, samples - faded, this.period, this.gain, TAPS[this.tapset]);
    }

    private static void filter(float @NotNull [] signal, int start, int samples, int period, float gain, float @NotNull [] taps) {
        float factor0 = gain * taps[0];
        float factor1 = gain * taps[1];
        float factor2 = gain * taps[2];
        int source = start - period;
        // The 5 samples around the one before a period, which move on by one with every sample
        float before2 = signal[source - 2];
        float before1 = signal[source - 1];
        float center = signal[source];
        float after1 = signal[source + 1];
        for (int i = 0; i < samples; i++) {
            float after2 = signal[source + i + 2];
            signal[start + i] += (factor0 * center) + (factor1 * (before1 + after1)) + (factor2 * (before2 + after2));
            before2 = before1;
            before1 = center;
            center = after1;
            after1 = after2;
        }
    }

    /**
     * What the filter adds to a sample while it moves from the current parameters to the next ones.
     *
     * @param i 0 to 119, relative to the start.
     */
    private float getFaded(float @NotNull [] signal, int start, int i) {
        float weight = ChannelOutput.WINDOW[i] * ChannelOutput.WINDOW[i];
        // Any source is fine for a filter without a gain
        int source = start + i - ((this.gain != 0.0F) ? this.period : this.nextPeriod);
        int nextSource = start + i - ((this.nextGain != 0.0F) ? this.nextPeriod : this.period);
        return ((1.0F - weight) * this.gain * getSum(signal, source, TAPS[this.tapset])) + (weight * this.nextGain * getSum(signal, nextSource, TAPS[this.nextTapset]));
    }

    private static float getSum(float @NotNull [] signal, int i, float @NotNull [] taps) {
        return (taps[0] * signal[i]) + (taps[1] * (signal[i - 1] + signal[i + 1])) + (taps[2] * (signal[i - 2] + signal[i + 2]));
    }

}
