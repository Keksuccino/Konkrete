package de.keksuccino.persephone.media.video.decoder.grain;

import de.keksuccino.persephone.media.video.decoder.frame.PixelFormat;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Arrays;

import static de.keksuccino.persephone.media.util.ByteAccess.SHORTS;

/**
 * A small area of film grain. {@link NoiseRows} cuts blocks out of it at random places, until there is enough noise for a whole plane. The specification calls it LumaGrain, CbGrain or CrGrain
 * (section 7.18.3.3).
 */
final class GrainTemplate {

    /** The size for the luma plane and for all chroma planes that are as wide or as high. */
    private static final int WIDTH = 82;
    private static final int HEIGHT = 73;
    /** The size for chroma planes that only have half the width or height. */
    private static final int HALF_WIDTH = 44;
    private static final int HALF_HEIGHT = 38;

    /** Rows above and columns on the left and right side that don't get filtered, because the filter reads that far. */
    private static final int BORDER = 3;
    /**
     * The filter adds up two neighboring samples at once, in the two halves of a long. A sum is always closer to 0 than 25 * 128 * 2048 = 6553600, so with this bias it's never negative, and the halves
     * never disturb each other. The bias is a multiple of every divisor of the filter (up to 512).
     */
    private static final int SUM_BIAS = 1 << 23;
    /** The white noise gets written in groups of 4 samples. */
    private static final int SLACK = 4;

    /**
     * The samples, row after row without gaps. They have as many bits as the pixels, but with a sign: from -128 to 127 with 8 bits, and from -2048 to 2047 with 12. Like pixels, they need one byte
     * with 8 bits, and two with more.
     */
    final byte[] samples;
    /** Number of samples in a row. */
    final int width;
    private final int height;
    /** 1 if the plane has half the width (X) or height (Y) of the luma plane, otherwise 0. */
    private final int shiftX;
    private final int shiftY;
    private final int bitDepth;
    private final int pixelShift;
    private final int[] noise;
    /** The 3 rows above the current one. The entry of a column has the sample of the column in its lower half, and the one after it in the upper half. */
    private final long[] pairs;
    /** The sums of the filter for two neighboring samples per entry, without the samples of the current row. */
    private final long[] sums;

    GrainTemplate(@NotNull PixelFormat format, int plane) {
        this.shiftX = format.shiftX(plane);
        this.shiftY = format.shiftY(plane);
        this.bitDepth = format.bitDepth();
        this.pixelShift = format.pixelShift();
        this.width = (this.shiftX == 0) ? WIDTH : HALF_WIDTH;
        this.height = (this.shiftY == 0) ? HEIGHT : HALF_HEIGHT;
        this.samples = new byte[(this.width * this.height) << this.pixelShift];
        this.noise = new int[(this.width * this.height) + SLACK];
        this.pairs = new long[BORDER * this.width];
        this.sums = new long[(this.width / 2) - BORDER];
    }

    /**
     * Generates random noise and runs the auto-regressive filter over it. That filter adds a part of the samples above it and on its left to every sample. This gives the noise its structure, so it looks
     * like the grain of a film and not like single random pixels. The result only depends on the parameters.
     *
     * @param seed Start value of the random numbers.
     * @param coefficients How much of its neighbors every sample gets: first the rows above the sample from top to bottom, then the samples on the left side of it, then the average of the luma grain. That's
     *                     {@code 2 * lag * (lag + 1)} values with the lag of the parameters, and one more for the luma grain.
     * @param luma The luma grain if the chroma grain depends on it, otherwise NULL.
     */
    void generate(@NotNull FilmGrainParams params, int seed, int @NotNull [] coefficients, @Nullable GrainTemplate luma) {
        int lag = params.arCoeffLag;
        int shift = params.arCoeffShift;
        this.fillWithNoise(seed, 12 - this.bitDepth + params.grainScaleShift);
        for (int y = 0; y < BORDER; y++) this.pairSamples(y);
        int left = (2 * lag * lag) + lag;
        int c3 = (lag > 2) ? coefficients[left + lag - 3] : 0;
        int c2 = (lag > 1) ? coefficients[left + lag - 2] : 0;
        int c1 = (lag > 0) ? coefficients[left + lag - 1] : 0;
        for (int y = BORDER; y < this.height; y++) {
            this.sumRowsAbove(y, coefficients, lag, shift);
            if (luma != null) this.addLuma(luma, y, coefficients[left + lag]);
            this.filterRow(y, c3, c2, c1, shift);
            this.pairSamples(y);
        }
        this.storeSamples();
    }

