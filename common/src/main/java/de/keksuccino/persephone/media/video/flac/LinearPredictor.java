package de.keksuccino.persephone.media.video.flac;

import de.keksuccino.persephone.media.video.audio.PacketBitReader;
import org.jetbrains.annotations.NotNull;

/**
 * The predictor of a subframe that the encoder made to fit to the sound (section 9.2.6). It guesses a sample from the ones before it: every one of these gets multiplied with its own coefficient, and
 * the sum is shifted to the right. The subframe only stores how wrong these guesses are, so this adds the guesses again.<br><br>
 *
 * Every guess needs the finished sample before it, so the samples can only be calculated one after another. That makes this and {@link ResidualReader} the parts of the decoder that need the most time.
 * There are special loops for orders up to 12, because nearly all encoders stop there. They also work for lower orders, with 0 for the missing coefficients.
 */
final class LinearPredictor {

    static final int MAX_ORDER = 32;
    private static final int LONG_ORDER = 12;
    private static final int SHORT_ORDER = 8;
    private static final int INVALID_PRECISION = 16;
    /** The fixed predictors of all orders as linear ones, see {@link #setFixed(int)}. */
    private static final int[][] FIXED_COEFFICIENTS = { {}, { 1 }, { 2, -1 }, { 3, -3, 1 }, { 4, -6, 4, -1 } };

    /** How many samples before a sample the predictor needs. */
    private int order;
    /** The first one belongs to the sample directly before. The ones behind the order are 0 as far as the special loops use them. */
    private final int[] coefficients = new int[MAX_ORDER];
    private int shift;
    /** Every coefficient in the lower 32 bits, plus the next one in the upper 32 bits. Only for {@link #restorePairs(int[], int)}. */
    private final long[] pairs = new long[LONG_ORDER];

    /**
     * Reads the predictor from a subframe.
     *
     * @param order 1 to {@link #MAX_ORDER}.
     * @return False if it isn't valid.
     */
    boolean read(@NotNull PacketBitReader reader, int order) {
        this.order = order;
        int precision = reader.read(4) + 1;
        this.shift = reader.readSigned(5);
        if ((precision == INVALID_PRECISION) || (this.shift < 0)) return false;
        for (int i = 0; i < order; i++) this.coefficients[i] = reader.readSigned(precision);
        for (int i = order; i < LONG_ORDER; i++) this.coefficients[i] = 0;
        return true;
    }

    /**
     * Uses a fixed predictor (section 9.2.5). {@link FixedPredictor} is a lot faster, so this is only for {@link #restoreWide(int[], long[], int)}.
     *
     * @param order 0 to 4.
     */
    void setFixed(int order) {
        this.order = order;
        this.shift = 0;
        System.arraycopy(FIXED_COEFFICIENTS[order], 0, this.coefficients, 0, order);
    }

    /**
     * Calculates the samples of a subframe.
     *
     * @param samples The first samples, as many as the order, are finished already. Behind them is the residual, which gets replaced with the samples.
     * @param bits The size of the samples, 1 to 32.
     */
    void restore(int @NotNull [] samples, int blockSize, int bits) {
        if (this.order > LONG_ORDER) {
            this.restoreSlowly(samples, blockSize);
            return;
        }
        long largestSum = 0L;
        for (int i = 0; i < this.order; i++) largestSum += (long) Math.abs(this.coefficients[i]) << (bits - 1);
        if (largestSum <= Integer.MAX_VALUE) {
            this.restorePairs(samples, blockSize);
        } else if (this.order <= SHORT_ORDER) {
            this.restore8(samples, blockSize);
        } else {
            this.restore12(samples, blockSize);
        }
    }

    /**
     * Works for everything, but it's slow.
     *
     * @param end Index behind the last sample that gets calculated.
     */
    private void restoreSlowly(int @NotNull [] samples, int end) {
        int[] coefficients = this.coefficients;
        int order = this.order;
        int shift = this.shift;
        for (int i = order; i < end; i++) {
            long sum = 0L;
            for (int j = 0; j < order; j++) sum += (long) coefficients[j] * samples[i - 1 - j];
            samples[i] += (int) (sum >> shift);
        }
    }

