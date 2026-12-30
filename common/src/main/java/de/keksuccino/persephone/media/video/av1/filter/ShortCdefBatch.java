package de.keksuccino.persephone.media.video.av1.filter;

import de.keksuccino.persephone.media.video.av1.frame.Av1Frame;
import org.jetbrains.annotations.NotNull;
import java.util.Arrays;

import static de.keksuccino.persephone.media.util.ByteAccess.LONGS;
import static de.keksuccino.persephone.media.video.av1.filter.CdefLanes.EVEN;

/**
 * Filters blocks of 10-bit video. The pixels of a row need two longs with 16-bit lanes ({@link ShortCdefSource}), but nearly all differences between neighbors are so small that they fit into 8 bits. So the
 * differences of a whole row fit into a single long, with the ones of the first long in the even lanes and the ones of the second long in the odd lanes. After that, {@link CdefChanges} calculates with 8 pixels
 * per long, like for 8-bit video.<br><br>
 *
 * Blocks with larger differences only get filtered here if the damping is low enough to limit the differences ({@link CdefTaps}). All others go to a {@link WideCdefBatch}.
 */
final class ShortCdefBatch implements CdefBatch {

    private static final int PART_ROWS = 4;
    /** A 1 in every 16-bit lane. */
    private static final long WIDE_ONES = 0x0001000100010001L;
    /** Gets added to all differences: 127 for the 8 bits that are left later, and a higher bit, so the lanes can't get negative. */
    private static final long DIFFERENCE_BIAS = (0x4000 + 127) * WIDE_ONES;
    /** Biased differences have one of these bits if they don't fit into 8 bits. A negative one has all of them, because it borrows from the higher bit. */
    static final long LARGE = 0x3F00 * WIDE_ONES;

    private final CdefQueue wideQueue;
    private final CdefChanges changes = new CdefChanges(10);
    /** The positions of the current neighbor of all blocks. */
    private final int[] neighborPositions = new int[MAX_ROWS / PART_ROWS];
    // DIFFERENCE_BIAS - pixels, for both longs of a row
    private final long[] firstBases = new long[MAX_ROWS];
    private final long[] secondBases = new long[MAX_ROWS];
    // The pixels of one neighbor, and the results at the end
    private final long[] first = new long[MAX_ROWS];
    private final long[] second = new long[MAX_ROWS];
    /** All bits that any biased difference of a row has. */
    private final long[] seen = new long[MAX_ROWS];

    /**
     * @param wideQueue Gets all blocks that this batch can't filter. It has to get filtered after the last batch, because this one writes wrong pixels for these blocks.
     */
    ShortCdefBatch(@NotNull CdefQueue wideQueue) {
        this.wideQueue = wideQueue;
    }

    @Override
    public void filter(@NotNull CdefSource source, @NotNull Av1Frame picture, @NotNull CdefQueue queue, int start, int blocks, int primaryStrength, int secondaryStrength, int damping) {
        int secondOffset = ((ShortCdefSource) source).secondOffset;
        int blockRows = source.blockRows;
        int count = blocks * blockRows;
        load(source.pixels, queue.positions, start, blocks, blockRows, secondOffset, this.first, this.second);
        negate(this.first, this.second, this.firstBases, this.secondBases, count);
        Arrays.fill(this.seen, 0, count, 0L);
        int firstTap = CdefChanges.firstTap(primaryStrength);
        int endTap = CdefChanges.endTap(secondaryStrength);
        for (int tap = firstTap; tap < endTap; tap++) {
            for (int block = 0; block < blocks; block++) {
                this.neighborPositions[block] = queue.positions[start + block] + source.tapOffsets[queue.kinds[start + block] & CdefQueue.DIRECTION_MASK][tap];
            }
            load(source.pixels, this.neighborPositions, 0, blocks, blockRows, secondOffset, this.first, this.second);
            subtract(this.first, this.second, this.firstBases, this.secondBases, this.changes.differences[tap], this.seen, count);
        }
        for (int block = 0; block < blocks; block++) {
            int firstRow = block * blockRows;
            int direction = queue.kinds[start + block] & CdefQueue.DIRECTION_MASK;
            int edges = (queue.kinds[start + block] >> CdefQueue.EDGES_SHIFT) & CdefQueue.EDGES_MASK;
            if (this.hasLargeDifference(firstRow, blockRows)) {
                if (damping > CdefTaps.MAX_DAMPING) {
                    this.wideQueue.add(queue.positions[start + block], queue.picturePositions[start + block], queue.kinds[start + block], primaryStrength, secondaryStrength);
                    continue;
                }
                this.limitDifferences(source, queue.positions[start + block], secondOffset, firstRow, direction, firstTap, endTap);
            }
            if (edges != 0) this.changes.removeOutside(source, firstRow, direction, edges, firstTap, endTap);
        }
        this.changes.calculate(count, primaryStrength, secondaryStrength, damping);
        change(this.firstBases, this.secondBases, this.changes.changes, this.first, this.second, count);
        this.write(source, picture, queue, start, blocks);
    }

