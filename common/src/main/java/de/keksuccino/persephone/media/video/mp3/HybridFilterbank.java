package de.keksuccino.persephone.media.video.mp3;

import org.jetbrains.annotations.NotNull;
import java.util.Arrays;

/**
 * Turns the spectrum of a granule into 18 samples for each of the 32 subbands, for one channel (sections 4.3.12.1 to 4.3.12.5). It's called hybrid, because the subbands themselves come from another
 * filterbank, the {@link PolyphaseFilterbank}, and this one splits each of them into 18 lines.<br><br>
 *
 * Every subband has an inverse MDCT with 18 lines, or three with 6 lines for short blocks. An inverse MDCT gives twice as many samples as it has lines, and neighboring blocks overlap by half. The class
 * keeps the second half of the last granule for that.<br><br>
 *
 * For a block with N lines X, the 2 N samples are {@code y[i] = sum of X[k] * cos(pi / N * (i + 0.5 + N / 2) * (k + 0.5))}. As in {@link de.keksuccino.persephone.media.video.audio.InverseMdct}, all of
 * them are mirrored copies of the N values {@code u[n] = sum of X[k] * cos(pi / N * (n + 0.5) * (k + 0.5))}. These get calculated like this:
 * <ol>
 *     <li>{@code u[n] * 2 * cos(pi / N * (n + 0.5) / 2)} is a sum with {@code cos(pi / N * (n + 0.5) * k)}, if every line gets the one before it added. The windows have the missing division in
 *     them, so it costs nothing.</li>
 *     <li>The sum over the even k is the same for n and N - 1 - n, and the sum over the odd k only changes its sign. So half of the values are enough.</li>
 *     <li>The odd k need the first step once more. After that, both sums have the same form with N / 2 lines.</li>
 * </ol>
 */
final class HybridFilterbank {

    static final int SUBBANDS = 32;
    static final int SUBBAND_LINES = 18;

    /** From table 60: how much neighboring subbands leak into each other, for the 8 lines next to their border. */
    private static final double[] ALIAS_COEFFICIENTS = { -0.6D, -0.535D, -0.33D, -0.185D, -0.095D, -0.041D, -0.0142D, -0.0037D };
    private static final float[] ALIAS_SELF = new float[ALIAS_COEFFICIENTS.length];
    private static final float[] ALIAS_OTHER = new float[ALIAS_COEFFICIENTS.length];

    private static final float COS_10 = (float) Math.cos(Math.PI / 18.0D);
    private static final float COS_20 = (float) Math.cos(Math.PI / 9.0D);
    private static final float COS_30 = (float) Math.cos(Math.PI / 6.0D);
    private static final float COS_40 = (float) Math.cos((2.0D * Math.PI) / 9.0D);
    private static final float COS_50 = (float) Math.cos((5.0D * Math.PI) / 18.0D);
    private static final float COS_70 = (float) Math.cos((7.0D * Math.PI) / 18.0D);
    private static final float COS_80 = (float) Math.cos((4.0D * Math.PI) / 9.0D);
    /** The division for the odd k with 18 lines and with 6 lines. */
    private static final float[] LONG_ODD_FACTORS = createFactors(9);
    private static final float[] SHORT_ODD_FACTORS = createFactors(3);
    /** For every type of long blocks, first for the even and then for the odd subbands, see {@link #createLongWindow(int, boolean)}. */
    private static final float[][][] LONG_WINDOWS = new float[4][2][];
    private static final float[][] SHORT_WINDOWS = { createShortWindow(false), createShortWindow(true) };

    static {
        for (int i = 0; i < ALIAS_COEFFICIENTS.length; i++) {
            double c = ALIAS_COEFFICIENTS[i];
            ALIAS_SELF[i] = (float) (1.0D / Math.sqrt(1.0D + (c * c)));
            ALIAS_OTHER[i] = (float) (c / Math.sqrt(1.0D + (c * c)));
        }
        for (int blockType = 0; blockType < 4; blockType++) {
            if (blockType == GranuleInfo.SHORT_BLOCKS) continue;
            LONG_WINDOWS[blockType][0] = createLongWindow(blockType, false);
            LONG_WINDOWS[blockType][1] = createLongWindow(blockType, true);
        }
    }

