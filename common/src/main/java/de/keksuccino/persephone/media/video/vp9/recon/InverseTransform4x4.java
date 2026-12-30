package de.keksuccino.persephone.media.video.vp9.recon;

import de.keksuccino.persephone.media.video.decoder.pixel.Lanes;

/**
 * The inverse transforms of 4x4 blocks. They are so small that the calls and loops of the general code would take longer than the math, so this always transforms the whole block, no matter how
 * many coefficients it has. The values are in the format of {@link Lanes}.
 */
final class InverseTransform4x4 {

    private InverseTransform4x4() {
    }

    /**
     * Transforms a block.
     *
     * @param values The coefficients: long {@code 4 * n} has the rows 0 and 1 of column {@code n}, the long after it has the rows 2 and 3. Gets the result: long {@code 4 * n} has the columns 0 and 2 of row
     *               {@code n}, the long after it has the columns 1 and 3.
     */
    static void transform(long[] values, boolean adstRows, boolean adstColumns) {
        transform(adstRows, values, 0);
        transform(adstRows, values, 1);
        transpose(values);
        transform(adstColumns, values, 0);
        transform(adstColumns, values, 1);
    }

    /** Sets all values of a block to 0. */
    static void clear(long[] values) {
        for (int row = 0; row < 16; row += 4) {
            values[row] = 0L;
            values[row + 1] = 0L;
        }
    }

    /**
     * Changes the order for the column transforms: long {@code 4 * n} gets the columns 0 and 2 of row {@code n}, the long after it gets the columns 1 and 3.
     */
    private static void transpose(long[] values) {
        long a = values[1], b = values[4], c = values[5], d = values[9], e = values[12], f = values[13];
        transpose(values[0], values[8], values, 0);
        transpose(a, d, values, 8);
        transpose(b, e, values, 1);
        transpose(c, f, values, 9);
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

    private static void transform(boolean adst, long[] values, int first) {
        long t0 = values[first];
        long t1 = values[first + 4];
        long t2 = values[first + 8];
        long t3 = values[first + 12];
        if (adst) {
            long s0 = (t0 * 5283) + (t2 * 15212) + (t3 * 9929);
            long s1 = (t0 * 9929) - (t2 * 5283) - (t3 * 15212);
            long s3 = t1 * 13377;
            values[first] = Lanes.round14(s0 + s3);
            values[first + 4] = Lanes.round14(s1 + s3);
            values[first + 8] = Lanes.round14((t0 - t2 + t3) * 13377);
            values[first + 12] = Lanes.round14(s0 + s1 - s3);
        } else {
            long sum = Lanes.round14((t0 + t2) * 11585);
            long difference = Lanes.round14((t0 - t2) * 11585);
            long odd0 = Lanes.round14((t1 * 6270) - (t3 * 15137));
            long odd1 = Lanes.round14((t1 * 15137) + (t3 * 6270));
            values[first] = sum + odd1;
            values[first + 4] = difference + odd0;
            values[first + 8] = difference - odd0;
            values[first + 12] = sum - odd1;
        }
    }

}
