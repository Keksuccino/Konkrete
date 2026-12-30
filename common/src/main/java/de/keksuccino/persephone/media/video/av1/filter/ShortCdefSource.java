package de.keksuccino.persephone.media.video.av1.filter;

import static de.keksuccino.persephone.media.video.av1.filter.CdefLanes.EVEN;

/**
 * The unfiltered pixels of video with 10 or 12 bits, with two bytes per pixel. A row of a block has 16 bytes, so it's always two longs with 4 pixels each:
 * <ul>
 *     <li>If it's a single plane, the second long has the pixels 4 to 7 and directly follows the first one.</li>
 *     <li>If it has both chroma planes, the first long has the U pixels and the second one the V pixels. The V pixels are in the second half of every row.</li>
 * </ul>
 * {@link #secondOffset} is the distance between both, so the filters don't need to know the difference.
 */
final class ShortCdefSource extends CdefSource {

    /** The rows of the chroma planes of video with half the width are never longer than this, and each plane gets one half of a row. */
    private static final int HALF_STRIDE = 8192 + (BORDER_BYTES * 2);
    /** Bytes from a pixel to the pixel below it. Frames are never wider than 8192 pixels. */
    static final int STRIDE = HALF_STRIDE * 2;

    /** Bytes from the first to the second long of a row of a block. */
    final int secondOffset;

    ShortCdefSource(int plane, boolean both, int blockRows) {
        super(plane, both, blockRows, STRIDE, 2, both ? 8 : 16, both ? 8 : 16);
        this.secondOffset = both ? HALF_STRIDE : 8;
    }

    @Override
    long findOutside(int columnOffset, int edges) {
        // The differences of the first long are in the even lanes
        return (this.findOutside(columnOffset, edges, false) & EVEN) | (this.findOutside(columnOffset, edges, true) & ~EVEN);
    }

    /** The same as {@link #findOutside(int, int)}, but for the 16-bit lanes of the first or the second long. */
    long findOutside(int columnOffset, int edges, boolean second) {
        if ((columnOffset < 0) && ((edges & EDGE_LEFT) != 0) && (this.both || !second)) return -1L >>> (64 + (columnOffset * 16));
        if ((columnOffset > 0) && ((edges & EDGE_RIGHT) != 0) && (this.both || second)) return -1L << (64 - (columnOffset * 16));
        return 0L;
    }

    @Override
    protected void copyRow(byte[][] planes, int position, int row, int startBlock, int blocks) {
        int target = this.position(row) + (startBlock * this.blockBytes);
        System.arraycopy(planes[this.plane], position, this.pixels, target, blocks * this.blockBytes);
        if (this.both) System.arraycopy(planes[2], position, this.pixels, target + this.secondOffset, blocks * this.blockBytes);
    }

}
