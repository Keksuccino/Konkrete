package de.keksuccino.persephone.media.video.opus.celt;

import de.keksuccino.persephone.media.video.opus.RangeDecoder;
import org.jetbrains.annotations.NotNull;

/**
 * The codebooks for the shape of a band (RFC 6716, section 4.3.4.2). A codebook has all vectors of N numbers whose absolute values have the sum K, which are called pulses. Instances hold one of
 * these vectors as a list of the numbers that aren't 0.<br><br>
 *
 * V(N, K) is the size of a codebook. Its vectors are sorted by their first number: K down to 1, then 0, and then -K up to -1. U(N, K) of them start with a positive number, and just as many start with a
 * negative one. V(N - 1, K) of them start with a 0. That leads to {@code V(N, K) = U(N, K) + U(N, K + 1)}. The order of the vectors with a positive first number only depends on the pulses behind it: the
 * ones with k pulses behind it start at the index U(N, k).<br><br>
 *
 * The vectors that start with a 0 are exactly in the middle of the codebook. So relative to the middle, the index of a vector stays the same when a 0 at its start gets removed. That makes it
 * possible to find the next number that isn't 0 with a single comparison for every 0 before it, although the specification describes it with several steps for each of them.
 */
final class PulseCodebook {

    static final int MAX_LENGTH = 176;
    static final int MAX_PULSES = 128;
    /** Sizes of codebooks get stored with 32 bits. */
    private static final long MAX_CODEBOOK = (1L << 32) - 1L;
    /** Bands choose between this many different numbers of pulses at most. */
    private static final int MAX_CHOICES = 40;
    /** Zeros before every row, so that the search doesn't have to look for the start of it. */
    private static final int PADDING = 3;
    /** U(N, K), with a row for every N. It only has the values that the existing codebooks need. The last ones of a row can be unsigned. */
    private static final int[] COUNTS;
    /** Where the row for every N starts. */
    private static final int[] ROWS = new int[MAX_LENGTH + 1];
    /** For every length of a vector that exists, the bits (in eighths) that every choice for the number of pulses needs. The first one is always 0. */
    private static final short[][] COSTS = new short[MAX_LENGTH + 1][];
    /** For every length of a vector that exists, the choice for every number of available bits. */
    private static final byte[][] CHOICES = new byte[MAX_LENGTH + 1][];

    static {
        double[][] counts = new double[MAX_LENGTH + 1][MAX_PULSES + 2];
        counts[0][0] = 1.0D;
        for (int n = 1; n <= MAX_LENGTH; n++) {
            for (int k = 1; k <= (MAX_PULSES + 1); k++) counts[n][k] = counts[n - 1][k] + counts[n][k - 1] + counts[n - 1][k - 1];
        }
        // Bands can get split into two halves, so the shortest vectors have half the size of a band in the shortest frames
        int[] pulses = new int[MAX_LENGTH + 1];
        for (int band = 0; band < Bands.COUNT; band++) {
            for (int shift = 0; shift <= (Bands.MAX_SIZE_SHIFT + 1); shift++) {
                int length = ((Bands.EDGES[band + 1] - Bands.EDGES[band]) << shift) >> 1;
                if ((length == 0) || (COSTS[length] != null)) continue;
                createCosts(length, counts[length]);
                pulses[length] = getPulses(COSTS[length].length - 1);
            }
        }
        int size = 0;
        int[] rowLengths = new int[MAX_LENGTH + 1];
        for (int n = MAX_LENGTH; n >= 0; n--) {
            if (n < MAX_LENGTH) pulses[n] = Math.max(pulses[n], pulses[n + 1]);
            rowLengths[n] = PADDING + pulses[n] + 2;
            size += rowLengths[n];
        }
        COUNTS = new int[size];
        int position = 0;
        for (int n = 0; n <= MAX_LENGTH; n++) {
            ROWS[n] = position + PADDING;
            for (int k = 0; k < (rowLengths[n] - PADDING); k++) COUNTS[ROWS[n] + k] = (int) (long) counts[n][k];
            position += rowLengths[n];
        }
    }

    /** The positions and values of all numbers that aren't 0. */
    private final short[] positions = new short[MAX_LENGTH];
    private final short[] values = new short[MAX_LENGTH];
    private int count;
    /** The sum of the squares of all numbers. */
    private int energy;

    private static void createCosts(int length, double @NotNull [] counts) {
        int choices = 1;
        while ((choices <= MAX_CHOICES) && (getSize(counts, getPulses(choices)) <= MAX_CODEBOOK)) choices++;
        short[] costs = new short[choices];
        for (int i = 1; i < choices; i++) costs[i] = (short) Bands.logarithm((long) getSize(counts, getPulses(i)));
        COSTS[length] = costs;
        // One more entry for everything above the largest codebook. That makes a difference if the last two choices need the same bits.
        byte[] nearest = new byte[costs[choices - 1] + 2];
        int choice = 0;
        for (int bits = 0; bits < nearest.length; bits++) {
            while (((choice + 1) < choices) && ((bits - costs[choice]) > (costs[choice + 1] - bits))) choice++;
            nearest[bits] = (byte) choice;
        }
        CHOICES[length] = nearest;
    }

