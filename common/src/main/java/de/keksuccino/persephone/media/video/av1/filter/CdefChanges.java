package de.keksuccino.persephone.media.video.av1.filter;

import org.jetbrains.annotations.NotNull;

import static de.keksuccino.persephone.media.video.av1.filter.CdefLanes.*;

/**
 * Calculates how much the pixels of a {@link CdefBatch} change, if it knows the differences to their neighbors. That's the same for all bit depths, because the differences always have 8 bits
 * ({@link CdefTaps} explains why that's enough). Only the sums need more room with more than 8 bits per pixel.<br><br>
 *
 * Every row of a block is one long. The batch decides which lane belongs to which pixel, as long as it's the same for all arrays, and {@link CdefSource#findOutside(int, int)} has to know it too.
 */
final class CdefChanges {

    private static final int PRIMARY_TAPS = 4;
    /** The taps that get checked first if a pixel changed too much: the far pixels of the primary direction and of one secondary direction. */
    private static final int[] LIMIT_TAPS = {2, 3, 8, 9};
    /** What all lanes of {@link #changes} have on top. */
    static final long BIAS = HIGH;
    /** A 1 in every 16-bit lane. */
    private static final long WIDE_ONES = 0x0001000100010001L;

    private final int strengthShift;
    /** Neighbor pixel - pixel + 127, limited to 8 bits, one array per tap, in the order of {@link CdefSource#tapOffsets}. The batch has to fill the ones from {@link #firstTap} to {@link #endTap}. */
    final long[][] differences = new long[CdefSource.TAPS][CdefBatch.MAX_ROWS];
    /** The results: how much every pixel changes, plus 128. */
    final long[] changes = new long[CdefBatch.MAX_ROWS];

    // Sums of constrained differences of taps with the same weight. The ones for more than 8 bits have a bias of 128
    private final long[] primaryNear = new long[CdefBatch.MAX_ROWS];
    private final long[] primaryFar = new long[CdefBatch.MAX_ROWS];
    private final long[] secondaryNear = new long[CdefBatch.MAX_ROWS];
    private final long[] secondaryFar = new long[CdefBatch.MAX_ROWS];
    // Sums of the primary taps with their weights, in two parts. With 8 bits, the whole sum is 2 * first + second. With more bits, the first array has the even lanes as 16-bit lanes, and the second one the odd lanes
    private final long[] firstSums = new long[CdefBatch.MAX_ROWS];
    private final long[] secondSums = new long[CdefBatch.MAX_ROWS];
    /** The highest bit of a lane is set if the changed pixel is for sure between the lowest and the highest neighbor. */
    private final long[] insideLimits = new long[CdefBatch.MAX_ROWS];

    /**
     * @param bitDepth 8 or 10. With 12 bits, too many differences don't fit into 8 bits.
     */
    CdefChanges(int bitDepth) {
        this.strengthShift = bitDepth - 8;
    }

    /** The first tap that blocks with these strengths need. */
    static int firstTap(int primaryStrength) {
        return (primaryStrength != 0) ? 0 : PRIMARY_TAPS;
    }

    /** The end of the taps that blocks with these strengths need, exclusive. */
    static int endTap(int secondaryStrength) {
        return (secondaryStrength != 0) ? CdefSource.TAPS : PRIMARY_TAPS;
    }

    /**
     * Sets the differences to all neighbors outside of the picture to 0, so they change neither the sums nor the limits.
     *
     * @param firstRow The row of the arrays that the block starts at.
     * @param edges At which edges of the picture the block is.
     */
    void removeOutside(@NotNull CdefSource source, int firstRow, int direction, int edges, int firstTap, int endTap) {
        for (int tap = firstTap; tap < endTap; tap++) {
            long[] target = this.differences[tap];
            int rowOffset = CdefSource.tapRow(direction, tap);
            long outside = source.findOutside(CdefSource.tapColumn(direction, tap), edges);
            for (int row = 0; row < source.blockRows; row++) {
                long mask = source.isRowOutside(row + rowOffset, edges) ? -1L : outside;
                target[firstRow + row] ^= (target[firstRow + row] ^ LOW) & mask;
            }
        }
    }