    /**
     * For sums that fit into an int, which is the case for nearly all sound with 16 bits. It only needs half of the multiplications: a long has two of the sums, for two neighboring samples, and one
     * multiplication with two coefficients changes both of them.<br><br>
     *
     * For that, it works the other way round. Instead of collecting the samples before the current one, every finished sample gets added to the sums of the next 12 samples. The lower sum can be negative
     * and then takes 1 away from the upper one, which gets corrected when both are split. The sums can also be too large as long as they aren't finished, because that has no influence on the result.
     */
    private void restorePairs(int @NotNull [] samples, int blockSize) {
        long[] pairs = this.pairs;
        for (int i = 0; i < (LONG_ORDER - 1); i++) pairs[i] = this.coefficients[i] + ((long) this.coefficients[i + 1] << 32);
        pairs[LONG_ORDER - 1] = this.coefficients[LONG_ORDER - 1];
        int shift = this.shift;
        int first = this.coefficients[0];
        long sums0 = this.getStartSums(samples, 0);
        long sums2 = this.getStartSums(samples, 2);
        long sums4 = this.getStartSums(samples, 4);
        long sums6 = this.getStartSums(samples, 6);
        long sums8 = this.getStartSums(samples, 8);
        long sums10 = this.getStartSums(samples, 10);
        long pair0 = pairs[0];
        long pair1 = pairs[1];
        long pair2 = pairs[2];
        long pair3 = pairs[3];
        long pair4 = pairs[4];
        long pair5 = pairs[5];
        long pair6 = pairs[6];
        long pair7 = pairs[7];
        long pair8 = pairs[8];
        long pair9 = pairs[9];
        long pair10 = pairs[10];
        long pair11 = pairs[11];
        int i = this.order;
        for (; i < (blockSize - 1); i += 2) {
            int sum0 = (int) sums0;
            int sample0 = samples[i] + (sum0 >> shift);
            // The upper sum misses the sample directly before it, because that was only finished right now
            int sum1 = (int) ((sums0 - sum0) >> 32) + (first * sample0);
            int sample1 = samples[i + 1] + (sum1 >> shift);
            samples[i] = sample0;
            samples[i + 1] = sample1;
            // Now the next two samples are the current ones
            sums0 = sums2 + (sample0 * pair1) + (sample1 * pair0);
            sums2 = sums4 + (sample0 * pair3) + (sample1 * pair2);
            sums4 = sums6 + (sample0 * pair5) + (sample1 * pair4);
            sums6 = sums8 + (sample0 * pair7) + (sample1 * pair6);
            sums8 = sums10 + (sample0 * pair9) + (sample1 * pair8);
            sums10 = (sample0 * pair11) + (sample1 * pair10);
        }
        if (i < blockSize) samples[i] += (int) sums0 >> shift;
    }

    /**
     * Returns the sums of two samples behind the ones that are finished at the start, as far as these are a part of them.
     *
     * @param distance Number of samples between the finished ones and the first one of both.
     */
    private long getStartSums(int @NotNull [] samples, int distance) {
        long sums = 0L;
        for (int i = distance; i < this.order; i++) sums += this.pairs[i] * samples[((this.order + distance) - 1) - i];
        return sums;
    }

    private void restore8(int @NotNull [] samples, int blockSize) {
        this.restoreSlowly(samples, Math.min(SHORT_ORDER, blockSize));
        if (blockSize <= SHORT_ORDER) return;
        int shift = this.shift;
        long coefficient1 = this.coefficients[0];
        long coefficient2 = this.coefficients[1];
        long coefficient3 = this.coefficients[2];
        long coefficient4 = this.coefficients[3];
        long coefficient5 = this.coefficients[4];
        long coefficient6 = this.coefficients[5];
        long coefficient7 = this.coefficients[6];
        long coefficient8 = this.coefficients[7];
        // Everything waits for this one, so it doesn't take the way through the array
        int previous = samples[SHORT_ORDER - 1];
        for (int i = SHORT_ORDER; i < blockSize; i++) {
            long sum = (samples[i - 8] * coefficient8) + (samples[i - 7] * coefficient7) + (samples[i - 6] * coefficient6) + (samples[i - 5] * coefficient5);
            sum += (samples[i - 4] * coefficient4) + (samples[i - 3] * coefficient3) + (samples[i - 2] * coefficient2) + (previous * coefficient1);
            previous = samples[i] + (int) (sum >> shift);
            samples[i] = previous;
        }
    }

    private void restore12(int @NotNull [] samples, int blockSize) {
        this.restoreSlowly(samples, Math.min(LONG_ORDER, blockSize));
        if (blockSize <= LONG_ORDER) return;
        int shift = this.shift;
        long coefficient1 = this.coefficients[0];
        long coefficient2 = this.coefficients[1];
        long coefficient3 = this.coefficients[2];
        long coefficient4 = this.coefficients[3];
        long coefficient5 = this.coefficients[4];
        long coefficient6 = this.coefficients[5];
        long coefficient7 = this.coefficients[6];
        long coefficient8 = this.coefficients[7];
        long coefficient9 = this.coefficients[8];
        long coefficient10 = this.coefficients[9];
        long coefficient11 = this.coefficients[10];
        long coefficient12 = this.coefficients[11];
        int previous = samples[LONG_ORDER - 1];
        for (int i = LONG_ORDER; i < blockSize; i++) {
            long sum = (samples[i - 12] * coefficient12) + (samples[i - 11] * coefficient11) + (samples[i - 10] * coefficient10) + (samples[i - 9] * coefficient9);
            sum += (samples[i - 8] * coefficient8) + (samples[i - 7] * coefficient7) + (samples[i - 6] * coefficient6) + (samples[i - 5] * coefficient5);
            sum += (samples[i - 4] * coefficient4) + (samples[i - 3] * coefficient3) + (samples[i - 2] * coefficient2) + (previous * coefficient1);
            previous = samples[i] + (int) (sum >> shift);
            samples[i] = previous;
        }
    }

    /**
     * The same as {@link #restore(int[], int, int)} for samples with 33 bits. That's rare, so there is only a slow way.
     *
     * @param residual The residual of all samples, starting with the first one behind the order.
     * @param samples The first samples, as many as the order, are finished already. Gets the others.
     */
    void restoreWide(int @NotNull [] residual, long @NotNull [] samples, int blockSize) {
        for (int i = this.order; i < blockSize; i++) {
            long sum = 0L;
            for (int j = 0; j < this.order; j++) sum += this.coefficients[j] * samples[i - 1 - j];
            samples[i] = (sum >> this.shift) + residual[i];
        }
    }

}
