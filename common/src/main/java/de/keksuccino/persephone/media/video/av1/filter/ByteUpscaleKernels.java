package de.keksuccino.persephone.media.video.av1.filter;

import java.util.Arrays;

import static de.keksuccino.persephone.media.util.ByteAccess.LONGS;

/**
 * The kernels for 8-bit video, with one byte per pixel.
 */
final class ByteUpscaleKernels implements UpscaleKernels {

    private static final long EVEN_BYTES = 0x00FF00FF00FF00FFL;
    /** Unused bytes in front of and behind the scratch row, filled with copies of its first and last pixel. The filter reads up to 4 pixels before and 11 after a row. */
    private static final int PADDING = 16;

    /**
     * The taps 6, 4, 2, 0 and 7, 5, 3, 1 of every filter, from the lowest to the highest 16 bits of a {@code long}. A single multiplication of four pixels (in 16-bit lanes
     * too, but in ascending order) with four taps adds up all four products in the highest 16 bits, exactly like long multiplication on paper does.
     */
    private static final long[] EVEN_TAPS = new long[UpscaleFilters.COUNT];
    private static final long[] ODD_TAPS = new long[UpscaleFilters.COUNT];
    /**
     * Gets added to the products. It keeps the three lower lanes from becoming negative, because they would borrow from the highest one then. The highest lane has the
     * rounding (64) on top of an offset of 128 for the final pixel.
     */
    private static final long ROUNDING = 0x4040400040004000L;

    static {
        for (int filter = 0; filter < UpscaleFilters.COUNT; filter++) {
            for (int tap = 0; tap < 8; tap++) {
                long[] taps = ((tap & 1) == 0) ? EVEN_TAPS : ODD_TAPS;
                taps[filter] += (long) UpscaleFilters.TAPS[(filter * 8) + tap] << (48 - (16 * (tap >> 1)));
            }
        }
    }

    private byte[] scratch = new byte[0];

    @Override
    public void upscale(byte[] source, int offset, int stride, byte[] target, int targetOffset, int targetStride, int rows, int width, int targetWidth, int position, int step) {
        if (this.scratch.length < (width + (2 * PADDING))) this.scratch = new byte[width + (2 * PADDING)];
        byte[] row = this.scratch;
        for (int y = 0; y < rows; y++) {
            System.arraycopy(source, offset + (y * stride), row, PADDING, width);
            Arrays.fill(row, 0, PADDING, row[PADDING]);
            Arrays.fill(row, PADDING + width, (2 * PADDING) + width, row[PADDING + width - 1]);
            filter(row, target, targetOffset + (y * targetStride), targetWidth, position, step);
        }
    }

    private static void filter(byte[] row, byte[] target, int targetOffset, int width, int position, int step) {
        // The first tap belongs to the fourth pixel to the left
        int offset = PADDING - 4;
        for (int x = 0; x < width; x++, position += step) {
            long pixels = (long) LONGS.get(row, offset + (position >> 14));
            int filter = (position >> 8) & 63;
            long sum = ((pixels & EVEN_BYTES) * EVEN_TAPS[filter]) + (((pixels >>> 8) & EVEN_BYTES) * ODD_TAPS[filter]) + ROUNDING;
            int value = (int) (sum >>> 55) - 128;
            if ((value & ~255) != 0) value = (value < 0) ? 0 : 255;
            target[targetOffset + x] = (byte) value;
        }
    }

}
