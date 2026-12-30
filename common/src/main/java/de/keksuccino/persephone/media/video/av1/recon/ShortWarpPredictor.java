package de.keksuccino.persephone.media.video.av1.recon;

import static de.keksuccino.persephone.media.util.ByteAccess.INTS;
import static de.keksuccino.persephone.media.util.ByteAccess.LONGS;
import static de.keksuccino.persephone.media.util.ByteAccess.SHORTS;

/**
 * The block warp process (section 7.11.3.5 of the specification) for 10 and 12 bits: predicts areas of 8x8 pixels with a {@link WarpModel}. Every pixel has its own filters. One object per thread, because it has
 * scratch memory.<br><br>
 *
 * Both filters calculate two of the eight products with every multiplication: two values in the 32-bit halves of a long, times a pair of coefficients in the opposite halves. The sum of both products is in the
 * upper half of the result. A negative sum in the lower half would take 1 from the upper one, so there is always a bias that prevents it.<br><br>
 *
 * The loops are small on purpose: 4 columns at once for the horizontal filter, and only one for the vertical filter. With all 8 columns of a row in one loop, the JIT compiler runs out of registers, and the
 * filters need 25% more time.
 */
final class ShortWarpPredictor {

    /** Rounds a position to one of the 64 filters per pixel. The first 64 filters are for positions before the pixel. */
    private static final int FRACTION_BIAS = 512 + (64 << 10);
    /** The lowest sum of a lower half is -147420 for the horizontal filter and -590406 for the vertical one. */
    private static final long LOW_BIAS = 1L << 30;
    /** Makes the results of the horizontal filter positive, the lowest one is -6015. The vertical filter multiplies it with 128. */
    private static final int ROW_BIAS = 8192;
    /** Predictions are the sum of the vertical filter divided by 128 (InterRound1 of the specification for compound blocks). */
    private static final int COLUMN_SHIFT = 7;
    /** Distance between two columns in {@link #rows}, in bytes. A column has 15 ints. */
    private static final int COLUMN = 16 * 4;

    private final int bitDepth;
    /** InterRound0 of the specification. */
    private final int rowShift;
    /** The output of the horizontal filter, column by column with one int per pixel. So a long has the results of two rows, which is what the vertical filter needs. */
    private final byte[] rows = new byte[8 * COLUMN];
    /** The output of the vertical filter: predictions with 16 bits per pixel, row by row. */
    private final byte[] area = new byte[8 * 16];

    ShortWarpPredictor(int bitDepth) {
        this.bitDepth = bitDepth;
        this.rowShift = (bitDepth == 12) ? 5 : 3;
    }

    /**
     * Predicts one area, either as finished pixels (if {@code target} isn't NULL) or as predictions. {@link InterKernels#warped} explains the parameters.
     *
     * @param lane Index of the first long of the area in {@code lanes}. The next 4 pixels of the row are {@code stripStep} longs behind it, and the next row {@code rowStep} longs.
     */
    void predict(WarpModel model, byte[] source, int position, int stride, int fractionX, int fractionY, int height, byte[] target, int offset, int targetStride, long[] lanes, int lane, int stripStep, int rowStep) {
        int shift = 32 + this.rowShift;
        long bias = (((long) ROW_BIAS << this.rowShift) << 32) + (1L << (shift - 1)) + LOW_BIAS;
        for (int x = 0; x < 8; x += 4) {
            filterRows(source, position + (2 * x), stride, height + 7, fractionX + FRACTION_BIAS + (x * model.alpha), model.alpha, model.beta, bias, shift, this.rows, x * COLUMN);
        }
        // Pixels get rounded only once, so they need the rounding of their own shift right here
        int predictionShift = ShortPixelLanes.predictionShift(this.bitDepth);
        int rounding = (target == null) ? (1 << (COLUMN_SHIFT - 1)) : (1 << (COLUMN_SHIFT + predictionShift - 1));
        bias = ((long) (rounding + ((ShortPixelLanes.PREDICTION_BIAS - ROW_BIAS) << COLUMN_SHIFT)) << 32) + LOW_BIAS;
        for (int x = 0; x < 8; x++) {
            filterColumn(this.rows, x * COLUMN, height, fractionY + FRACTION_BIAS + (x * model.gamma), model.delta, bias, this.area, 2 * x);
        }
        if (target != null) {
            this.writePixels(height, target, offset, targetStride, predictionShift);
        } else {
            this.writePredictions(height, lanes, lane, stripStep, rowStep);
        }
    }