    /**
     * Fills the samples with values of the Gaussian sequence. The random number process (section 7.18.3.2) shifts one new bit into the top of a 16-bit register for every number. The new bit depends on the
     * bits 0, 1, 3 and 12, so four new bits can get calculated at once before a new bit would depend on another new one.
     *
     * @param shift How many bits the values of the sequence, which have 12, have to lose. Can be 0.
     */
    private void fillWithNoise(int seed, int shift) {
        short[] gaussian = GaussianSequence.VALUES;
        int[] noise = this.noise;
        int rounding = (1 << shift) >> 1;
        int register = seed;
        for (int i = 0; i < noise.length - SLACK; i += 4) {
            register |= ((register ^ (register >> 1) ^ (register >> 3) ^ (register >> 12)) & 15) << 16;
            noise[i] = (gaussian[(register >> 6) & 2047] + rounding) >> shift;
            noise[i + 1] = (gaussian[(register >> 7) & 2047] + rounding) >> shift;
            noise[i + 2] = (gaussian[(register >> 8) & 2047] + rounding) >> shift;
            noise[i + 3] = (gaussian[(register >> 9) & 2047] + rounding) >> shift;
            register >>= 4;
        }
    }

    /**
     * Saves a finished row for the filter of the rows below. Negative samples borrow from the upper half, which is fine, because the math is linear and only the sums get split again.
     */
    private void pairSamples(int y) {
        int[] noise = this.noise;
        long[] pairs = this.pairs;
        int to = (y % BORDER) * this.width;
        int from = y * this.width;
        for (int x = 0; x < this.width - 1; x++) pairs[to + x] = noise[from + x] + ((long) noise[from + x + 1] << 32);
    }

    private void sumRowsAbove(int y, int[] coefficients, int lag, int shift) {
        long start = SUM_BIAS + (1 << (shift - 1));
        Arrays.fill(this.sums, start | (start << 32));
        for (int row = 0; row < lag; row++) {
            int pairs = ((y - lag + row) % BORDER) * this.width;
            int c = (row * ((2 * lag) + 1)) + lag;
            int c0 = (lag > 2) ? coefficients[c - 3] : 0;
            int c1 = (lag > 1) ? coefficients[c - 2] : 0;
            int c5 = (lag > 1) ? coefficients[c + 2] : 0;
            int c6 = (lag > 2) ? coefficients[c + 3] : 0;
            sumRow(this.sums, this.pairs, pairs, c0, c1, coefficients[c - 1], coefficients[c], coefficients[c + 1], c5, c6);
        }
    }

    private static void sumRow(long[] sums, long[] pairs, int position, long c0, long c1, long c2, long c3, long c4, long c5, long c6) {
        for (int i = 0; i < sums.length; i++) {
            int p = position + (2 * i);
            sums[i] += (pairs[p] * c0) + (pairs[p + 1] * c1) + (pairs[p + 2] * c2) + (pairs[p + 3] * c3) + (pairs[p + 4] * c4) + (pairs[p + 5] * c5) + (pairs[p + 6] * c6);
        }
    }

    /**
     * Adds the average of the luma samples at the position of every chroma sample, which are 1, 2 or 4.
     */
    private void addLuma(GrainTemplate template, int y, long coefficient) {
        int[] luma = template.noise;
        int top = ((((y - BORDER) << this.shiftY) + BORDER) * WIDTH) + BORDER;
        // With fewer than 4 luma samples, all of them count several times, which gives the same average
        int bottom = top + (this.shiftY * WIDTH);
        int shiftX = this.shiftX;
        for (int x = 0; x < 2 * this.sums.length; x++) {
            int left = x << shiftX;
            int right = left + shiftX;
            int sum = luma[top + left] + luma[top + right] + luma[bottom + left] + luma[bottom + right];
            this.sums[x >> 1] += (((sum + 2) >> 2) * coefficient) << ((x & 1) << 5);
        }
    }

    /**
     * Adds the samples on the left side and finishes the row. Every sample has to wait for the one before it, so the latest sample gets added as late as possible.
     */
    private void filterRow(int y, int c3, int c2, int c1, int shift) {
        int[] noise = this.noise;
        long[] sums = this.sums;
        int bias = SUM_BIAS >> shift;
        int max = (1 << (this.bitDepth - 1)) - 1;
        int min = -max - 1;
        int position = (y * this.width) + BORDER;
        int third = noise[position - 3];
        int second = noise[position - 2];
        int first = noise[position - 1];
        for (int x = 0; x < 2 * sums.length; x++) {
            int sum = (int) (sums[x >> 1] >>> ((x & 1) << 5));
            int sample = (noise[position + x] - bias) + (((sum + (third * c3) + (second * c2)) + (first * c1)) >> shift);
            sample = Math.max(min, Math.min(max, sample));
            noise[position + x] = sample;
            third = second;
            second = first;
            first = sample;
        }
    }

    private void storeSamples() {
        int count = this.width * this.height;
        if (this.pixelShift == 0) {
            for (int i = 0; i < count; i++) this.samples[i] = (byte) this.noise[i];
        } else {
            for (int i = 0; i < count; i++) SHORTS.set(this.samples, 2 * i, (short) this.noise[i]);
        }
    }

}
