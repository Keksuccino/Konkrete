package de.keksuccino.persephone.media.video.av1.filter;

import de.keksuccino.persephone.media.video.av1.frame.Av1Frame;
import java.util.Arrays;

import static de.keksuccino.persephone.media.util.ByteAccess.LONGS;
import static de.keksuccino.persephone.media.video.av1.filter.CdefLanes.*;

/**
 * Filters runs of blocks of 10-bit video. The pixels are in 16-bit lanes, but their differences only have 8 bits, like in a {@link ShortCdefBatch}. That's wrong for blocks with large differences, and
 * {@link #hasLargeDifference} finds them afterwards. They have to get filtered again in another way.
 */
final class ShortCdefCrossFilter extends CdefCrossFilter {

    /** A 1 in every 16-bit lane. */
    private static final long WIDE_ONES = 0x0001000100010001L;

    /** If the lanes are U and V pixels in turns, see {@link ShortCdefSource}. */
    private final boolean both;
    // The pixels of 3 rows, with the first and the second long of every row of a block (see ShortCdefSource) in different arrays
    private final long[][] firstRows = new long[3][];
    private final long[][] secondRows = new long[3][];
    private long[] firstNeighbors;
    private long[] secondNeighbors;
    private long[] firstResult;
    private long[] secondResult;
    /** The bits of all differences between the pixels of the current blocks, and to the pixels on the right of and below them. {@link ShortCdefBatch#LARGE} tells which ones are too large. */
    private long[] seen;
    /** The same for the differences between the first two rows of the blocks and the two rows above them. */
    private long[] seenAbove;

    ShortCdefCrossFilter(boolean both) {
        this.both = both;
    }

    @Override
    protected void prepare(int length) {
        super.prepare(length);
        prepareRows(this.firstRows, length);
        prepareRows(this.secondRows, length);
        this.firstNeighbors = new long[length];
        this.secondNeighbors = new long[length];
        this.firstResult = new long[length];
        this.secondResult = new long[length];
        this.seen = new long[length];
        this.seenAbove = new long[length];
    }

    /**
     * If a block of the last call of {@link #filter} has differences that don't fit into 8 bits. It has wrong pixels in the picture then.
     */
    boolean hasLargeDifference(int column) {
        // The left neighbors are the right neighbors of the block before
        return ((this.seen[column] | this.seen[column + 1] | this.seenAbove[column + 1]) & ShortCdefBatch.LARGE) != 0L;
    }

    @Override
    protected void startRun(int start, int end, boolean known) {
        // The last rows of the row of blocks above are still in there. Their differences to other pixels than the first rows of these blocks only make the check a bit too careful
        if (!known) Arrays.fill(this.seen, start - 1, end, 0L);
    }

    @Override
    protected void startBlocks(int start, int end) {
        System.arraycopy(this.seen, start - 1, this.seenAbove, start - 1, (end - start) + 1);
        Arrays.fill(this.seen, start - 1, end, 0L);
    }

    @Override
    protected void loadRow(CdefSource source, int row, int start, int end) {
        this.load(source, row, 0, select(this.firstRows, row), select(this.secondRows, row), start - 1, end);
    }

    /**
     * Loads a row of pixels.
     *
     * @param distance 0 for the pixels themselves, otherwise how far their neighbors on the right are away.
     */
    private void load(CdefSource source, int row, int distance, long[] first, long[] second, int start, int end) {
        int position = source.position(row) - source.blockBytes + (distance * 2);
        int secondOffset = ((ShortCdefSource) source).secondOffset;
        if (source.both) {
            load(source.pixels, position, first, start, end);
            load(source.pixels, position + secondOffset, second, start, end);
        } else {
            load(source.pixels, position, position + secondOffset, first, second, start, end);
        }
    }

    private static void load(byte[] pixels, int position, long[] target, int start, int end) {
        for (int i = start; i < end; i++) {
            target[i] = (long) LONGS.get(pixels, position + (i * 8));
        }
    }

    private static void load(byte[] pixels, int firstPosition, int secondPosition, long[] first, long[] second, int start, int end) {
        for (int i = start; i < end; i++) {
            first[i] = (long) LONGS.get(pixels, firstPosition + (i * 16));
            second[i] = (long) LONGS.get(pixels, secondPosition + (i * 16));
        }
    }

