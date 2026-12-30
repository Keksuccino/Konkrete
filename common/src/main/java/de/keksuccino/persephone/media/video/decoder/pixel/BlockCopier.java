package de.keksuccino.persephone.media.video.decoder.pixel;

import org.jetbrains.annotations.NotNull;

import static de.keksuccino.persephone.media.util.ByteAccess.LONGS;

/**
 * Copies blocks of pixels from one frame to another one. That's the prediction of all blocks whose motion vector points to a whole pixel, which are most of them in videos with little motion. It works for all bit
 * depths, because everything counts bytes.
 */
public final class BlockCopier {

    /** From this many bytes on, copying a row with a single call is faster than copying it in parts of 8 bytes. */
    private static final int LONG_ROW = 64;

    private BlockCopier() {
    }

    /**
     * Copies a block.
     *
     * @param position Index of the first byte of the block in {@code source}.
     * @param offset Index of the first byte of the block in {@code target}.
     * @param rowBytes Bytes per row of the block. Everything below 64 gets rounded up to a multiple of 8, so rows with 2 or 4 bytes also overwrite up to 6 bytes behind them.
     */
    public static void copy(byte @NotNull [] source, int position, int stride, byte @NotNull [] target, int offset, int targetStride, int rowBytes, int height) {
        if (rowBytes >= LONG_ROW) {
            for (int y = 0; y < height; y++) {
                System.arraycopy(source, position, target, offset, rowBytes);
                position += stride;
                offset += targetStride;
            }
            return;
        }
        for (int column = 0; column < rowBytes; column += 8) {
            int from = position + column;
            int to = offset + column;
            for (int y = 0; y < height; y++) {
                LONGS.set(target, to, (long) LONGS.get(source, from));
                from += stride;
                to += targetStride;
            }
        }
    }

}
