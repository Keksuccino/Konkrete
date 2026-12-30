package de.keksuccino.persephone.media.video.av1.filter;

import de.keksuccino.persephone.media.video.av1.frame.Av1Frame;
import org.jetbrains.annotations.NotNull;

import static de.keksuccino.persephone.media.util.ByteAccess.LONGS;
import static de.keksuccino.persephone.media.video.av1.filter.CdefLanes.*;

/**
 * Filters blocks of 8-bit video. The differences between two rows of pixels get calculated with a single addition, which is wrong for differences below -127 or above 128. So
 * {@link ByteCdefPlaneFilter} has to set {@link CdefQueue#FLAG} for all blocks that may have such differences.
 */
final class ByteCdefBatch implements CdefBatch {

    /** Pixels get loaded and written in parts of 4 rows. That's a whole block of the chroma planes in 4:2:0 video, and half of all other blocks. */
    private static final int PART_ROWS = 4;

    private final CdefChanges changes = new CdefChanges(8);
    private final long[] pixels = new long[MAX_ROWS];
    /** What has to be added to a row of neighbors to get their differences to the pixels, plus 127. */
    private final long[] bases = new long[MAX_ROWS];

    @Override
    public void filter(@NotNull CdefSource source, @NotNull Av1Frame picture, @NotNull CdefQueue queue, int start, int blocks, int primaryStrength, int secondaryStrength, int damping) {
        int blockRows = source.blockRows;
        for (int block = 0; block < blocks; block++) {
            this.loadPixels(source.pixels, queue.positions[start + block], block * blockRows, blockRows);
        }
        int firstTap = CdefChanges.firstTap(primaryStrength);
        int endTap = CdefChanges.endTap(secondaryStrength);
        for (int tap = firstTap; tap < endTap; tap++) {
            this.subtract(source, queue, start, blocks, tap, this.changes.differences[tap]);
        }
        for (int block = 0; block < blocks; block++) {
            int kind = queue.kinds[start + block];
            if (kind <= CdefQueue.DIRECTION_MASK) continue;
            int direction = kind & CdefQueue.DIRECTION_MASK;
            int edges = (kind >> CdefQueue.EDGES_SHIFT) & CdefQueue.EDGES_MASK;
            if ((kind & CdefQueue.FLAG) != 0) this.limitDifferences(source, queue.positions[start + block], block * blockRows, direction, firstTap, endTap);
            if (edges != 0) this.changes.removeOutside(source, block * blockRows, direction, edges, firstTap, endTap);
        }
        this.changes.calculate(blocks * blockRows, primaryStrength, secondaryStrength, damping);
        this.write(source, picture, queue, start, blocks);
    }

    private void loadPixels(byte[] source, int position, int firstRow, int rows) {
        for (int row = firstRow; row < (firstRow + rows); row++) {
            long pixels = (long) LONGS.get(source, position);
            this.pixels[row] = pixels;
            this.bases[row] = LOW - pixels;
            position += ByteCdefSource.STRIDE;
        }
    }

    /** Calculates the differences to a neighbor for all blocks. */
    private void subtract(CdefSource source, CdefQueue queue, int start, int blocks, int tap, long[] target) {
        int row = 0;
        for (int block = start; block < (start + blocks); block++) {
            int position = queue.positions[block] + source.tapOffsets[queue.kinds[block] & CdefQueue.DIRECTION_MASK][tap];
            subtractPart(source.pixels, position, this.bases, target, row);
            row += PART_ROWS;
            if (source.blockRows == PART_ROWS) continue;
            subtractPart(source.pixels, position + (ByteCdefSource.STRIDE * PART_ROWS), this.bases, target, row);
            row += PART_ROWS;
        }
    }

    private static void subtractPart(byte[] source, int position, long[] bases, long[] target, int row) {
        target[row] = (long) LONGS.get(source, position) + bases[row];
        target[row + 1] = (long) LONGS.get(source, position + ByteCdefSource.STRIDE) + bases[row + 1];
        target[row + 2] = (long) LONGS.get(source, position + (ByteCdefSource.STRIDE * 2)) + bases[row + 2];
        target[row + 3] = (long) LONGS.get(source, position + (ByteCdefSource.STRIDE * 3)) + bases[row + 3];
    }

    /** Calculates the differences of a block again, and limits them to -127 and 128. */
    private void limitDifferences(CdefSource source, int position, int firstRow, int direction, int firstTap, int endTap) {
        for (int tap = firstTap; tap < endTap; tap++) {
            long[] target = this.changes.differences[tap];
            int neighbors = position + source.tapOffsets[direction][tap];
            for (int row = 0; row < source.blockRows; row++) {
                target[firstRow + row] = subtractLimited((long) LONGS.get(source.pixels, neighbors + (row * ByteCdefSource.STRIDE)), this.pixels[firstRow + row]);
            }
        }
    }

    private static long subtractLimited(long neighbor, long pixel) {
        long differentHighBits = (neighbor ^ pixel) & HIGH;
        long difference = ((neighbor & LOW) + (LOW - (pixel & LOW))) ^ differentHighBits;
        // If the highest bits differ, the one of the neighbor tells the sign. The difference is too large if it has the wrong sign
        long tooLarge = differentHighBits & (difference ^ neighbor);
        long mask = (tooLarge << 1) - (tooLarge >>> 7);
        long higher = neighbor & HIGH;
        long limit = (higher << 1) - (higher >>> 7);
        return difference ^ ((difference ^ limit) & mask);
    }

    private void write(CdefSource source, Av1Frame picture, CdefQueue queue, int start, int blocks) {
        int stride = picture.strides[source.plane];
        int parts = source.blockRows / PART_ROWS;
        int row = 0;
        for (int block = start; block < (start + blocks); block++) {
            for (int part = 0; part < parts; part++) {
                int position = queue.picturePositions[block] + (part * PART_ROWS * stride);
                if (source.both) {
                    writeChromaPart(this.pixels, this.changes.changes, row, picture.planes[1], picture.planes[2], position, stride);
                } else {
                    writePart(this.pixels, this.changes.changes, row, picture.planes[source.plane], position, stride);
                }
                row += PART_ROWS;
            }
        }
    }

    private static void writePart(long[] pixels, long[] changes, int row, byte[] target, int position, int stride) {
        for (int i = row; i < (row + PART_ROWS); i++) {
            LONGS.set(target, position, pixels[i] + changes[i] - CdefChanges.BIAS);
            position += stride;
        }
    }

    private static void writeChromaPart(long[] pixels, long[] changes, int row, byte[] u, byte[] v, int position, int stride) {
        for (int i = row; i < (row + PART_ROWS); i++) {
            writeChroma(u, v, position, pixels[i] + changes[i] - CdefChanges.BIAS);
            position += stride;
        }
    }

}
