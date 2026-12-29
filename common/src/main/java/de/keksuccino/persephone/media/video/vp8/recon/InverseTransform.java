package de.keksuccino.persephone.media.video.vp8.recon;

import de.keksuccino.persephone.media.video.decoder.pixel.Lanes;
import de.keksuccino.persephone.media.video.decoder.pixel.ResidualLanes;
import static de.keksuccino.persephone.media.util.ByteAccess.INTS;

/**
 * The inverse DCT of 4x4 blocks (section 14.4 of RFC 6386). It calculates two columns or two rows at once, with two 32-bit values per long, see {@link Lanes}.
 */
final class InverseTransform {

    /** The coefficients for {@link #add} have to be from {@code -LIMIT} to {@code LIMIT - 1}. Then no result needs more than 16 bits. */
    static final int LIMIT = 2048;

    // sqrt(2) * sin(pi / 8) and sqrt(2) * cos(pi / 8) - 1 with 16 bits behind the decimal point
    private static final int SIN = 35468;
    private static final int COS_MINUS_1 = 20091;

    /** The lower half of both values. */
    private static final long LOW_HALVES = 0xFFFFL * Lanes.ONE;
    /** What two results of {@link #multiply} have too much. */
    private static final long TWO_BIASES = 2 * 0x8000 * Lanes.ONE;

    /** The number of bits behind the decimal point of the results. */
    private static final int SHIFT = 3;

    private InverseTransform() {
    }

    /**
     * Transforms a block and adds it to the prediction. Only for coefficients from {@code -LIMIT} to {@code LIMIT - 1}, see {@link #LIMIT}. Nothing checks that in here, larger ones just give wrong
     * pixels. They need {@link #addHuge}.
     *
     * @param coefficients Two values per long, see {@link Lanes}, and two longs per row: the first one has the columns 0 and 1, the second one 2 and 3. All of them are 0 afterwards.
     */
    static void add(long[] coefficients, byte[] pixels, int offset, int stride) {
        // Columns
        long in0 = coefficients[0];
        long in1 = coefficients[2];
        long in2 = coefficients[4];
        long in3 = coefficients[6];
        long a = in0 + in2;
        long b = in0 - in2;
        long c = multiply(in1, SIN) - multiply(in3, COS_MINUS_1) - in3;
        long d = multiply(in1, COS_MINUS_1) + multiply(in3, SIN) - TWO_BIASES + in1;
        long left0 = a + d;
        long left1 = b + c;
        long left2 = b - c;
        long left3 = a - d;
        in0 = coefficients[1];
        in1 = coefficients[3];
        in2 = coefficients[5];
        in3 = coefficients[7];
        a = in0 + in2;
        b = in0 - in2;
        c = multiply(in1, SIN) - multiply(in3, COS_MINUS_1) - in3;
        d = multiply(in1, COS_MINUS_1) + multiply(in3, SIN) - TWO_BIASES + in1;
        long right0 = a + d;
        long right1 = b + c;
        long right2 = b - c;
        long right3 = a - d;
        for (int i = 0; i < 8; i++) coefficients[i] = 0L;
        // Rows
        addRows(lows(left0, left1), highs(left0, left1), lows(right0, right1), highs(right0, right1), pixels, offset, stride);
        addRows(lows(left2, left3), highs(left2, left3), lows(right2, right3), highs(right2, right3), pixels, offset + (2 * stride), stride);
    }

    /**
     * (value * factor) >> 16 of both values, plus a bias of 0x8000 that keeps them positive.
     */
    private static long multiply(long lanes, int factor) {
        return (((lanes * factor) + Lanes.BIAS) >>> 16) & LOW_HALVES;
    }

    private static long lows(long first, long second) {
        return (int) first + (second << 32);
    }

    private static long highs(long first, long second) {
        // Subtracting the signed low value also gives back what it borrowed from the high one
        return ((first - (int) first) >> 32) + (second - (int) second);
    }

    /**
     * Transforms two rows and adds them to the prediction.
     */
    private static void addRows(long in0, long in1, long in2, long in3, byte[] pixels, int offset, int stride) {
        long a = in0 + in2;
        long b = in0 - in2;
        long c = multiply(in1, SIN) - multiply(in3, COS_MINUS_1) - in3;
        long d = multiply(in1, COS_MINUS_1) + multiply(in3, SIN) - TWO_BIASES + in1;
        // Four 16-bit values from here on: two of the first row and two of the second one
        long even = (a + d) + ((b - c) << 16);
        long odd = (b + c) + ((a - d) << 16);
        long source = ((int) INTS.get(pixels, offset) & 0xFFFFFFFFL) | ((long) (int) INTS.get(pixels, offset + stride) << 32);
        long evenSums = ResidualLanes.addEven(even, source, SHIFT);
        long oddSums = ResidualLanes.addOdd(odd, source, SHIFT);
        boolean clamped = ResidualLanes.isOutside(evenSums | oddSums, SHIFT);
        long result = clamped ? ResidualLanes.addClamped(even, odd, source, SHIFT) : ResidualLanes.pack(evenSums, oddSums, SHIFT);
        INTS.set(pixels, offset, (int) result);
        INTS.set(pixels, offset + stride, (int) (result >>> 32));
    }

    /**
     * Does the same as {@link #add} for all possible coefficients, which real videos don't have. The results of the columns can overflow, and the specification only keeps their lowest 16 bits.
     *
     * @param values The coefficients row by row. They get replaced.
     */
    static void addHuge(short[] values, byte[] pixels, int offset, int stride) {
        for (int i = 0; i < 4; i++) {
            int a = values[i] + values[i + 8];
            int b = values[i] - values[i + 8];
            int c = ((values[i + 4] * SIN) >> 16) - values[i + 12] - ((values[i + 12] * COS_MINUS_1) >> 16);
            int d = values[i + 4] + ((values[i + 4] * COS_MINUS_1) >> 16) + ((values[i + 12] * SIN) >> 16);
            values[i] = (short) (a + d);
            values[i + 4] = (short) (b + c);
            values[i + 8] = (short) (b - c);
            values[i + 12] = (short) (a - d);
        }
        for (int i = 0; i < 16; i += 4) {
            int a = values[i] + values[i + 2];
            int b = values[i] - values[i + 2];
            int c = ((values[i + 1] * SIN) >> 16) - values[i + 3] - ((values[i + 3] * COS_MINUS_1) >> 16);
            int d = values[i + 1] + ((values[i + 1] * COS_MINUS_1) >> 16) + ((values[i + 3] * SIN) >> 16);
            addPixel(a + d, pixels, offset);
            addPixel(b + c, pixels, offset + 1);
            addPixel(b - c, pixels, offset + 2);
            addPixel(a - d, pixels, offset + 3);
            offset += stride;
        }
    }

    private static void addPixel(int residual, byte[] pixels, int offset) {
        pixels[offset] = (byte) Math.max(0, Math.min(255, (pixels[offset] & 0xFF) + ((residual + (1 << (SHIFT - 1))) >> SHIFT)));
    }

}