    /**
     * Applies the horizontal filters to 4 columns.
     *
     * @param fraction Position of the first pixel between two pixels plus {@link #FRACTION_BIAS}, in units of 1/65536 pixels.
     * @param stepX Gets added to the position for every column.
     * @param stepY Gets added to the position for every row.
     * @param shift Moves the results from the upper half of the sums to the lowest bits.
     * @param column Index of the first byte of the first column in {@code rows}.
     */
    private static void filterRows(byte[] source, int position, int stride, int height, int fraction, int stepX, int stepY, long bias, int shift, byte[] rows, int column) {
        for (int y = 0; y < height; y++) {
            // Two pixels each: the ones at x and x + 2. The results share most of them.
            long x0 = pixels(source, position);
            long x1 = pixels(source, position + 2);
            long x2 = pixels(source, position + 4);
            long x3 = pixels(source, position + 6);
            long x4 = pixels(source, position + 8);
            long x5 = pixels(source, position + 10);
            long x6 = pixels(source, position + 12);
            long x7 = pixels(source, position + 14);
            long x8 = pixels(source, position + 16);
            int row = column + (4 * y);
            INTS.set(rows, row, (int) ((filterRow(x0, x1, x4, x5, fraction) + bias) >>> shift));
            INTS.set(rows, row + COLUMN, (int) ((filterRow(x1, x2, x5, x6, fraction + stepX) + bias) >>> shift));
            INTS.set(rows, row + (2 * COLUMN), (int) ((filterRow(x2, x3, x6, x7, fraction + (2 * stepX)) + bias) >>> shift));
            INTS.set(rows, row + (3 * COLUMN), (int) ((filterRow(x3, x4, x7, x8, fraction + (3 * stepX)) + bias) >>> shift));
            fraction += stepY;
            position += stride;
        }
    }

    private static long pixels(byte[] source, int position) {
        return (long) LONGS.get(source, position) & PixelLanes.HALVES;
    }

    /**
     * The sum of the horizontal filter for one pixel in the upper half. The parameters are the pixels 0 and 2, 1 and 3, 4 and 6, and 5 and 7.
     */
    private static long filterRow(long pixels02, long pixels13, long pixels46, long pixels57, int fraction) {
        int filter = (fraction >> 8) & 1020;
        long[] pairs = PackedFilters.WARP_ROW_PAIRS;
        return (pixels02 * pairs[filter]) + (pixels13 * pairs[filter + 1]) + (pixels46 * pairs[filter + 2]) + (pixels57 * pairs[filter + 3]);
    }

    /**
     * Applies the vertical filters to one column.
     *
     * @param column Index of the first byte of the column in {@code rows}.
     * @param step Gets added to the position for every row.
     * @param offset Index of the first byte of the column in {@code area}.
     */
    private static void filterColumn(byte[] rows, int column, int height, int fraction, int step, long bias, byte[] area, int offset) {
        long[] pairs = PackedFilters.WARP_COLUMN_PAIRS;
        for (int y = 0; y < height; y++) {
            int filter = (fraction >> 8) & 1020;
            int row = column + (4 * y);
            long sum = ((long) LONGS.get(rows, row) * pairs[filter]) + ((long) LONGS.get(rows, row + 8) * pairs[filter + 1]) + ((long) LONGS.get(rows, row + 16) * pairs[filter + 2]) + ((long) LONGS.get(rows, row + 24) * pairs[filter + 3]);
            SHORTS.set(area, offset + (16 * y), (short) ((sum + bias) >>> (32 + COLUMN_SHIFT)));
            fraction += step;
        }
    }

    private void writePixels(int height, byte[] target, int offset, int stride, int shift) {
        byte[] area = this.area;
        for (int y = 0; y < height; y++) {
            ShortPixelLanes.store(target, offset, (long) LONGS.get(area, 16 * y) - ShortPixelLanes.PREDICTION_BIASES, this.bitDepth, shift);
            ShortPixelLanes.store(target, offset + 8, (long) LONGS.get(area, (16 * y) + 8) - ShortPixelLanes.PREDICTION_BIASES, this.bitDepth, shift);
            offset += stride;
        }
    }

    private void writePredictions(int height, long[] lanes, int lane, int stripStep, int rowStep) {
        byte[] area = this.area;
        for (int y = 0; y < height; y++) {
            lanes[lane] = (long) LONGS.get(area, 16 * y);
            lanes[lane + stripStep] = (long) LONGS.get(area, (16 * y) + 8);
            lane += rowStep;
        }
    }

}
