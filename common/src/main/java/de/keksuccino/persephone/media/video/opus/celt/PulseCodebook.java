package de.keksuccino.persephone.media.video.opus.celt;

import de.keksuccino.persephone.media.video.opus.RangeDecoder;
import org.jetbrains.annotations.NotNull;
import java.util.Arrays;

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
    private static final int MAX_PULSES = 128;
    /** Sizes of codebooks get stored with 32 bits. */
    private static final long MAX_CODEBOOK = (1L << 32) - 1L;
    /** Bands choose between this many different numbers of pulses at most. */
    private static final int MAX_CHOICES = 40;
    /** Zeros before every row, so that the search doesn't have to look for the start of it. */
    private static final int PADDING = 3;
    /** U(N, K), with a row for every N. The rows end before the first value that doesn't fit into 32 bits, because no codebook needs it. The last values of a row can be unsigned. */
    private static final int[] COUNTS;
    /** Where the row for every N starts. There is one more behind the last one, to know where that one ends. */
    private static final int[] ROWS = new int[MAX_LENGTH + 2];
    /** For every length of a vector that exists, the bits (in eighths) that every choice for the number of pulses needs. The first one is always 0. */
    private static final short[][] COSTS = new short[MAX_LENGTH + 1][];
    /** For every length of a vector that exists, the choice for every number of available bits. */
    private static final byte[][] CHOICES = new byte[MAX_LENGTH + 1][];

    static {
        COUNTS = createCounts();
        // Bands can get split into two halves, so the shortest vectors have half the size of a band in the shortest frames
        for (int band = 0; band < Bands.COUNT; band++) {
            for (int shift = 0; shift <= (Bands.MAX_SIZE_SHIFT + 1); shift++) {
                int length = ((Bands.EDGES[band + 1] - Bands.EDGES[band]) << shift) >> 1;
                if ((length > 0) && (COSTS[length] == null)) createCosts(length);
            }
        }
    }

    /** The positions and values of all numbers that aren't 0. */
    private final short[] positions = new short[MAX_LENGTH];
    private final short[] values = new short[MAX_LENGTH];
    private int count;
    /** The sum of the squares of all numbers. */
    private int energy;

    /**
     * Also fills {@link #ROWS}.
     */
    private static int @NotNull [] createCounts() {
        int[][] rows = new int[MAX_LENGTH + 1][];
        long[] row = new long[MAX_PULSES + 2];
        int rowLength = row.length;
        row[0] = 1L;
        ROWS[0] = PADDING;
        for (int n = 0; n <= MAX_LENGTH; n++) {
            if (n > 0) rowLength = calculateNextRow(row, rowLength);
            rows[n] = new int[rowLength];
            for (int k = 0; k < rowLength; k++) rows[n][k] = (int) row[k];
            ROWS[n + 1] = ROWS[n] + rowLength + PADDING;
        }
        int[] counts = new int[ROWS[MAX_LENGTH + 1]];
        for (int n = 0; n <= MAX_LENGTH; n++) System.arraycopy(rows[n], 0, counts, ROWS[n], rows[n].length);
        return counts;
    }

    /**
     * Replaces the row for N - 1 with the one for N: {@code U(N, K) = U(N - 1, K) + U(N, K - 1) + U(N - 1, K - 1)}.
     *
     * @return The new length of the row. It never gets longer, because the values only get larger.
     */
    private static int calculateNextRow(long @NotNull [] row, int length) {
        long diagonal = row[0];
        row[0] = 0L;
        for (int k = 1; k < length; k++) {
            long above = row[k];
            long value = above + row[k - 1] + diagonal;
            if (value > MAX_CODEBOOK) return k;
            row[k] = value;
            diagonal = above;
        }
        return length;
    }

    private static void createCosts(int length) {
        short[] costs = new short[MAX_CHOICES + 1];
        int choices = 1;
        for (; choices <= MAX_CHOICES; choices++) {
            long size = getSize(length, getPulses(choices));
            if (size > MAX_CODEBOOK) break;
            costs[choices] = (short) Bands.logarithm(size);
        }
        COSTS[length] = Arrays.copyOf(costs, choices);
        // One more entry for everything above the largest codebook. That makes a difference if the last two choices need the same bits.
        byte[] nearest = new byte[costs[choices - 1] + 2];
        int choice = 0;
        for (int bits = 0; bits < nearest.length; bits++) {
            while (((choice + 1) < choices) && ((bits - costs[choice]) > (costs[choice + 1] - bits))) choice++;
            nearest[bits] = (byte) choice;
        }
        CHOICES[length] = nearest;
    }

    /**
     * V(N, K).
     *
     * @return More than {@link #MAX_CODEBOOK} if the codebook is too large.
     */
    private static long getSize(int length, int pulses) {
        int position = ROWS[length] + pulses;
        if ((position + 1) >= (ROWS[length + 1] - PADDING)) return Long.MAX_VALUE;
        return Integer.toUnsignedLong(COUNTS[position]) + Integer.toUnsignedLong(COUNTS[position + 1]);
    }

    /**
     * Converts a choice, which is how bands store their number of pulses, to this number (section 4.3.4.1). Up to 16, both are the same. After that, the choices skip some numbers: only every second
     * one is possible up to 32, every fourth one up to 64, and every eighth one up to 128.
     */
    static int getPulses(int choice) {
        return (choice < 8) ? choice : ((8 + (choice & 7)) << ((choice >> 3) - 1));
    }

    /**
     * The choice for the number of pulses (see {@link #getPulses(int)}) that comes closest to the available bits.
     *
     * @param length Length of the vector. Only half of the size of a band, and that multiplied with 2, 4, 8 or 16 is possible.
     * @param bits In eighths. Can be negative in broken frames.
     */
    static int getChoice(int length, int bits) {
        byte[] choices = CHOICES[length];
        return choices[Math.max(Math.min(bits, choices.length - 1), 0)];
    }

    /**
     * How many bits (in eighths) a choice needs, see {@link #getPulses(int)}.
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
     * Reads the last two numbers of a vector. With U(2, K) = 2 K - 1, no search is necessary for them.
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