    @Override
    protected void subtractRows(int neighborRow, int row, int start, int end) {
        ShortCdefBatch.subtract(select(this.firstRows, neighborRow), select(this.secondRows, neighborRow), select(this.firstRows, row), select(this.secondRows, row), this.differences, this.seen, start, end);
    }

    @Override
    protected void subtractRight(CdefSource source, int row, int distance, int start, int end) {
        this.load(source, row, distance, this.firstNeighbors, this.secondNeighbors, start, end);
        ShortCdefBatch.subtract(this.firstNeighbors, this.secondNeighbors, select(this.firstRows, row), select(this.secondRows, row), this.differences, this.seen, start, end);
    }

    @Override
    protected void addTaps(int distance, long[] right, long[] rightBefore, long[] below, long[] above, long[] target, int start, int end) {
        if (this.both) {
            addTapsBoth(right, rightBefore, below, above, target, start, end, distance * 16);
        } else if (distance == 1) {
            addNearTaps(right, rightBefore, below, above, target, start, end);
        } else {
            addFarTaps(right, rightBefore, below, above, target, start, end);
        }
    }

    /** For U in the even lanes and V in the odd lanes. */
    private static void addTapsBoth(long[] right, long[] rightBefore, long[] below, long[] above, long[] target, int start, int end, int bits) {
        for (int i = start; i < end; i++) {
            target[i] = right[i] + below[i] - above[i] - ((right[i] << bits) | (rightBefore[i] >>> (64 - bits)));
        }
    }

    // In a single plane, the lanes are the pixels 0, 4, 1, 5, 2, 6, 3 and 7 of a row. So moving by one pixel is moving by two lanes, except for the pixels 0 and 4. Pixel 0 needs lane 7 of the block before,
    // and pixel 4 needs lane 6 of the same block

    private static void addNearTaps(long[] right, long[] rightBefore, long[] below, long[] above, long[] target, int start, int end) {
        for (int i = start; i < end; i++) {
            target[i] = right[i] + below[i] - above[i] - ((right[i] << 16) | (rightBefore[i] >>> 56) | ((right[i] >>> 40) & 0xFF00L));
        }
    }

    /** The same for a distance of two pixels: the pixels 0 and 1 need the lanes 5 and 7 of the block before, and the pixels 4 and 5 need the lanes 4 and 6. */
    private static void addFarTaps(long[] right, long[] rightBefore, long[] below, long[] above, long[] target, int start, int end) {
        for (int i = start; i < end; i++) {
            target[i] = right[i] + below[i] - above[i] - ((right[i] << 32) | ((rightBefore[i] >>> 40) & 0x00FF00FFL) | ((right[i] >>> 24) & 0xFF00FF00L));
        }
    }

    @Override
    protected void applyTaps(int row, long[] near, long[] far, int start, int end) {
        applyTaps(select(this.firstRows, row), select(this.secondRows, row), near, far, this.firstResult, this.secondResult, start, end);
    }

    private static void applyTaps(long[] first, long[] second, long[] near, long[] far, long[] firstResult, long[] secondResult, int start, int end) {
        for (int i = start; i < end; i++) {
            long change = calculateChange(near[i], far[i]);
            firstResult[i] = first[i] + (change & EVEN) - (WIDE_ONES * CHANGE_BIAS);
            secondResult[i] = second[i] + ((change >>> 8) & EVEN) - (WIDE_ONES * CHANGE_BIAS);
        }
    }

    @Override
    protected void writeRow(CdefSource source, int[] columns, int from, int to, Av1Frame picture, int position) {
        int blockBytes = source.pictureBlockBytes;
        if (source.both) {
            write(picture.planes[1], position, blockBytes, this.firstResult, columns, from, to);
            write(picture.planes[2], position, blockBytes, this.secondResult, columns, from, to);
        } else {
            write(picture.planes[source.plane], position, blockBytes, this.firstResult, columns, from, to);
            write(picture.planes[source.plane], position + 8, blockBytes, this.secondResult, columns, from, to);
        }
    }

    private static void write(byte[] target, int position, int blockBytes, long[] result, int[] columns, int from, int to) {
        for (int i = from; i < to; i++) {
            LONGS.set(target, position + (columns[i] * blockBytes), result[columns[i] + 1]);
        }
    }

}