    /** The second half of the last blocks, 18 samples per subband behind each other. It's already multiplied with the window. */
    private final float[] overlap = new float[SUBBANDS * SUBBAND_LINES];
    /** Behind the last subband whose overlap isn't silent. */
    private int overlapSubbands;
    /** For the sums over the even and the odd k. */
    private final float[] work = new float[SUBBAND_LINES];
    /** The three short blocks together. */
    private final float[] shortSamples = new float[2 * SUBBAND_LINES];

    /**
     * {@code 1 / (2 * cos(pi / N * (n + 0.5) / 2))} for all n of a sum with N lines.
     */
    private static float @NotNull [] createFactors(int lines) {
        float[] factors = new float[lines];
        for (int n = 0; n < lines; n++) factors[n] = (float) (0.5D / Math.cos((Math.PI / (2 * lines)) * (n + 0.5D)));
        return factors;
    }

    /**
     * Creates the window of a long block (section 4.3.12.3), with everything in it that would need an own multiplication otherwise: the division from the description of the class, the signs of the
     * mirrored copies, and the frequency inversion of the odd subbands.
     *
     * @param oddSubband In these, every second sample gets inverted (section 4.3.12.5).
     */
    private static float @NotNull [] createLongWindow(int blockType, boolean oddSubband) {
        float[] window = new float[2 * SUBBAND_LINES];
        for (int i = 0; i < window.length; i++) {
            // The stop window is the start window backwards
            int position = (blockType == GranuleInfo.STOP_BLOCK) ? (35 - i) : i;
            double value = Math.sin((Math.PI / 36.0D) * (position + 0.5D));
            if ((blockType != GranuleInfo.NORMAL_BLOCK) && (position >= 18)) {
                value = (position < 24) ? 1.0D : ((position < 30) ? Math.sin((Math.PI / 12.0D) * ((position - 18) + 0.5D)) : 0.0D);
            }
            window[i] = (float) (value * getCopyFactor(i, SUBBAND_LINES) * ((oddSubband && ((i & 1) != 0)) ? -1.0D : 1.0D));
        }
        return window;
    }

    private static float @NotNull [] createShortWindow(boolean oddSubband) {
        float[] window = new float[12];
        for (int i = 0; i < window.length; i++) {
            // The short blocks start at the samples 6, 12 and 18, so odd samples of a block are also odd ones of the granule
            window[i] = (float) (Math.sin((Math.PI / 12.0D) * (i + 0.5D)) * getCopyFactor(i, 6) * ((oddSubband && ((i & 1) != 0)) ? -1.0D : 1.0D));
        }
        return window;
    }

    /**
     * What a value has to get multiplied with to become the sample i of a block: the division of the first step, and the sign of the mirrored copy.
     */
    private static double getCopyFactor(int i, int lines) {
        // The index in the endless sequence of u, which is mirrored at every multiple of the number of lines
        int index = i + (lines / 2);
        int n = (index < lines) ? index : ((index < (2 * lines)) ? ((2 * lines) - 1 - index) : (index - (2 * lines)));
        double sign = (index < lines) ? 1.0D : -1.0D;
        return (sign * 0.5D) / Math.cos((Math.PI / (2 * lines)) * (n + 0.5D));
    }

    void reset() {
        Arrays.fill(this.overlap, 0.0F);
        this.overlapSubbands = 0;
    }

    /**
     * Transforms a granule.
     *
     * @param spectrum The lines. They get changed.
     * @param end Behind the last line that isn't 0. Everything above only costs time, but doesn't change the result.
     * @param info The kind of the blocks.
     * @param samples Gets one sample of all 32 subbands, 18 times behind each other.
     */
    void transform(float @NotNull [] spectrum, int end, @NotNull GranuleInfo info, float @NotNull [] samples) {
        int used = (end + (SUBBAND_LINES - 1)) / SUBBAND_LINES;
        int longSubbands = (info.blockType == GranuleInfo.SHORT_BLOCKS) ? info.mixedSubbands : SUBBANDS;
        for (int border = 1; border <= Math.min(used, longSubbands - 1); border++) reduceAlias(spectrum, border * SUBBAND_LINES);
        // Something of the last subband can be in the next one, too
        if ((used > 0) && (used < longSubbands)) used++;

        for (int subband = 0; subband < used; subband++) {
            int blockType = (subband < info.mixedSubbands) ? GranuleInfo.NORMAL_BLOCK : info.blockType;
            if (blockType == GranuleInfo.SHORT_BLOCKS) {
                this.transformShort(spectrum, subband, samples);
            } else {
                transformLong(spectrum, subband, LONG_WINDOWS[blockType][subband & 1], this.overlap, this.work, samples);
            }
        }
        this.finishSilentSubbands(used, samples);
    }

