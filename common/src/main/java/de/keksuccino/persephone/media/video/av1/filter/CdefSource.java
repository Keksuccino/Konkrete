package de.keksuccino.persephone.media.video.av1.filter;

import de.keksuccino.persephone.media.video.av1.frame.Av1Frame;
import de.keksuccino.persephone.media.video.av1.frame.DecodingFrame;
import org.jetbrains.annotations.NotNull;

/**
 * A copy of the unfiltered pixels of a stripe with the 2 rows above and below it, because CDEF writes into the frame while other blocks still need the old pixels. It's either a single plane where a block is
 * 8 pixels wide, or both chroma planes if their blocks are only 4 pixels wide. So a row of a block always has 8 pixels, and the same code can filter all planes.<br><br>
 *
 * The distance between two rows is a constant that's large enough for all videos. That way the JIT compiler can check the bounds for all rows of a block at once.
 */
abstract class CdefSource {

    /** Cdef_Directions of the specification: row and column of both taps of every direction. */
    private static final int[][] DIRECTIONS = {{-1, 1, -2, 2}, {0, 1, -1, 2}, {0, 1, 0, 2}, {0, 1, 1, 2}, {1, 1, 2, 2}, {1, 0, 2, 1}, {1, 0, 2, 0}, {1, 0, 2, -1}};
    static final int TAPS = 12;
    // For all pairs of neighbors on both sides of a pixel: what has to be added to the direction, and if it's the near (0) or the far (1) pixel
    private static final int[] TAP_TURNS = {0, 0, 2, 6, 2, 6};
    private static final int[] TAP_PIXELS = {0, 1, 0, 0, 1, 1};
    protected static final int BORDER_ROWS = 2;
    /** Free bytes on both sides of a row. */
    protected static final int BORDER_BYTES = 32;

    // Flags for blocks at the edges of the picture, because the pixels outside of it must not get used
    static final int EDGE_LEFT = 1;
    static final int EDGE_RIGHT = 2;
    static final int EDGE_TOP = 4;
    static final int EDGE_BOTTOM = 8;

    /** The plane, or 1 if it's both chroma planes. */
    final int plane;
    /** If it has both chroma planes. */
    final boolean both;
    /** Height of a block in rows: 4 for the chroma planes of 4:2:0 video, otherwise 8. */
    final int blockRows;
    /** Bytes from a pixel to the pixel below it. */
    private final int stride;
    /** Bytes from a block to the next one in {@link #pixels}. */
    final int blockBytes;
    /** Bytes from a block to the next one in the picture. */
    final int pictureBlockBytes;
    byte[] pixels = new byte[0];
    /**
     * The array distances from a pixel to all neighbors that the filter uses, for every direction. The order is: primary near pixel (both sides), primary far pixel, secondary near pixels (both sides of
     * direction + 2, then of direction - 2), secondary far pixels.
     */
    final int[][] tapOffsets = new int[8][TAPS];

    /**
     * @param pixelBytes Bytes from a pixel to the next pixel of the same plane in {@link #pixels}.
     */
    protected CdefSource(int plane, boolean both, int blockRows, int stride, int pixelBytes, int blockBytes, int pictureBlockBytes) {
        this.plane = plane;
        this.both = both;
        this.blockRows = blockRows;
        this.stride = stride;
        this.blockBytes = blockBytes;
        this.pictureBlockBytes = pictureBlockBytes;
        for (int direction = 0; direction < 8; direction++) {
            for (int tap = 0; tap < TAPS; tap++) {
                this.tapOffsets[direction][tap] = (tapRow(direction, tap) * stride) + (tapColumn(direction, tap) * pixelBytes);
            }
        }
    }

    /** Index of the first pixel of a row of the stripe. Row -1 and -2 are above the stripe. */
    int position(int row) {
        return ((row + BORDER_ROWS) * this.stride) + BORDER_BYTES;
    }

    /** Rows from a pixel to one of its neighbors, see {@link #tapOffsets}. */
    static int tapRow(int direction, int tap) {
        return DIRECTIONS[(direction + TAP_TURNS[tap >> 1]) & 7][TAP_PIXELS[tap >> 1] * 2] * (1 - ((tap & 1) * 2));
    }

