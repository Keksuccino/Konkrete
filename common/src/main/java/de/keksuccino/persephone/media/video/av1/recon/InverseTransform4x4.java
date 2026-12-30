package de.keksuccino.persephone.media.video.av1.recon;

import de.keksuccino.persephone.media.video.decoder.pixel.Lanes;

/**
 * The inverse transforms of 4x4 blocks. They are so small that the calls and loops of the general code would take longer than the math, so this always transforms the whole
 * block, no matter how many coefficients it has. The values are in the format of {@link Lanes}.
 */
final class InverseTransform4x4 {

    private InverseTransform4x4() {
    }

    /**
     * Transforms a block.
     *
     * @param coefficients Four longs per column. The first one has the rows 0 and 1, the second one the rows 2 and 3. They are zero afterwards.
     * @param residual Gets the result with four longs per row. Only the first two are used, see {@link InverseTransform#addColumns4}.
     */
    static void transform(long[] coefficients, long[] residual, int horizontal, int vertical, boolean flipColumns) {
        transform(horizontal, coefficients, 0);
        transform(horizontal, coefficients, 1);
        int flip = flipColumns ? 12 : 0;
        for (int pair = 0; pair < 2; pair++) {
            int left = (pair * 4) ^ flip;
            int right = left ^ 8;
            transpose(coefficients[left], coefficients[right], residual, pair);
            transpose(coefficients[left + 1], coefficients[right + 1], residual, 8 + pair);
        }
        for (int n = 0; n < 16; n += 4) {
            coefficients[n] = 0L;
            coefficients[n + 1] = 0L;
        }
        transform(vertical, residual, 0);
        transform(vertical, residual, 1);
    }

    /**
     * Turns two columns with two rows each into two rows with two columns each.
     */
    private static void transpose(long left, long right, long[] rows, int target) {
        // Subtracting the signed low value also gives back what it borrowed from the high one
        long leftLow = (int) left;
        long rightLow = (int) right;
        rows[target] = leftLow + (right << 32);
        rows[target + 4] = ((left - leftLow) >> 32) + (right - rightLow);
    }

    /** Transforms two rows or columns, whose values are 4 longs apart. */
    private static void transform(int kind, long[] lanes, int first) {
        int second = first + 4;
        int third = first + 8;
        int fourth = first + 12;
        long t0 = lanes[first];
        long t1 = lanes[second];
        long t2 = lanes[third];
        long t3 = lanes[fourth];
        if (kind == InverseTransform.DCT) {
            long sum = Lanes.round((t0 + t2) * 2896);
            long difference = Lanes.round((t0 - t2) * 2896);
            long odd0 = Lanes.round((t1 * 1567) - (t3 * 3784));
            long odd1 = Lanes.round((t1 * 3784) + (t3 * 1567));
            lanes[first] = sum + odd1;
            lanes[second] = difference + odd0;
            lanes[third] = difference - odd0;
            lanes[fourth] = sum - odd1;
        } else if (kind == InverseTransform.ADST) {
            long s0 = (t0 * 1321) + (t2 * 3803) + (t3 * 2482);
            long s1 = (t0 * 2482) - (t2 * 1321) - (t3 * 3803);
            long s3 = t1 * 3344;
            lanes[first] = Lanes.round(s0 + s3);
            lanes[second] = Lanes.round(s1 + s3);
            lanes[third] = Lanes.round((t0 - t2 + t3) * 3344);
            lanes[fourth] = Lanes.round(s0 + s1 - s3);
        } else {
            lanes[first] = Lanes.round(t0 * 5793);
            lanes[second] = Lanes.round(t1 * 5793);
            lanes[third] = Lanes.round(t2 * 5793);
            lanes[fourth] = Lanes.round(t3 * 5793);
        }
    }

}
