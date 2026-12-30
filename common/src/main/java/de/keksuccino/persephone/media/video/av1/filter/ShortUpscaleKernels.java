package de.keksuccino.persephone.media.video.av1.filter;

import static de.keksuccino.persephone.media.util.ByteAccess.LONGS;
import static de.keksuccino.persephone.media.util.ByteAccess.SHORTS;

/**
 * The kernels for video with 10 and 12 bits, with two bytes per pixel. A long has 4 neighbor pixels.
 */
final class ShortUpscaleKernels implements UpscaleKernels {

    /** The first and the third of 4 pixels, in two lanes with 32 bits. */
    private static final long EVEN_PIXELS = 0x0000FFFF0000FFFFL;
    /** Unused pixels in front of and behind the scratch row, filled with copies of its first and last pixel. */
    private static final int PADDING = 16;

    /**
     * 4 longs per filter with two taps each, the first one in the higher 32 bits: 0 and 2, 1 and 3, 4 and 6, 5 and 7. The pixels have the opposite order. So multiplying two pixels with their two taps adds up both
     * products in the higher 32 bits, exactly like long multiplication on paper does.
     */
    private static final long[] TAPS = new long[4 * UpscaleFilters.COUNT];
    /**
     * Gets added to the products. The lower 32 bits have a product of the wrong pixels, which can be negative and would borrow from the higher ones then. It's always far below 2^31. The higher ones get the
     * rounding (64).
     */
    private static final long ROUNDING = (64L << 32) + (1L << 31);

    static {
        for (int filter = 0; filter < UpscaleFilters.COUNT; filter++) {
            for (int i = 0; i < 4; i++) {
                int tap = (filter * 8) + ((i >> 1) * 4) + (i & 1);
                TAPS[(filter * 4) + i] = ((long) UpscaleFilters.TAPS[tap] << 32) + UpscaleFilters.TAPS[tap + 2];
            }
        }
    }

    /** The largest value of a pixel. */
    private final int maxValue;
    private byte[] scratch = new byte[0];

    /**
     * @param bitDepth Bits per pixel, 10 or 12.
     */
    ShortUpscaleKernels(int bitDepth) {
        this.maxValue = (1 << bitDepth) - 1;
    }

    @Override
    public void upscale(byte[] source, int offset, int stride, byte[] target, int targetOffset, int targetStride, int rows, int width, int targetWidth, int position, int step) {
        int end = 2 * (PADDING + width);
        if (this.scratch.length < (end + (2 * PADDING))) this.scratch = new byte[end + (2 * PADDING)];
        byte[] row = this.scratch;
        for (int y = 0; y < rows; y++) {
            System.arraycopy(source, offset + (y * stride), row, 2 * PADDING, 2 * width);
            fill(row, 0, (short) SHORTS.get(row, 2 * PADDING));
            fill(row, end, (short) SHORTS.get(row, end - 2));
            filter(row, target, targetOffset + (y * targetStride), targetWidth, position, step, this.maxValue);
        }
    }

    /** Sets {@link #PADDING} pixels to the same value. */
    private static void fill(byte[] row, int offset, short pixel) {
        for (int i = 0; i < PADDING; i++) {
            SHORTS.set(row, offset + (2 * i), pixel);
        }
    }

    private static void filter(byte[] row, byte[] target, int targetOffset, int width, int position, int step, int maxValue) {
        // The first tap belongs to the fourth pixel to the left
        int offset = 2 * (PADDING - 4);
        for (int x = 0; x < width; x++, position += step) {
            int first = offset + (2 * (position >> 14));
            long left = (long) LONGS.get(row, first);
            long right = (long) LONGS.get(row, first + 8);
            int filter = ((position >> 8) & 63) << 2;
            long sum = ((left & EVEN_PIXELS) * TAPS[filter]) + (((left >>> 16) & EVEN_PIXELS) * TAPS[filter + 1]);
            sum += ((right & EVEN_PIXELS) * TAPS[filter + 2]) + (((right >>> 16) & EVEN_PIXELS) * TAPS[filter + 3]) + ROUNDING;
            int value = (int) (sum >> 39);
            if ((value & ~maxValue) != 0) value = (value < 0) ? 0 : maxValue;
            SHORTS.set(target, targetOffset + (2 * x), (short) value);
        }
    }

}