    /** Columns from a pixel to one of its neighbors. */
    static int tapColumn(int direction, int tap) {
        return DIRECTIONS[(direction + TAP_TURNS[tap >> 1]) & 7][(TAP_PIXELS[tap >> 1] * 2) + 1] * (1 - ((tap & 1) * 2));
    }

    /**
     * If the neighbors of a whole row of a block are above or below the picture (CdefAvailable is 0).
     *
     * @param row Row of the neighbors, counted from the first row of the block.
     * @param edges At which edges of the picture the block is, a combination of the EDGE flags.
     */
    boolean isRowOutside(int row, int edges) {
        return ((row < 0) && ((edges & EDGE_TOP) != 0)) || ((row >= this.blockRows) && ((edges & EDGE_BOTTOM) != 0));
    }

    /**
     * Sets all bits of the lanes of a row where the neighbor is on the left or on the right side of the picture (CdefAvailable is 0). The lanes have the order of the differences in {@link CdefChanges}.
     *
     * @param columnOffset Columns from a pixel to its neighbor, -2 to 2.
     * @param edges At which edges of the picture the block is.
     */
    abstract long findOutside(int columnOffset, int edges);

    /**
     * Copies the parts of a stripe that have blocks that get filtered, and the pixels around them.
     *
     * @param startBlockRow First row of 8x8 blocks of the stripe.
     * @param endBlockRow End of the rows of 8x8 blocks, exclusive.
     * @param needed For every column of 64x64 blocks if anything in it gets filtered.
     */
    void copy(@NotNull DecodingFrame frame, int stripe, int startBlockRow, int endBlockRow, boolean @NotNull [] needed) {
        int columns = frame.header.miCols >> 1;
        int rows = (endBlockRow - startBlockRow) * this.blockRows;
        int size = this.position(rows + BORDER_ROWS);
        if (this.pixels.length < size) this.pixels = new byte[size];
        int columns64 = (columns + 7) >> 3;
        for (int start = 0; start < columns64; start++) {
            if (!needed[start]) continue;
            int end = start + 1;
            while ((end < columns64) && needed[end]) {
                end++;
            }
            // One more block on both sides, for the taps that reach over the edge of the blocks
            int startBlock = Math.max(0, (start * 8) - 1);
            int endBlock = Math.min(columns, (end * 8) + 1);
            this.copyRows(frame, stripe, startBlockRow, endBlockRow, rows, startBlock, endBlock - startBlock);
            start = end;
        }
    }

    private void copyRows(@NotNull DecodingFrame frame, int stripe, int startBlockRow, int endBlockRow, int rows, int startBlock, int blocks) {
        int plane = this.plane;
        int pictureStride = frame.picture.strides[plane];
        byte[][] picture = frame.picture.planes;
        StripeBoundaries boundaries = frame.boundaries;
        int offset = startBlock * this.pictureBlockBytes;
        int picturePosition = Av1Frame.ORIGIN + (startBlockRow * this.blockRows * pictureStride) + offset;
        for (int row = 0; row < rows; row++) {
            this.copyRow(picture, picturePosition + (row * pictureStride), row, startBlock, blocks);
        }
        // At the top and the bottom of the picture this repeats its first and last row. The filter doesn't use them, but this way they never add contrast to a block
        for (int i = 0; i < BORDER_ROWS; i++) {
            if (startBlockRow > 0) {
                this.copyRow(boundaries.cdefRows(), boundaries.rowAbove(plane, stripe, i) + offset, i - BORDER_ROWS, startBlock, blocks);
            } else {
                this.copyRow(picture, picturePosition, i - BORDER_ROWS, startBlock, blocks);
            }
            if (endBlockRow < (frame.header.miRows >> 1)) {
                this.copyRow(boundaries.cdefRows(), boundaries.rowBelow(plane, stripe, i) + offset, rows + i, startBlock, blocks);
            } else {
                this.copyRow(picture, picturePosition + ((rows - 1) * pictureStride), rows + i, startBlock, blocks);
            }
        }
    }

    /**
     * Copies a part of a row.
     *
     * @param position Index of the first pixel of the first block in the planes.
     * @param row The row of the stripe that it gets copied to.
     */
    protected abstract void copyRow(byte[][] planes, int position, int row, int startBlock, int blocks);

}
