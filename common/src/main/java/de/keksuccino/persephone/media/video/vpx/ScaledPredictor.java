package de.keksuccino.persephone.media.video.vpx;

import org.jetbrains.annotations.NotNull;
import static de.keksuccino.persephone.media.video.decoder.pixel.ByteAccess.LONGS;

/**
 * Predicts blocks from reference frames with another size than the current frame (section 8.5.2.3 of the VP9 specification, VP8 doesn't have that). Every column and every row has its own
 * filter. One object per thread, because it has scratch memory.
 */
public final class ScaledPredictor {

    /** Distance between two rows in {@link #pixels}. */
    public static final int STRIDE = 64;
    /** Width of the columns that get processed together. */
    private static final int STRIP = 8;
    /** References have up to twice the size of the current frame. */
    private static final int MAX_ROWS = (2 * 64) + 8;
    /** 64 to round, and 16384 to make the sums in the two highest lanes positive. Only the highest one matters, but the one below must not change it. */
    private static final long PACKED_ROUNDING = (16448L << 48) + (16384L << 32);

    /** The predicted block. */
    public final byte @NotNull [] pixels = new byte[STRIDE * 64];
    /** The output of the horizontal filter for a strip. */
    private final byte[] rows = new byte[STRIP * MAX_ROWS];

    /**
     * Predicts a block and writes it to {@link #pixels}.
     *
     * @param source The pixels of the reference frame. All pixels that the filters read have to be there: 3 before and 4 after the block in both directions.
     * @param position Index of the whole-pixel position of the first pixel in {@code source}.
     * @param filter See {@link SubpelFilters}.
     * @param fractionX Position of the first pixel between two pixels of the reference frame, in units of 1/16 pixels.
     * @param stepX Distance between two columns in the reference frame, in units of 1/16 pixels.
     * @param width Up to 64, gets rounded up to a multiple of 8.
     * @param height Up to 64.
     */
    public void predict(byte @NotNull [] source, int position, int stride, int filter, int fractionX, int stepX, int fractionY, int stepY, int width, int height) {
        int count = ((fractionY + (stepY * (height - 1))) >> 4) + 8;
        for (int column = 0; column < width; column += STRIP) {
            for (int x = 0; x < STRIP; x++) {
                int offsetX = fractionX + (stepX * (column + x));
                this.filterColumn(source, position - (3 * stride) + (offsetX >> 4), stride, count, SubpelFilters.index(filter, offsetX & 15), x);
            }
            for (int y = 0; y < height; y++) {
                int offsetY = fractionY + (stepY * y);
                filterRow(this.rows, (offsetY >> 4) * STRIP, SubpelFilters.index(filter, offsetY & 15), this.pixels, (y * STRIDE) + column);
            }
        }
    }

    /**
     * Filters a single column of a strip horizontally. The highest lane of the products with {@link SubpelFilters#PACKED} is the sum of the filter.
     */
    private void filterColumn(byte[] source, int position, int stride, int height, int filter, int x) {
        long even = SubpelFilters.PACKED[filter >> 2];
        long odd = SubpelFilters.PACKED[(filter >> 2) + 1];
        for (int y = 0; y < height; y++) {
            long eight = (long) LONGS.get(source, position - 3);
            // The bias is 128 after the shift
            int pixel = (int) ((((eight & SubpelSums.BYTES) * even) + (((eight >>> 8) & SubpelSums.BYTES) * odd) + PACKED_ROUNDING) >>> 55) - 128;
            this.rows[(y * STRIP) + x] = (byte) Math.max(0, Math.min(pixel, 255));
            position += stride;
        }
    }

    /**
     * Filters 8 pixels vertically.
     *
     * @param position Index of the first of the 8 rows that the filter reads.
     */
    private static void filterRow(byte[] rows, int position, int filter, byte[] target, int offset) {
        long even = SubpelSums.ROUNDING;
        long odd = SubpelSums.ROUNDING;
        for (int i = 0; i < 8; i++) {
            long eight = (long) LONGS.get(rows, position + (i * STRIP));
            int coefficient = SubpelFilters.coefficient(filter, i);
            even += (eight & SubpelSums.BYTES) * coefficient;
            odd += ((eight >>> 8) & SubpelSums.BYTES) * coefficient;
        }
        LONGS.set(target, offset, SubpelSums.pixels(even, false) | (SubpelSums.pixels(odd, false) << 8));
    }

}