    /**
     * Calculates {@link #changes} out of {@link #differences}.
     *
     * @param count Number of rows.
     * @param damping At most {@link CdefTaps#MAX_DAMPING}, except if all differences fit into 8 bits.
     */
    void calculate(int count, int primaryStrength, int secondaryStrength, int damping) {
        long offset = (this.strengthShift == 0) ? 0L : HIGH;
        if (primaryStrength != 0) {
            this.addTaps(0, 2, this.primaryNear, primaryStrength, damping, offset, count);
            this.addTaps(2, 2, this.primaryFar, primaryStrength, damping, offset, count);
        }
        if (secondaryStrength != 0) {
            this.addTaps(4, 4, this.secondaryNear, secondaryStrength, damping, offset, count);
            this.addTaps(8, 4, this.secondaryFar, secondaryStrength, damping, offset, count);
        }
        // Cdef_Pri_Taps are 4 and 2 for even strengths and 3 and 3 for odd ones. That's the strength in the frame header, so without the additional bits
        long even = ((primaryStrength >> this.strengthShift) & 1) - 1L;
        if (this.strengthShift == 0) {
            this.addSums(count, primaryStrength != 0, secondaryStrength != 0, even);
        } else {
            this.addWideSums(count, primaryStrength != 0, secondaryStrength != 0, even);
        }
        // The weights of the primary taps have a sum of 12 / 16, and so do the secondary taps. So with only one of them, a pixel never moves further than its neighbors
        if ((primaryStrength != 0) && (secondaryStrength != 0)) this.limitChanges(count);
    }

    /** Adds up some taps with the same weight. */
    private void addTaps(int first, int taps, long[] sums, int strength, int damping, long offset, int count) {
        int shift = CdefTaps.shift(strength, damping);
        long bias = CdefTaps.bias(strength, shift);
        CdefTaps.constrain(this.differences[first], sums, 0, count, bias, shift, offset);
        for (int tap = first + 1; tap < (first + taps); tap++) {
            CdefTaps.add(this.differences[tap], sums, 0, count, bias, shift);
        }
    }

    // 8 bits per pixel: all sums fit into signed 8-bit lanes, except for the whole sum

    private void addSums(int count, boolean primary, boolean secondary, long even) {
        if (!primary) {
            // Cdef_Sec_Taps are 2 and 1
            roundSums(this.secondaryNear, this.secondaryFar, this.changes, count);
            return;
        }
        weighPrimary(this.primaryNear, this.primaryFar, even, this.firstSums, this.secondSums, count);
        if (secondary) {
            roundSums(this.firstSums, this.secondSums, this.secondaryNear, this.secondaryFar, this.changes, count);
        } else {
            roundSums(this.firstSums, this.secondSums, this.changes, count);
        }
    }

    private static void weighPrimary(long[] near, long[] far, long even, long[] doubled, long[] single, int count) {
        for (int i = 0; i < count; i++) {
            // 2 * (2 * near + far) or 2 * (near + far) + near + far
            long both = near[i] + far[i];
            doubled[i] = both + (near[i] & even);
            single[i] = both & ~even;
        }
    }

    private static void roundSums(long[] doubled, long[] single, long[] changes, int count) {
        for (int i = 0; i < count; i++) {
            changes[i] = roundSum(doubled[i], single[i]) + (ONES * 112L);
        }
    }

    private static void roundSums(long[] doubled, long[] single, long[] near, long[] far, long[] changes, int count) {
        for (int i = 0; i < count; i++) {
            changes[i] = roundSum(doubled[i] + near[i], single[i] + far[i]) + (ONES * 112L);
        }
    }

    // More than 8 bits: the sums of taps with the same weight still fit into 8 bits, but everything after that needs 16 bits

    private void addWideSums(int count, boolean primary, boolean secondary, long even) {
        if (!primary) {
            roundWideSecondary(this.secondaryNear, this.secondaryFar, this.changes, count);
            return;
        }
        weighWidePrimary(this.primaryNear, this.primaryFar, even, this.firstSums, this.secondSums, count);
        if (secondary) {
            roundWideSums(this.firstSums, this.secondSums, this.secondaryNear, this.secondaryFar, this.changes, count);
        } else {
            roundWideSums(this.firstSums, this.secondSums, this.changes, count);
        }
    }

    private static void weighWidePrimary(long[] near, long[] far, long even, long[] evenSums, long[] oddSums, int count) {
        for (int i = 0; i < count; i++) {
            evenSums[i] = weighWide(near[i] & EVEN, far[i] & EVEN, even);
            oddSums[i] = weighWide((near[i] >>> 8) & EVEN, (far[i] >>> 8) & EVEN, even);
        }
    }

    /** {@code 4 * near + 2 * far} for even strengths, otherwise {@code 3 * near + 3 * far}. */
    private static long weighWide(long near, long far, long even) {
        long both = near + far;
        return (both << 1) + (both ^ ((both ^ (near << 1)) & even));
    }

