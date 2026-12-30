package de.keksuccino.persephone.media.video.av1.filter;

import de.keksuccino.persephone.media.video.av1.frame.Av1Frame;

import static de.keksuccino.persephone.media.util.ByteAccess.LONGS;
import static de.keksuccino.persephone.media.video.av1.filter.CdefLanes.*;

/**
 * Filters runs of blocks of 8-bit video. The lanes of all arrays have the same order as the pixels in {@link ByteCdefSource}.
 */
final class ByteCdefCrossFilter extends CdefCrossFilter {

    private final int pixelBytes;
    private final long[][] rows = new long[3][];
    private long[] neighbors;
    private long[] result;

    ByteCdefCrossFilter(int pixelBytes) {
        this.pixelBytes = pixelBytes;
    }

    @Override
    protected void prepare(int length) {
        super.prepare(length);
        prepareRows(this.rows, length);
        this.neighbors = new long[length];
        this.result = new long[length];
    }

    @Override
    protected void loadRow(CdefSource source, int row, int start, int end) {
        load(source.pixels, source.position(row) - 8, select(this.rows, row), start - 1, end);
    }

    private static void load(byte[] pixels, int position, long[] target, int start, int end) {
        for (int i = start; i < end; i++) {
            target[i] = (long) LONGS.get(pixels, position + (i * 8));
        }
    }

    @Override
    protected void subtractRows(int neighborRow, int row, int start, int end) {
        subtract(select(this.rows, neighborRow), select(this.rows, row), this.differences, start, end);
    }

    @Override
    protected void subtractRight(CdefSource source, int row, int distance, int start, int end) {
        load(source.pixels, source.position(row) - 8 + (distance * this.pixelBytes), this.neighbors, start, end);
        subtract(this.neighbors, select(this.rows, row), this.differences, start, end);
    }

    /**
     * Calculates the differences between any two rows of pixels. Differences that don't fit into 8 bits become 0 or 128. That's fine, because constrain is 0 for all
     * differences above 120.
     */
    private static void subtract(long[] neighbors, long[] pixels, long[] target, int start, int end) {
        for (int i = start; i < end; i++) {
            long neighbor = neighbors[i];
            long pixel = pixels[i];
            long differentHighBits = (neighbor ^ pixel) & HIGH;
            long difference = ((neighbor & LOW) + (LOW - (pixel & LOW))) ^ differentHighBits;
            // If the highest bits differ, the one of the neighbor tells the sign. The difference is too large if it has the wrong sign
            long tooLarge = differentHighBits & (difference ^ neighbor);
            target[i] = difference | (tooLarge - (tooLarge >>> 7));
        }
    }

    @Override
    protected void addTaps(int distance, long[] right, long[] rightBefore, long[] below, long[] above, long[] target, int start, int end) {
        addTaps(right, rightBefore, below, above, target, start, end, distance * this.pixelBytes * 8);
    }

    private static void addTaps(long[] right, long[] rightBefore, long[] below, long[] above, long[] target, int start, int end, int bits) {
        for (int i = start; i < end; i++) {
            target[i] = right[i] + below[i] - above[i] - ((right[i] << bits) | (rightBefore[i] >>> (64 - bits)));
        }
    }

    @Override
    protected void applyTaps(int row, long[] near, long[] far, int start, int end) {
        applyTaps(select(this.rows, row), near, far, this.result, start, end);
    }

    private static void applyTaps(long[] pixels, long[] near, long[] far, long[] target, int start, int end) {
        for (int i = start; i < end; i++) {
            target[i] = pixels[i] + calculateChange(near[i], far[i]) - (ONES * CHANGE_BIAS);
        }
    }

    @Override
    protected void writeRow(CdefSource source, int[] columns, int from, int to, Av1Frame picture, int position) {
        long[] result = this.result;
        if (source.both) {
            byte[] u = picture.planes[1];
            byte[] v = picture.planes[2];
            for (int i = from; i < to; i++) {
                writeChroma(u, v, position + (columns[i] * 4), result[columns[i] + 1]);
            }
        } else {
            byte[] pixels = picture.planes[source.plane];
            for (int i = from; i < to; i++) {
                LONGS.set(pixels, position + (columns[i] * 8), result[columns[i] + 1]);
            }
        }
    }

}
