package de.keksuccino.persephone.media.video.av1.filter;

import de.keksuccino.persephone.media.video.av1.frame.DecodingFrame;
import org.jetbrains.annotations.NotNull;

import static de.keksuccino.persephone.media.util.ByteAccess.INTS;
import static de.keksuccino.persephone.media.util.ByteAccess.LONGS;

/**
 * The unfiltered pixels of 8-bit video. If it has both chroma planes, U and V pixels are in turns. So every row of a block is 8 bytes in a row, which fit into a single long.<br>
 * On the left and right side of the picture it repeats the pixels at the edge. The filter doesn't use them, but this way they never add contrast to a block.
 */
final class ByteCdefSource extends CdefSource {

    /** Bytes from a pixel to the pixel below it. Frames are never wider than 8192 pixels. */
    static final int STRIDE = 8192 + (BORDER_BYTES * 2);

    /** Bytes from a pixel to the next pixel of the same plane. */
    final int pixelBytes;

    ByteCdefSource(int plane, boolean both, int blockRows) {
        super(plane, both, blockRows, STRIDE, both ? 2 : 1, 8, both ? 4 : 8);
        this.pixelBytes = both ? 2 : 1;
    }

    @Override
    long findOutside(int columnOffset, int edges) {
        int bits = columnOffset * this.pixelBytes * 8;
        if ((bits < 0) && ((edges & EDGE_LEFT) != 0)) return -1L >>> (64 + bits);
        if ((bits > 0) && ((edges & EDGE_RIGHT) != 0)) return -1L << (64 - bits);
        return 0L;
    }

    @Override
    void copy(@NotNull DecodingFrame frame, int stripe, int startBlockRow, int endBlockRow, boolean @NotNull [] needed) {
        super.copy(frame, stripe, startBlockRow, endBlockRow, needed);
        int rows = (endBlockRow - startBlockRow) * this.blockRows;
        for (int row = -BORDER_ROWS; row < (rows + BORDER_ROWS); row++) {
            this.repeatEdges(this.position(row), (frame.header.miCols >> 1) * 8);
        }
    }

    @Override
    protected void copyRow(byte[][] planes, int position, int row, int startBlock, int blocks) {
        int target = this.position(row) + (startBlock * 8);
        if (this.both) {
            interleave(planes[1], planes[2], position, this.pixels, target, blocks * 8);
        } else {
            System.arraycopy(planes[this.plane], position, this.pixels, target, blocks * 8);
        }
    }

    /** Writes {@code length} bytes with one U pixel, one V pixel and so on. */
    private static void interleave(byte[] u, byte[] v, int position, byte[] target, int targetPosition, int length) {
        for (int i = 0; i < length; i += 8) {
            long pixels = spread((int) INTS.get(u, position + (i >> 1))) | (spread((int) INTS.get(v, position + (i >> 1))) << 8);
            LONGS.set(target, targetPosition + i, pixels);
        }
    }

    /** Moves the 4 bytes of an int into the even lanes of a long. */
    private static long spread(int bytes) {
        long value = bytes & 0xFFFFFFFFL;
        value = (value | (value << 16)) & 0x0000FFFF0000FFFFL;
        return (value | (value << 8)) & CdefLanes.EVEN;
    }

    private void repeatEdges(int position, int length) {
        byte[] pixels = this.pixels;
        for (int i = 1; i <= (2 * this.pixelBytes); i++) {
            pixels[position - i] = pixels[(position - i) + this.pixelBytes];
            pixels[position + length + i - 1] = pixels[(position + length + i - 1) - this.pixelBytes];
        }
    }

}
