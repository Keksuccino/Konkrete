package de.keksuccino.persephone.media.video.opus.celt;

/**
 * The bands of the spectrum (RFC 6716, table 55). A frame with 120 samples has 100 coded bins. Longer frames have up to 8 times more, so every band is wider by the same factor. That factor is always
 * given as its logarithm to the base of 2, the size shift, which is called LM in the specification.
 */
final class Bands {

    static final int COUNT = 21;
    static final int MAX_SIZE_SHIFT = 3;
    /** Length of the shortest frames, of the short blocks in transient frames, and of the overlap between two blocks. */
    static final int SHORT_BLOCK = 120;
    static final int MAX_FRAME = SHORT_BLOCK << MAX_SIZE_SHIFT;
    /** The first bin of every band and the end of the last one, in frames with 120 samples. */
    static final int[] EDGES = {0, 1, 2, 3, 4, 5, 6, 7, 8, 10, 12, 14, 16, 20, 24, 28, 34, 40, 48, 60, 78, 100};
    /** Eighths of bits in a bit. The bit allocation calculates with them. */
    static final int BIT_FRACTIONS = 8;
    private static final double[] EIGHTH_POWERS = new double[BIT_FRACTIONS];

    static {
        for (int i = 0; i < EIGHTH_POWERS.length; i++) EIGHTH_POWERS[i] = Math.pow(2.0D, i / (double) BIT_FRACTIONS);
    }

    private Bands() {
    }

    /**
     * How many bits are necessary for one of so many different values, in eighths of a bit. This has to be the same in all encoders and decoders, so the rounding is a part of the format: first, everything
     * below the upper 16 bits gets rounded up, and then the logarithm.
     *
     * @param values At least 1.
     */
    static int logarithm(long values) {
        int shift = Math.max(48 - Long.numberOfLeadingZeros(values), 0);
        long mantissa = (values + (1L << shift) - 1L) >> shift;
        int bits = 63 - Long.numberOfLeadingZeros(mantissa);
        double fraction = mantissa / (double) (1L << bits);
        int eighths = 0;
        while ((eighths < BIT_FRACTIONS) && (EIGHTH_POWERS[eighths] < fraction)) eighths++;
        return ((shift + bits) * BIT_FRACTIONS) + eighths;
    }

}
