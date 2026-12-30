package de.keksuccino.persephone.media.video.decoder.pixel;

import static de.keksuccino.persephone.media.util.ByteAccess.LONGS;
import static de.keksuccino.persephone.media.util.ByteAccess.SHORTS;

/**
 * Helpers for pixels with 10 to 12 bits, which have two bytes in the memory, see {@link de.keksuccino.persephone.media.video.decoder.frame.PixelFormat}. Four of them fit into one {@code long}, and most
 * kernels calculate with all four at once. All offsets, strides and steps count bytes.<br><br>
 *
 * The four 16-bit parts of a {@code long} are called lanes. The first pixel is always in the lowest one. That's the left one of a row and the top one of a column. So nothing needs shuffling, not like
 * the {@link IntraLanes} for pixels with one byte.<br>
 * Sums and products of lanes may have negative parts in between, as long as every lane of the end result is between 0 and 65535. Many calculations add a bias to all lanes for that, mostly
 * {@link #TOP_BITS}.
 */
public final class ShortLanes {

    /** Multiply with it to copy a number into all four lanes. */
    public static final long LANES = 0x0001000100010001L;
    /** Mask for the lanes 0 and 2. */
    public static final long EVEN_LANES = 0x0000FFFF0000FFFFL;
    /** The highest bit of every lane. As a bias, it's 32768. No pixel uses this bit. */
    public static final long TOP_BITS = 0x8000 * LANES;

    private ShortLanes() {
    }

    /** Reads one pixel. */
    public static int getPixel(byte[] pixels, int offset) {
        return (short) SHORTS.get(pixels, offset);
    }

    /** Writes one pixel. */
    public static void setPixel(byte[] pixels, int offset, int value) {
        SHORTS.set(pixels, offset, (short) value);
    }

    /** Reads four pixels of a row. */
    public static long getRow(byte[] pixels, int offset) {
        return (long) LONGS.get(pixels, offset);
    }

    /** Writes four pixels of a row. */
    public static void setRow(byte[] pixels, int offset, long lanes) {
        LONGS.set(pixels, offset, lanes);
    }

    /** Reads four pixels of a column. */
    public static long getColumn(byte[] pixels, int offset, int stride) {
        int offset2 = offset + (stride << 1);
        return getPixel(pixels, offset) | ((long) getPixel(pixels, offset + stride) << 16) | ((long) getPixel(pixels, offset2) << 32) | ((long) getPixel(pixels, offset2 + stride) << 48);
    }

    /**
     * Writes four columns with four pixels each.
     */
    public static void setColumns(byte[] pixels, int offset, int stride, long column0, long column1, long column2, long column3) {
        long even01 = (column0 & EVEN_LANES) | ((column1 & EVEN_LANES) << 16);
        long odd01 = ((column0 >>> 16) & EVEN_LANES) | (column1 & ~EVEN_LANES);
        long even23 = (column2 & EVEN_LANES) | ((column3 & EVEN_LANES) << 16);
        long odd23 = ((column2 >>> 16) & EVEN_LANES) | (column3 & ~EVEN_LANES);
        setRow(pixels, offset, (even01 & 0xFFFFFFFFL) | (even23 << 32));
        setRow(pixels, offset + stride, (odd01 & 0xFFFFFFFFL) | (odd23 << 32));
        setRow(pixels, offset + (stride << 1), (even01 >>> 32) | (even23 & 0xFFFFFFFF00000000L));
        setRow(pixels, offset + (stride * 3), (odd01 >>> 32) | (odd23 & 0xFFFFFFFF00000000L));
    }

    /** Joins the lanes 0 and 2 of two longs. */
    public static long evenLanes(long first, long second) {
        first &= EVEN_LANES;
        second &= EVEN_LANES;
        return ((first | (first >>> 16)) & 0xFFFFFFFFL) | ((second | (second >>> 16)) << 32);
    }

    /**
     * 0x7FFF in every lane that has its top bit set, 0 in all others. That's all bits that a pixel can have. The top bits of the result are always 0.
     *
     * @param topBits Only the top bits of the lanes, so the result of an "and" with {@link #TOP_BITS}.
     */
    public static long mask(long topBits) {
        return topBits - (topBits >>> 15);
    }

    /**
     * Limits every lane to the range of a pixel. That's for values which nearly never need it: if all of them are pixels already, only the bias gets removed.
     *
     * @param biased The values plus {@link #TOP_BITS}. So everything from -32768 to 32767 is fine.
     * @param maximum The highest value of a pixel in every lane, it has to be one less than a power of two.
     */
    public static long clampRarely(long biased, long maximum) {
        long values = biased ^ TOP_BITS;
        return ((values & ~maximum) == 0L) ? values : clamp(biased, maximum);
    }

    /**
     * Limits every lane to the range of a pixel. The parameters are the same as the ones of {@link #clampRarely}.<br><br>
     *
     * The method must not have more than 35 bytes of bytecode. HotSpot doesn't inline larger ones if they nearly never run, and then the loops around it have to be ready for a method call in every round.
     */
    public static long clamp(long biased, long maximum) {
        // Only values from 0 on have the top bit. This removes the other ones, and the bias.
        biased &= mask(biased & TOP_BITS);
        // The sum reaches the top bit for everything above the maximum. Those lanes get all bits set.
        return (biased | mask((biased + ((TOP_BITS - LANES) - maximum)) & TOP_BITS)) & maximum;
    }

}
