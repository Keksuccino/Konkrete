package de.keksuccino.persephone.media.video.av1.filter;

import de.keksuccino.persephone.media.video.av1.frame.Av1Frame;
import org.jetbrains.annotations.NotNull;
import java.util.Arrays;

import static de.keksuccino.persephone.media.util.ByteAccess.LONGS;

/**
 * Filters blocks of video with 10 or 12 bits, with 16-bit lanes for everything. It works for all blocks, but it's a lot slower than a {@link ShortCdefBatch}, because every long only has 4 pixels. So it's only for
 * 12-bit video and for blocks of 10-bit video with large differences and a high damping.<br><br>
 *
 * All lanes are below 32768, so the highest bit is free for comparisons.
 */
final class WideCdefBatch implements CdefBatch {

    private static final int PART_ROWS = 4;
    /** A 1 in every lane. */
    private static final long ONES = 0x0001000100010001L;
    /** The highest bit of every lane. */
    private static final long HIGH = ONES * 0x8000L;
    private static final long LOW = ONES * 0x7FFFL;
    /** The rounded sum of all taps has this on top, so neither the change nor the changed pixel can be negative before the pixel gets limited. */
    private static final long CHANGE_BIAS = ONES * 1024L;

    private final int strengthShift;
    // Index row * 2 is the first long of a row of a block, and row * 2 + 1 is the second one
    private final long[] pixels = new long[MAX_ROWS * 2];
    private final long[] neighbors = new long[MAX_ROWS * 2];
    // Sums of constrained differences of taps with the same weight, as signed lanes
    private final long[] primaryNear = new long[MAX_ROWS * 2];
    private final long[] primaryFar = new long[MAX_ROWS * 2];
    private final long[] secondaryNear = new long[MAX_ROWS * 2];
    private final long[] secondaryFar = new long[MAX_ROWS * 2];
    // The lowest and highest pixel that the filter uses for every pixel
    private final long[] lowest = new long[MAX_ROWS * 2];
    private final long[] highest = new long[MAX_ROWS * 2];

    /**
     * @param bitDepth 10 or 12.
     */
    WideCdefBatch(int bitDepth) {
        this.strengthShift = bitDepth - 8;
    }

    @Override
    public void filter(@NotNull CdefSource source, @NotNull Av1Frame picture, @NotNull CdefQueue queue, int start, int blocks, int primaryStrength, int secondaryStrength, int damping) {
        ShortCdefSource shortSource = (ShortCdefSource) source;
        int count = blocks * source.blockRows * 2;
        for (int block = 0; block < blocks; block++) {
            loadBlock(shortSource, queue.positions[start + block], this.pixels, block * source.blockRows * 2);
        }
        System.arraycopy(this.pixels, 0, this.lowest, 0, count);
        System.arraycopy(this.pixels, 0, this.highest, 0, count);
        Arrays.fill(this.primaryNear, 0, count, 0L);
        Arrays.fill(this.primaryFar, 0, count, 0L);
        Arrays.fill(this.secondaryNear, 0, count, 0L);
        Arrays.fill(this.secondaryFar, 0, count, 0L);
        for (int tap = CdefChanges.firstTap(primaryStrength); tap < CdefChanges.endTap(secondaryStrength); tap++) {
            for (int block = 0; block < blocks; block++) {
                this.loadNeighbors(shortSource, queue.positions[start + block], queue.kinds[start + block], tap, block * source.blockRows * 2);
            }
            int strength = (tap < 4) ? primaryStrength : secondaryStrength;
            long[] sums = (tap < 2) ? this.primaryNear : (tap < 4) ? this.primaryFar : (tap < 8) ? this.secondaryNear : this.secondaryFar;
            addTap(this.neighbors, this.pixels, sums, count, strength, CdefTaps.shift(strength, damping));
            updateLimits(this.neighbors, this.lowest, this.highest, count);
        }
        // Cdef_Pri_Taps are 4 and 2 for even strengths and 3 and 3 for odd ones. That's the strength in the frame header, so without the additional bits
        long odd = -((primaryStrength >> this.strengthShift) & 1L);
        weigh(this.primaryNear, this.primaryFar, this.secondaryNear, this.secondaryFar, odd, count);
        change(this.pixels, this.primaryNear, this.lowest, this.highest, count);
        this.write(shortSource, picture, queue, start, blocks);
    }

    private static void loadBlock(ShortCdefSource source, int position, long[] target, int index) {
        for (int row = 0; row < source.blockRows; row++) {
            target[index + (row * 2)] = (long) LONGS.get(source.pixels, position);
            target[index + (row * 2) + 1] = (long) LONGS.get(source.pixels, position + source.secondOffset);
            position += ShortCdefSource.STRIDE;
        }
    }