    /**
     * Loads the pixels at the same place of all blocks.
     *
     * @param positions Index of the first pixel for every block. The first block is the one at the index {@code start}.
     */
    private static void load(byte[] pixels, int[] positions, int start, int blocks, int blockRows, int secondOffset, long[] first, long[] second) {
        int row = 0;
        for (int block = start; block < (start + blocks); block++) {
            int position = positions[block];
            loadPart(pixels, position, first, row);
            loadPart(pixels, position + secondOffset, second, row);
            row += PART_ROWS;
            if (blockRows == PART_ROWS) continue;
            position += ShortCdefSource.STRIDE * PART_ROWS;
            loadPart(pixels, position, first, row);
            loadPart(pixels, position + secondOffset, second, row);
            row += PART_ROWS;
        }
    }

    private static void loadPart(byte[] pixels, int position, long[] target, int row) {
        target[row] = (long) LONGS.get(pixels, position);
        target[row + 1] = (long) LONGS.get(pixels, position + ShortCdefSource.STRIDE);
        target[row + 2] = (long) LONGS.get(pixels, position + (ShortCdefSource.STRIDE * 2));
        target[row + 3] = (long) LONGS.get(pixels, position + (ShortCdefSource.STRIDE * 3));
    }

    private static void negate(long[] first, long[] second, long[] firstBases, long[] secondBases, int count) {
        for (int i = 0; i < count; i++) {
            firstBases[i] = DIFFERENCE_BIAS - first[i];
            secondBases[i] = DIFFERENCE_BIAS - second[i];
        }
    }

    private static void subtract(long[] first, long[] second, long[] firstBases, long[] secondBases, long[] differences, long[] seen, int count) {
        for (int i = 0; i < count; i++) {
            long a = first[i] + firstBases[i];
            long b = second[i] + secondBases[i];
            seen[i] |= a | b;
            differences[i] = packDifferences(a, b);
        }
    }

    /** The same as {@link #subtract(long[], long[], long[], long[], long[], long[], int)} for a part of a row, directly with the pixels. */
    static void subtract(long[] firstNeighbors, long[] secondNeighbors, long[] first, long[] second, long[] differences, long[] seen, int start, int end) {
        for (int i = start; i < end; i++) {
            long a = firstNeighbors[i] + DIFFERENCE_BIAS - first[i];
            long b = secondNeighbors[i] + DIFFERENCE_BIAS - second[i];
            seen[i] |= a | b;
            differences[i] = packDifferences(a, b);
        }
    }

    private static long packDifferences(long first, long second) {
        return (first & EVEN) | ((second & EVEN) << 8);
    }

    private boolean hasLargeDifference(int firstRow, int rows) {
        long all = 0L;
        for (int row = firstRow; row < (firstRow + rows); row++) {
            all |= this.seen[row];
        }
        return (all & LARGE) != 0L;
    }

    /** Calculates the differences of a block again, and limits them to -127 and 128. */
    private void limitDifferences(CdefSource source, int position, int secondOffset, int firstRow, int direction, int firstTap, int endTap) {
        for (int tap = firstTap; tap < endTap; tap++) {
            long[] target = this.changes.differences[tap];
            int neighbors = position + source.tapOffsets[direction][tap];
            for (int row = firstRow; row < (firstRow + source.blockRows); row++) {
                long a = limit((long) LONGS.get(source.pixels, neighbors) + this.firstBases[row]);
                long b = limit((long) LONGS.get(source.pixels, neighbors + secondOffset) + this.secondBases[row]);
                target[row] = packDifferences(a, b);
                neighbors += ShortCdefSource.STRIDE;
            }
        }
    }

    /** Limits the lanes of biased differences to 0 and 255. */
    private static long limit(long differences) {
        // 0 in lanes with a negative value, because they borrowed the higher bit of the bias
        long positive = (differences >>> 14) & WIDE_ONES;
        long values = differences & ((positive << 14) - positive);
        // They are at most 1150, so after adding 0x7F00 the highest bit is set exactly from 256 on
        long large = ((values + (0x7F00 * WIDE_ONES)) >>> 15) & WIDE_ONES;
        return values | ((large << 8) - large);
    }

    /** Calculates the new pixels. */
    private static void change(long[] firstBases, long[] secondBases, long[] changes, long[] first, long[] second, int count) {
        long bias = DIFFERENCE_BIAS - (CdefChanges.BIAS & EVEN);
        for (int i = 0; i < count; i++) {
            first[i] = bias - firstBases[i] + (changes[i] & EVEN);
            second[i] = bias - secondBases[i] + ((changes[i] >>> 8) & EVEN);
        }
    }

    /** Writes the new pixels of all blocks into the picture. */
    private void write(CdefSource source, Av1Frame picture, CdefQueue queue, int start, int blocks) {
        int stride = picture.strides[source.plane];
        byte[] firstTarget = picture.planes[source.plane];
        byte[] secondTarget = source.both ? picture.planes[2] : firstTarget;
        int secondOffset = source.both ? 0 : 8;
        int row = 0;
        for (int block = start; block < (start + blocks); block++) {
            int position = queue.picturePositions[block];
            for (int part = 0; part < source.blockRows; part += PART_ROWS) {
                writePart(this.first, row, firstTarget, position, stride);
                writePart(this.second, row, secondTarget, position + secondOffset, stride);
                position += PART_ROWS * stride;
                row += PART_ROWS;
            }
        }
    }

    private static void writePart(long[] rows, int row, byte[] target, int position, int stride) {
        LONGS.set(target, position, rows[row]);
        LONGS.set(target, position + stride, rows[row + 1]);
        LONGS.set(target, position + (2 * stride), rows[row + 2]);
        LONGS.set(target, position + (3 * stride), rows[row + 3]);
    }

}
