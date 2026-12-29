package de.keksuccino.persephone.media.video.decoder.pixel;

/**
 * The inverse transforms calculate two rows or two columns at once, by keeping two 32-bit values in one long: {@code (high << 32) + low}. Both values are signed, so a
 * negative low value borrows from the high one. That's what makes it work: adding, subtracting and multiplying with constants are linear, so doing them with the whole
 * long gives exactly the result of doing them with both values, as long as each result fits into 32 bits.<br><br>
 *
 * The 1D transforms read and write arrays of such longs. Value {@code n} of a transform is at {@code offset + 4 * n}, because four transforms are stored interleaved.
 */
public final class Lanes {

    /** Multiply with it to copy a number into both values. */
    public static final long ONE = 0x0000000100000001L;
    /** Added to both values before something separates them, so that none of them is negative anymore. */
    public static final long BIAS = 0x80000000L * ONE;

    /**
     * Where the transforms expect their inputs. Input {@code n} of a transform with {@code 1 << sizeLog2} inputs has to be at {@code INPUT_POSITIONS[sizeLog2][n]} in the array, for sizes from 4 to
     * 64. That's the position for the first of the four interleaved transforms, and the other ones follow directly behind it. So nobody has to multiply it with 4 again.<br>
     * Up to a size of 16, the inputs are in their normal order. DCT32 and DCT64 want the even inputs first.
     */
    public static final int[][] INPUT_POSITIONS = new int[7][];

    static {
        for (int sizeLog2 = 2; sizeLog2 <= 6; sizeLog2++) {
            INPUT_POSITIONS[sizeLog2] = new int[1 << sizeLog2];
            for (int n = 0; n < (1 << sizeLog2); n++) INPUT_POSITIONS[sizeLog2][n] = inputPosition(sizeLog2, n) * 4;
        }
    }

    private Lanes() {
    }

    /**
     * Where the transforms expect their input {@code n}. DCT32 and DCT64 want the even inputs first and then the odd ones, because their even half is a DCT of half the
     * size. All smaller transforms use the normal order.
     */
    private static int inputPosition(int sizeLog2, int n) {
        if (sizeLog2 <= 4) return n;
        return ((n & 1) == 0) ? inputPosition(sizeLog2 - 1, n >> 1) : ((1 << (sizeLog2 - 1)) + (n >> 1));
    }

    /**
     * Round2(value, 12) of both values, for the constants of AV1. The bias makes both of them positive, so the bits that the shift moves from the high to the low value can just get masked out.
     */
    public static long round(long lanes) {
        return (((lanes + (BIAS + (2048 * ONE))) >>> 12) & (0xFFFFFL * ONE)) - (BIAS >>> 12);
    }

    /**
     * Round2(value, 14) of both values, for the constants of VP9.
     */
    public static long round14(long lanes) {
        return (((lanes + (BIAS + (8192 * ONE))) >>> 14) & (0x3FFFFL * ONE)) - (BIAS >>> 14);
    }

}