    /**
     * Neighboring subbands of the {@link PolyphaseFilterbank} overlap, so frequencies close to their border show up in both of them. This undoes it (section 4.3.12.1).
     *
     * @param border The first line of the upper subband.
     */
    private static void reduceAlias(float @NotNull [] spectrum, int border) {
        for (int i = 0; i < ALIAS_SELF.length; i++) {
            float lower = spectrum[border - 1 - i];
            float upper = spectrum[border + i];
            spectrum[border - 1 - i] = (lower * ALIAS_SELF[i]) - (upper * ALIAS_OTHER[i]);
            spectrum[border + i] = (upper * ALIAS_SELF[i]) + (lower * ALIAS_OTHER[i]);
        }
    }

    /**
     * Transforms a subband with a long block, applies the window and adds the overlap of the last granule.
     */
    private static void transformLong(float @NotNull [] spectrum, int subband, float @NotNull [] window, float @NotNull [] overlap, float @NotNull [] work, float @NotNull [] samples) {
        int x = subband * SUBBAND_LINES;
        // The first step: every line gets the one before it added
        float y1 = spectrum[x] + spectrum[x + 1];
        float y3 = spectrum[x + 2] + spectrum[x + 3];
        float y5 = spectrum[x + 4] + spectrum[x + 5];
        float y7 = spectrum[x + 6] + spectrum[x + 7];
        float y9 = spectrum[x + 8] + spectrum[x + 9];
        float y11 = spectrum[x + 10] + spectrum[x + 11];
        float y13 = spectrum[x + 12] + spectrum[x + 13];
        float y15 = spectrum[x + 14] + spectrum[x + 15];
        float y17 = spectrum[x + 16] + spectrum[x + 17];
        sumCosines(spectrum[x], spectrum[x + 1] + spectrum[x + 2], spectrum[x + 3] + spectrum[x + 4], spectrum[x + 5] + spectrum[x + 6], spectrum[x + 7] + spectrum[x + 8], spectrum[x + 9] + spectrum[x + 10], spectrum[x + 11] + spectrum[x + 12], spectrum[x + 13] + spectrum[x + 14], spectrum[x + 15] + spectrum[x + 16], work, 0);
        sumCosines(y1, y1 + y3, y3 + y5, y5 + y7, y7 + y9, y9 + y11, y11 + y13, y13 + y15, y15 + y17, work, 9);
        // From the middle of both halves of the block to their ends
        int lowSample = (8 * SUBBANDS) + subband;
        int highSample = (9 * SUBBANDS) + subband;
        for (int n = 0; n < 9; n++) {
            float even = work[n];
            float odd = work[9 + n] * LONG_ODD_FACTORS[n];
            float difference = even - odd;
            float sum = even + odd;
            samples[lowSample] = overlap[x + 8 - n] + (difference * window[8 - n]);
            samples[highSample] = overlap[x + 9 + n] + (difference * window[9 + n]);
            overlap[x + 8 - n] = sum * window[26 - n];
            overlap[x + 9 + n] = sum * window[27 + n];
            lowSample -= SUBBANDS;
            highSample += SUBBANDS;
        }
    }

