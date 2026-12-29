package de.keksuccino.persephone.media.video.vpx;

import de.keksuccino.persephone.media.video.decoder.pixel.IntraLanes;
import static de.keksuccino.persephone.media.video.decoder.pixel.ByteAccess.LONGS;

/**
 * Turns the sums of filtered pixels into finished pixels, for {@link SubpelRowFilter} and {@link SubpelLaneFilter}.<br><br>
 *
 * The filters keep four sums in the 16-bit lanes of a long. 8 pixels are two longs: one has the even pixels 0, 2, 4, 6 and the other one the odd pixels 1, 3, 5, 7. That's how the bytes of a
 * loaded long split without any shuffling. A sum is the 8 pixels multiplied with their coefficients plus {@link #ROUNDING}. The negative coefficients of a filter add up to at least -54 and the
 * positive ones to at most 182, so a sum is between -13706 and 46474. It fits into 16 bits, but only with the right bias.<br><br>
 *
 * All sums are linear. So it doesn't matter if a product or an intermediate sum of a lane is negative or too large and takes something from the lane above it. Only the final sums have to fit.
 */
final class SubpelSums {

    /** The lower byte of every lane. */
    static final long BYTES = 0x00FF00FF00FF00FFL;
    private static final long ONES = 0x0001000100010001L;
    /** Every filter ends with Round2( , 7 ). */
    static final long ROUNDING = 64 * ONES;
    private static final long TOP_BITS = 0x8000 * ONES;
    /** Makes all sums positive: they are between 2678 and 62858 with it. */
    private static final long BIAS = 0x4000 * ONES;

    private SubpelSums() {
    }

    /**
     * If the pixels of all sums are 0 to 255, so they don't need clipping. Those sums are 0 to 32767, and all others have their top bit set. A negative one also changes the lane
     * above it, but the lowest one of them always gets found.
     */
    static boolean isInside(long even, long odd) {
        return ((even | odd) & TOP_BITS) == 0L;
    }

    /**
     * Rounds the sums down to pixels and clips them to 0 to 255.<br><br>
     *
     * The clipping has to stay in here instead of in a method of its own. It's rare, so the JIT compiler wouldn't inline that method, and then the loops of all filters would save their registers for
     * the case that it gets called.
     *
     * @param inside If all of the sums are {@link #isInside(long, long)}.
     */
    static long pixels(long sums, boolean inside) {
        if (inside) return (sums >>> 7) & BYTES;
        sums += BIAS;
        // The two highest bits are 0 for negative pixels, 1 or 2 for the ones from 0 to 255, and 3 for larger ones
        long positive = ((sums | (sums << 1)) >>> 15) & ONES;
        long large = ((sums & (sums << 1)) >>> 15) & ONES;
        // The bias is 128 after the shift, and pixels from 128 to 383 become 0 to 255 if their bit 7 gets inverted
        return (((sums >>> 7) ^ (128 * ONES)) | (large * 255)) & (positive * 255);
    }

    /**
     * Writes 8 pixels.
     *
     * @param average If the target gets the average of its old pixels and the new ones, rounded up.
     */
    static void write(long pixels, byte[] target, int offset, boolean average) {
        LONGS.set(target, offset, average ? IntraLanes.average2((long) LONGS.get(target, offset), pixels) : pixels);
    }

}
