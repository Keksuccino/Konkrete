package de.keksuccino.persephone.media.video.decoder.pixel;

import static de.keksuccino.persephone.media.util.ByteAccess.INTS;
import static de.keksuccino.persephone.media.util.ByteAccess.LONGS;

/**
 * Helpers that work on several pixels at once, packed into one {@code long}. Most of them are for intra prediction.<br>
 * The first pixel is always in the lowest bits. That's the left one of a row and the top one of a column.<br>
 * "Lanes" are the four 16-bit parts of a {@code long}. Eight pixels get split into the lanes of the even pixels (0, 2, 4 and 6) and the lanes of the odd ones (1, 3, 5 and 7), because that needs no
 * shuffling. Sums and products of lanes may have negative parts in between, as long as every lane of the end result is between 0 and 65535.
 */
public final class IntraLanes {

    /** Mask for the pixels 0, 2, 4 and 6 of eight pixels. */
    public static final long EVEN = 0x00FF00FF00FF00FFL;
    /** Mask for the pixels 1, 3, 5 and 7 of eight pixels. */
    public static final long ODD = 0xFF00FF00FF00FF00L;
    /** Multiply with it to copy a number into all four lanes. */
    public static final long LANES = 0x0001000100010001L;
    /** Multiply with it to copy a pixel into all eight pixels. */
    public static final long PIXELS = 0x0101010101010101L;
    /** The lower 7 bits of eight pixels. */
    private static final long LOW_BITS = 0x7F7F7F7F7F7F7F7FL;
    /** Mask for the lanes 0 and 2. */
    public static final long EVEN_LANES = 0x0000FFFF0000FFFFL;

    private IntraLanes() {
    }

    public static long getLong(byte[] pixels, int offset) {
        return (long) LONGS.get(pixels, offset);
    }

    public static void setLong(byte[] pixels, int offset, long value) {
        LONGS.set(pixels, offset, value);
    }

    public static int getInt(byte[] pixels, int offset) {
        return (int) INTS.get(pixels, offset);
    }

    public static void setInt(byte[] pixels, int offset, int value) {
        INTS.set(pixels, offset, value);
    }

    /**
     * Reads four pixels of a column, the top one into the lowest bits.
     */
    public static int getColumn4(byte[] pixels, int offset, int stride) {
        int offset2 = offset + (stride << 1);
        return (pixels[offset] & 255) | ((pixels[offset + stride] & 255) << 8) | ((pixels[offset2] & 255) << 16) | (pixels[offset2 + stride] << 24);
    }

    /**
     * Reads eight pixels of a column, the top one into the lowest bits.
     */
    public static long getColumn8(byte[] pixels, int offset, int stride) {
        return (getColumn4(pixels, offset, stride) & 0xFFFFFFFFL) | ((long) getColumn4(pixels, offset + (stride << 2), stride) << 32);
    }

    /**
     * Puts four pixels into the four lanes, in their normal order. So the first pixel is in the lowest lane.
     */
    public static long spread(int pixels) {
        long lanes = pixels & 0xFFFFFFFFL;
        lanes = (lanes | (lanes << 16)) & EVEN_LANES;
        return (lanes | (lanes << 8)) & EVEN;
    }

    /**
     * The opposite of {@link #spread(int)}. The lanes have to be between 0 and 255.
     */
    public static int pack(long lanes) {
        lanes = (lanes | (lanes >>> 8)) & EVEN_LANES;
        return (int) (lanes | (lanes >>> 16));
    }

    /**
     * Puts four pixels into the four lanes, in the order 0, 2, 1, 3. That's cheaper than the normal order.
     */
    public static long spreadSwapped(int pixels) {
        return (pixels & 0x00FF00FFL) | ((long) ((pixels >>> 8) & 0x00FF00FF) << 32);
    }

    /**
     * The opposite of {@link #spreadSwapped(int)}. The lanes have to be between 0 and 255.
     */
    public static int packSwapped(long lanes) {
        return (int) (lanes | (lanes >>> 24));
    }

    /**
     * (a + b + 1) >> 1 for eight pixels.
     */
    public static long average2(long a, long b) {
        return (a | b) - (((a ^ b) >>> 1) & LOW_BITS);
    }

    /**
     * (a + 2 * b + c + 2) >> 2 for eight pixels. It's the same as the average of b and the average of the other two, as long as only the last one gets rounded up.
     */
    public static long average3(long a, long b, long c) {
        return average2((a & c) + (((a ^ c) >>> 1) & LOW_BITS), b);
    }

    /**
     * Clamps the lanes to 0..255. They have to contain the values plus 256, and the values have to be between -256 and 511.
     */
    public static long clamp(long lanes) {
        // Bit 8 is set for values from 0 to 255, bit 9 for larger ones
        return (lanes & (((lanes >>> 8) & LANES) * 255L)) | (((lanes >>> 9) & LANES) * 255L);
    }

}
