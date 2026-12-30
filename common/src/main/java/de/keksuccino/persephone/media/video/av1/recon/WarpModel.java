package de.keksuccino.persephone.media.video.av1.recon;

/**
 * Describes how a warped block moves, rotates, scales and shears: an affine motion model, and the two shears it gets split into (section 7.11.3.6 of the specification). Because of the
 * split, {@link InterKernels#warped} can use a horizontal and a vertical filter one after the other, instead of a much slower one for both directions at once.
 */
public final class WarpModel {

    /** DIV_LUT_BITS and DIV_LUT_PREC_BITS: the bits of the index and of the values of {@link #RECIPROCALS}. */
    private static final int DIV_LUT_BITS = 8;
    private static final int DIV_LUT_PRECISION_BITS = 14;
    /** Div_Lut: 2^22 / (256 + index). */
    private static final short[] RECIPROCALS = new short[257];

    /**
     * The model (warpParams). For a position {@code (x, y)} in the current frame, it gives the one in the reference frame. Both are in luma pixels, and the parameters have 16
     * fractional bits, so 65536 is 1:
     * <pre>
     * x in the reference frame = params[2] * x + params[3] * y + params[0]
     * y in the reference frame = params[4] * x + params[5] * y + params[1]
     * </pre>
     */
    final int[] params = new int[6];
    /** How much more than one pixel the horizontal filter moves from one column to the next, in 1/65536 pixels. */
    int alpha;
    /** How much the horizontal filter moves to the side from one row to the next, in 1/65536 pixels. */
    int beta;
    /** How much the vertical filter moves up or down from one column to the next, in 1/65536 pixels. */
    int gamma;
    /** How much more than one pixel the vertical filter moves from one row to the next, in 1/65536 pixels. */
    int delta;

    static {
        for (int i = 0; i < RECIPROCALS.length; i++) {
            RECIPROCALS[i] = (short) (((1 << 22) + ((256 + i) >> 1)) / (256 + i));
        }
    }

    /**
     * Sets the model to 6 parameters and splits it into its shears (the setup shear process). The third parameter has to be positive, which is always the case: it never differs by more
     * than 8192 from 65536, neither for global nor for local warps.
     *
     * @param source Has the parameters in the order of {@link #params}, starting at {@code offset}.
     * @return If the model can be used for prediction (warpValid). Otherwise, its shears are too large for the filters. The old model is gone in both cases.
     */
    public boolean set(int[] source, int offset) {
        int[] params = this.params;
        System.arraycopy(source, offset, params, 0, 6);
        int shift = divisorShift(params[2]);
        long factor = divisorFactor(params[2]);
        long v = ((long) params[4]) << 16;
        long w = ((long) params[3]) * params[4];
        this.alpha = reduce(params[2] - 65536L);
        this.beta = reduce(params[3]);
        this.gamma = reduce(roundSigned(v * factor, shift));
        this.delta = reduce(params[5] - roundSigned(w * factor, shift) - 65536L);
        return (((4 * Math.abs(this.alpha)) + (7 * Math.abs(this.beta))) < 65536) && (((4 * Math.abs(this.gamma)) + (4 * Math.abs(this.delta))) < 65536);
    }

    // The resolve divisor process (section 7.11.3.7): dividing by the divisor is multiplying with the factor and shifting right by the shift. The divisor has to be above 512, so there is
    // no code for what the specification does with smaller and negative ones.

    /**
     * The shift for replacing a division with a multiplication (the resolve divisor process, section 7.11.3.7 of the specification). {@code x / divisor} is about
     * {@code (x * divisorFactor(divisor)) >> divisorShift(divisor)}, and the caller has to take care of the rounding. The result is less exact than a real division, but it's the one
     * that the specification wants.
     *
     * @param divisor At least 512. There is no check for that, and smaller ones can give a wrong result.
     */
    public static int divisorShift(long divisor) {
        return 63 - Long.numberOfLeadingZeros(divisor) + DIV_LUT_PRECISION_BITS;
    }

    /**
     * The factor for replacing a division with a multiplication (the resolve divisor process, section 7.11.3.7 of the specification). {@link #divisorShift} explains how to use it.
     *
     * @param divisor At least 512. There is no check for that, and smaller ones can give a wrong result.
     */
    public static int divisorFactor(long divisor) {
        int bits = 63 - Long.numberOfLeadingZeros(divisor);
        long rest = divisor - (1L << bits);
        return RECIPROCALS[(int) ((rest + (1L << (bits - DIV_LUT_BITS - 1))) >> (bits - DIV_LUT_BITS))];
    }

    private static int reduce(long value) {
        return (int) (roundSigned(Math.max(-32768L, Math.min(32767L, value)), 6) << 6);
    }

    /**
     * Round2Signed of the specification: divides by {@code 1 << bits} and rounds, negative values in the same way as positive ones.
     */
    private static long roundSigned(long value, int bits) {
        long half = 1L << (bits - 1);
        return (value >= 0L) ? ((value + half) >> bits) : -((half - value) >> bits);
    }

}