    /** Loads one of the neighbors of every pixel. The ones outside of the picture get replaced with the pixel itself, so they change neither the sums nor the limits. */
    private void loadNeighbors(ShortCdefSource source, int position, int kind, int tap, int index) {
        int direction = kind & CdefQueue.DIRECTION_MASK;
        int edges = (kind >> CdefQueue.EDGES_SHIFT) & CdefQueue.EDGES_MASK;
        loadBlock(source, position + source.tapOffsets[direction][tap], this.neighbors, index);
        if (edges == 0) return;
        int columnOffset = CdefSource.tapColumn(direction, tap);
        long firstOutside = source.findOutside(columnOffset, edges, false);
        long secondOutside = source.findOutside(columnOffset, edges, true);
        for (int row = 0; row < source.blockRows; row++) {
            boolean rowOutside = source.isRowOutside(row + CdefSource.tapRow(direction, tap), edges);
            this.replaceNeighbors(index + (row * 2), rowOutside ? -1L : firstOutside);
            this.replaceNeighbors(index + (row * 2) + 1, rowOutside ? -1L : secondOutside);
        }
    }

    private void replaceNeighbors(int index, long mask) {
        this.neighbors[index] ^= (this.neighbors[index] ^ this.pixels[index]) & mask;
    }

    /** Adds the constrained differences of a tap, see {@link CdefTaps} for the formula. */
    private static void addTap(long[] neighbors, long[] pixels, long[] sums, int count, int strength, int shift) {
        long strengths = (ONES * strength) | HIGH;
        long shiftMask = ONES * (0x7FFF >> shift);
        for (int i = 0; i < count; i++) {
            long difference = (neighbors[i] | HIGH) - pixels[i];
            // 1 and all lower bits in lanes with a negative difference
            long negative = (~difference >>> 15) & ONES;
            long sign = (negative << 15) - negative;
            long absolute = ((difference & LOW) ^ sign) + negative;
            // max(0, strength - (|difference| >> shift))
            long limit = keepPositive(strengths - ((absolute >>> shift) & shiftMask));
            // The smaller one of |difference| and limit
            long result = limit - keepPositive((limit | HIGH) - absolute);
            // With the sign of the difference
            sums[i] += result - ((result & sign) << 1);
        }
    }

    /** {@code max(0, value)} for lanes that have 32768 on top. */
    private static long keepPositive(long values) {
        long positive = (values >>> 15) & ONES;
        return values & ((positive << 15) - positive);
    }

    private static void updateLimits(long[] neighbors, long[] lowest, long[] highest, int count) {
        for (int i = 0; i < count; i++) {
            lowest[i] = min(lowest[i], neighbors[i]);
            highest[i] = max(highest[i], neighbors[i]);
        }
    }

    private static long min(long a, long b) {
        return a - keepPositive((a | HIGH) - b);
    }

    private static long max(long a, long b) {
        return b + keepPositive((a | HIGH) - b);
    }

    /** Adds up all taps with their weights in the first array. */
    private static void weigh(long[] primaryNear, long[] primaryFar, long[] secondaryNear, long[] secondaryFar, long odd, int count) {
        for (int i = 0; i < count; i++) {
            // 2 * (2 * near + far) or 2 * (near + far) + near + far. The sums are signed lanes, so a mask can only select whole arrays and no lanes
            long both = primaryNear[i] + primaryFar[i];
            primaryNear[i] = (both << 1) + ((odd & both) | (~odd & (primaryNear[i] << 1))) + (secondaryNear[i] << 1) + secondaryFar[i];
        }
    }

    /** Calculates the new pixels in the first array. */
    private static void change(long[] pixels, long[] sums, long[] lowest, long[] highest, int count) {
        for (int i = 0; i < count; i++) {
            // (8 + sum - (sum < 0)) >> 4. Sums are between -3648 and 3648
            long sum = sums[i] + (CHANGE_BIAS << 4);
            long change = ((sum + ((sum >>> 14) & ONES) + (ONES * 7L)) >>> 4) & (ONES * 0x0FFFL);
            pixels[i] = min(max(pixels[i] + change, lowest[i] + CHANGE_BIAS), highest[i] + CHANGE_BIAS) - CHANGE_BIAS;
        }
    }

    private void write(ShortCdefSource source, Av1Frame picture, CdefQueue queue, int start, int blocks) {
        int stride = picture.strides[source.plane];
        byte[] first = picture.planes[source.plane];
        byte[] second = source.both ? picture.planes[2] : first;
        int secondOffset = source.both ? 0 : 8;
        int index = 0;
        for (int block = start; block < (start + blocks); block++) {
            int position = queue.picturePositions[block];
            for (int row = 0; row < source.blockRows; row++) {
                LONGS.set(first, position, this.pixels[index]);
                LONGS.set(second, position + secondOffset, this.pixels[index + 1]);
                position += stride;
                index += 2;
            }
        }
    }

}