    private static double getSize(double @NotNull [] counts, int pulses) {
        return counts[pulses] + counts[pulses + 1];
    }

    /**
     * Section 4.3.4.1: bands with more pulses can't choose every number of them.
     */
    static int getPulses(int choice) {
        return (choice < 8) ? choice : ((8 + (choice & 7)) << ((choice >> 3) - 1));
    }

    /**
     * The choice for the number of pulses that comes closest to the available bits.
     *
     * @param length Length of the vector. Only half of the size of a band, and that multiplied with 2, 4, 8 or 16 is possible.
     * @param bits In eighths. Can be negative in broken frames.
     */
    static int getChoice(int length, int bits) {
        byte[] choices = CHOICES[length];
        return choices[Math.max(Math.min(bits, choices.length - 1), 0)];
    }

    /**
     * How many bits (in eighths) a choice needs.
     */
    static int getCost(int length, int choice) {
        return COSTS[length][choice];
    }

    /**
     * The bits (in eighths) of the largest codebook.
     */
    static int getMaxCost(int length) {
        return CHOICES[length].length - 2;
    }

    /**
     * Reads the vector.
     *
     * @param length At least 2.
     * @param pulses At least 1.
     */
    void read(@NotNull RangeDecoder range, int length, int pulses) {
        int[] counts = COUNTS;
        int[] rows = ROWS;
        this.count = 0;
        this.energy = 0;
        int row = rows[length];
        int size = counts[row + pulses] + counts[row + pulses + 1];
        // Relative to the middle of all vectors with the numbers that are left. -1 and 0 are the two vectors next to it.
        int index = range.readUniform(size) - (size >>> 1);
        int left = length;
        while (left > 2) {
            int nextRow = rows[left - 1];
            // Half of the vectors that start with a 0
            int zeros = (counts[nextRow + pulses] + counts[nextRow + pulses + 1]) >>> 1;
            int sign = index >> 31;
            if ((index ^ sign) >= zeros) {
                // Relative to the first vector with the same sign
                index += (sign & (counts[row + pulses] + (2 * zeros))) - zeros;
                int behind = pulses - 1;
                int skipped;
                do {
                    // The number of steps is unpredictable, so comparisons without a branch for each of them are faster
                    int last = row + behind;
                    skipped = ((index - counts[last]) >>> 31) + ((index - counts[last - 1]) >>> 31) + ((index - counts[last - 2]) >>> 31) + ((index - counts[last - 3]) >>> 31);
                    behind -= skipped;
                } while (skipped == 4);
                this.add(length - left, pulses - behind, sign);
                if (behind == 0) return;
                pulses = behind;
                index -= counts[row + behind] + ((counts[nextRow + behind] + counts[nextRow + behind + 1]) >>> 1);
            }
            row = nextRow;
            left--;
        }
        this.readPair(length, index, pulses);
    }

    /**
     * The same for the last two numbers. With U(2, K) = 2 K - 1, no search is necessary.
     */
    private void readPair(int length, int index, int pulses) {
        int sign = index >> 31;
        if ((index ^ sign) >= 1) {
            index += (sign & ((2 * pulses) + 1)) - 1;
            int behind = (index + 1) >> 1;
            this.add(length - 2, pulses - behind, sign);
            if (behind == 0) return;
            index -= 2 * behind;
            pulses = behind;
            sign = index >> 31;
        }
        this.add(length - 1, pulses, sign);
    }

    /**
     * @param sign -1 for positive numbers, because they come first, and 0 for negative ones.
     */
    private void add(int position, int value, int sign) {
        int count = this.count;
        this.positions[count] = (short) position;
        this.values[count] = (short) ((value ^ ~sign) - ~sign);
        this.count = count + 1;
        this.energy += value * value;
    }

    /**
     * Writes the vector to an array that is full of zeros there.
     *
     * @param gain The length of the vector gets scaled to this.
     * @param blocks The vector consists of this many blocks behind each other.
     * @return The blocks that aren't completely 0, as a bit mask.
     */
    int write(float @NotNull [] output, int start, int size, float gain, int blocks) {
        float scale = gain / (float) Math.sqrt(this.energy);
        int count = this.count;
        for (int i = 0; i < count; i++) output[start + this.positions[i]] = this.values[i] * scale;
        if (blocks == 1) return 1;
        int blockSize = size / blocks;
        int mask = 0;
        for (int i = 0; i < count; i++) mask |= 1 << (this.positions[i] / blockSize);
        return mask;
    }

}