    private static void roundWideSums(long[] evenSums, long[] oddSums, long[] changes, int count) {
        // The weights have a sum of 6, and every sum has a bias of 128
        long bias = WIDE_ONES * (2048L - (6L * 128L));
        for (int i = 0; i < count; i++) {
            changes[i] = roundWide(evenSums[i] + bias) | (roundWide(oddSums[i] + bias) << 8);
        }
    }

    private static void roundWideSums(long[] evenSums, long[] oddSums, long[] near, long[] far, long[] changes, int count) {
        long bias = WIDE_ONES * (2048L - (9L * 128L));
        for (int i = 0; i < count; i++) {
            long even = evenSums[i] + ((near[i] & EVEN) << 1) + (far[i] & EVEN) + bias;
            long odd = oddSums[i] + (((near[i] >>> 8) & EVEN) << 1) + ((far[i] >>> 8) & EVEN) + bias;
            changes[i] = roundWide(even) | (roundWide(odd) << 8);
        }
    }

    private static void roundWideSecondary(long[] near, long[] far, long[] changes, int count) {
        long bias = WIDE_ONES * (2048L - (3L * 128L));
        for (int i = 0; i < count; i++) {
            long even = ((near[i] & EVEN) << 1) + (far[i] & EVEN) + bias;
            long odd = (((near[i] >>> 8) & EVEN) << 1) + ((far[i] >>> 8) & EVEN) + bias;
            changes[i] = roundWide(even) | (roundWide(odd) << 8);
        }
    }

    /** {@code (8 + sum - (sum < 0)) >> 4}, plus 128. The parameter is the sum plus 2048. With 10 bits, sums are between -912 and 912. */
    private static long roundWide(long sums) {
        return ((sums + ((sums >>> 11) & WIDE_ONES) + (WIDE_ONES * 7L)) >>> 4) & EVEN;
    }

    /**
     * Limits the changed pixels to the lowest and highest pixel that the filter used. Pixels rarely go too far, so this first looks for a neighbor on the other side of the
     * new pixel in 4 of the taps. That's enough for almost all of them, and only the rest needs to know the real limits.
     */
    private void limitChanges(int count) {
        // A change by 1 never goes too far, because it needs at least one neighbor in the same direction
        findSmallChanges(this.changes, this.insideLimits, count);
        for (int tap : LIMIT_TAPS) {
            checkLimits(this.changes, this.differences[tap], this.insideLimits, count);
        }
        for (int row = 0; row < count; row++) {
            for (long lanes = ~this.insideLimits[row] & HIGH; lanes != 0L; lanes &= lanes - 1L) {
                this.limitLane(row, Long.numberOfTrailingZeros(lanes) - 7);
            }
        }
    }

    /** Sets the highest bit of all lanes with changes from -1 to 1. */
    private static void findSmallChanges(long[] changes, long[] inside, int count) {
        for (int i = 0; i < count; i++) {
            inside[i] = (changes[i] + ONES) & ((ONES * 257L) - changes[i]);
        }
    }

    /**
     * Sets the highest bit of all lanes where a neighbor is at least as far away from the pixel as its change, in the same direction. This compares halves of differences and
     * changes, because whole differences don't have a free bit for the comparison. The rounding can only miss neighbors that are just far enough.
     */
    private static void checkLimits(long[] changes, long[] differences, long[] inside, int count) {
        for (int i = 0; i < count; i++) {
            long change = changes[i];
            // 128 - (biased change >> 1), so 64 - (change >> 1). A half difference is 63 + ((difference + 1) >> 1)
            long key = HIGH - ((change >>> 1) & LOW);
            // The highest bit is set in all lanes with a neighbor above the change. That's the wrong direction for negative changes
            inside[i] |= (((differences[i] >>> 1) & LOW) + key) ^ (~change & HIGH);
        }
    }

    private void limitLane(int row, int shift) {
        int lowest = 127;
        int highest = 127;
        for (long[] differences : this.differences) {
            int difference = (int) (differences[row] >>> shift) & 255;
            lowest = Math.min(lowest, difference);
            highest = Math.max(highest, difference);
        }
        // Differences have a bias of 127 and changes one of 128
        int change = (int) (this.changes[row] >>> shift) & 255;
        int limited = Math.max(lowest + 1, Math.min(highest + 1, change));
        this.changes[row] += (long) (limited - change) << shift;
    }

}