    /**
     * Calculates {@code output[n] = sum of z[k] * cos(pi / 9 * (n + 0.5) * k)} for n and k from 0 to 8. The even k are the same for n and 8 - n, and the odd ones only change their sign. Because of
     * cos(20) = cos(40) + cos(80) and cos(10) = cos(50) + cos(70), in degrees, three products are enough for each group of three sums.
     */
    private static void sumCosines(float z0, float z1, float z2, float z3, float z4, float z5, float z6, float z7, float z8, float @NotNull [] output, int start) {
        float even20 = COS_20 * (z2 + z4);
        float even40 = COS_40 * (z2 + z8);
        float even80 = COS_80 * (z4 - z8);
        float evenBase = z0 + (0.5F * z6);
        float evenRest = (z2 - z4) - z8;
        float odd10 = COS_10 * (z1 + z5);
        float odd50 = COS_50 * (z1 + z7);
        float odd70 = COS_70 * (z5 - z7);
        float odd30 = COS_30 * z3;

        float even0 = (evenBase + even20) - even80;
        float odd0 = (odd10 - odd70) + odd30;
        output[start] = even0 + odd0;
        output[start + 8] = even0 - odd0;
        float even1 = (z0 - z6) + (0.5F * evenRest);
        float odd1 = COS_30 * ((z1 - z5) - z7);
        output[start + 1] = even1 + odd1;
        output[start + 7] = even1 - odd1;
        float even2 = (evenBase + even40) - even20;
        float odd2 = (odd50 - odd70) - odd30;
        output[start + 2] = even2 + odd2;
        output[start + 6] = even2 - odd2;
        float even3 = (evenBase + even80) - even40;
        float odd3 = (odd10 - odd50) - odd30;
        output[start + 3] = even3 + odd3;
        output[start + 5] = even3 - odd3;
        output[start + 4] = (z0 - z6) - evenRest;
    }

    /**
     * Transforms a subband with three short blocks. Each of them has 12 samples and starts 6 samples after the one before, the first one at sample 6 of the granule.
     */
    private void transformShort(float @NotNull [] spectrum, int subband, float @NotNull [] samples) {
        float[] window = SHORT_WINDOWS[subband & 1];
        float[] blocks = this.shortSamples;
        Arrays.fill(blocks, 0.0F);
        int start = subband * SUBBAND_LINES;
        for (int block = 0; block < 3; block++) addShortBlock(spectrum, start + block, window, blocks, 6 + (6 * block));
        for (int i = 0; i < SUBBAND_LINES; i++) {
            samples[(i * SUBBANDS) + subband] = this.overlap[start + i] + blocks[i];
            this.overlap[start + i] = blocks[SUBBAND_LINES + i];
        }
    }

    /**
     * Does the same as {@link #transformLong} for 6 lines, which are 3 values away from each other.
     */
    private static void addShortBlock(float @NotNull [] spectrum, int x, float @NotNull [] window, float @NotNull [] output, int start) {
        float y1 = spectrum[x] + spectrum[x + 3];
        float y2 = spectrum[x + 3] + spectrum[x + 6];
        float y3 = spectrum[x + 6] + spectrum[x + 9];
        float y4 = spectrum[x + 9] + spectrum[x + 12];
        float y5 = spectrum[x + 12] + spectrum[x + 15];
        float evenBase = spectrum[x] + (0.5F * y4);
        float evenTurn = COS_30 * y2;
        float oddBase = y1 + (0.5F * (y3 + y5));
        float oddTurn = COS_30 * (y1 + y3);
        addShortSamples(evenBase + evenTurn, (oddBase + oddTurn) * SHORT_ODD_FACTORS[0], 0, window, output, start);
        addShortSamples(spectrum[x] - y4, (y1 - (y3 + y5)) * SHORT_ODD_FACTORS[1], 1, window, output, start);
        addShortSamples(evenBase - evenTurn, (oddBase - oddTurn) * SHORT_ODD_FACTORS[2], 2, window, output, start);
    }

    private static void addShortSamples(float even, float odd, int n, float @NotNull [] window, float @NotNull [] output, int start) {
        float difference = even - odd;
        float sum = even + odd;
        output[start + 2 - n] += difference * window[2 - n];
        output[start + 3 + n] += difference * window[3 + n];
        output[start + 8 - n] += sum * window[8 - n];
        output[start + 9 + n] += sum * window[9 + n];
    }

    /**
     * Writes the samples of the subbands without any lines, which only have the overlap of the last granule.
     */
    private void finishSilentSubbands(int used, float @NotNull [] samples) {
        for (int subband = used; subband < this.overlapSubbands; subband++) {
            int start = subband * SUBBAND_LINES;
            for (int i = 0; i < SUBBAND_LINES; i++) {
                samples[(i * SUBBANDS) + subband] = this.overlap[start + i];
                this.overlap[start + i] = 0.0F;
            }
        }
        int silent = Math.max(used, this.overlapSubbands);
        for (int row = 0; row < samples.length; row += SUBBANDS) Arrays.fill(samples, row + silent, row + SUBBANDS, 0.0F);
        this.overlapSubbands = used;
    }

}
