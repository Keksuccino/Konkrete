package de.keksuccino.persephone.media.video.av1.recon;

import de.keksuccino.persephone.media.video.decoder.pixel.ShortLanes;

import static de.keksuccino.persephone.media.util.ByteAccess.LONGS;

/**
 * Predicts blocks with 10 and 12 bits where every column and every row can have its own filter (section 7.11.3.4 of the specification). That's necessary for reference frames with another size than the current
 * frame. With steps of a whole pixel, it's also the filter for all other blocks with 12 bits: the faster ones only have enough space in their lanes for 10 bits. One object per thread, because it has scratch
 * memory.<br><br>
 *
 * A direction with steps of a whole pixel and no fraction has nothing to filter. It has to be left out, because the pixels around the block don't have to be there then.<br><br>
 *
 * All sums have 32 bits, so nothing in here gets close to a limit. See {@link ShortPixelLanes} for the format of the output.
 */
final class ShortScaledPredictor {

    private static final long HALVES = PixelLanes.HALVES;
    /** The lowest sum of a lower half is -57330. This prevents that it takes 1 from the upper half. */
    private static final long LOW_BIAS = 1L << 30;
    /** Makes the results of the horizontal filter positive, the lowest one is -7166. */
    private static final int ROW_BIAS = 8192;
    /** Predictions are the sum of the vertical filter with halved coefficients divided by 64 (InterRound1 of the specification for compound blocks). */
    private static final int COLUMN_SHIFT = 6;
    /** A step of one pixel. */
    static final int WHOLE_PIXEL = 1024;

    private final int bitDepth;
    /** InterRound0 of the specification, minus 1 for the halved coefficients. */
    private final int rowShift;
    /** The output of the horizontal filter for one strip, 4 values per long. References can have up to twice the size of the current frame. */
    private final long[] rows = new long[(2 * 128) + 8];
    // Where the filter of every column of the strip starts to read, in bytes, and where its coefficients are
    private final int[] columns = new int[4];
    private final int[] filters = new int[4];

    ShortScaledPredictor(int bitDepth) {
        this.bitDepth = bitDepth;
        this.rowShift = (bitDepth == 12) ? 4 : 2;
    }

    /**
     * Predicts a block, see {@link InterKernels#scaled}.
     */
    void predict(byte[] source, int position, int stride, int filterX, int fractionX, int stepX, int filterY, int fractionY, int stepY, int width, int height, byte[] target, int offset, int targetStride, long[] lanes) {
        boolean filteredX = (fractionX != 0) || (stepX != WHOLE_PIXEL);
        boolean filteredY = (fractionY != 0) || (stepY != WHOLE_PIXEL);
        int count = filteredY ? (((fractionY + (stepY * (height - 1))) >> 10) + 8) : height;
        if (filteredY) position -= 3 * stride;
        int stripStep = ShortPixelLanes.stripStep(width, height);
        int rowStep = ShortPixelLanes.rowStep(width, height);
        for (int column = 0; column < width; column += 4) {
            if (filteredX) {
                for (int x = 0; x < 4; x++) {
                    // Blocks with a width of 2 get the same pixel several times on the right, because the pixels behind the block don't have to be there
                    int sourceX = fractionX + (stepX * Math.min(column + x, width - 1));
                    this.columns[x] = 2 * (sourceX >> 10);
                    this.filters[x] = SubpelFilters.index(filterX, (sourceX >> 6) & 15) >> 1;
                }
                this.filterRows(source, position - 6, stride, count);
            } else {
                this.scaleRows(source, position + (2 * column), stride, count);
            }
            int stripOffset = offset + (2 * column);
            int lane = (column >> 2) * stripStep;
            if (filteredY) {
                this.filterColumns(filterY, fractionY, stepY, height, target, stripOffset, targetStride, lanes, lane, rowStep);
            } else {
                this.writeRows(height, target, stripOffset, targetStride, lanes, lane, rowStep);
            }
        }
    }

    private void filterRows(byte[] source, int position, int stride, int height) {
        int[] columns = this.columns;
        int[] filters = this.filters;
        long[] rows = this.rows;
        long[] pairs = PackedFilters.SUBPEL_ROW_PAIRS;
        int shift = 32 + this.rowShift;
        long bias = (((long) ROW_BIAS << this.rowShift) << 32) + (1L << (shift - 1)) + LOW_BIAS;
        for (int y = 0; y < height; y++) {
            long row = 0L;
            for (int x = 0; x < 4; x++) {
                int filter = filters[x];
                long first = (long) LONGS.get(source, position + columns[x]);
                long second = (long) LONGS.get(source, position + columns[x] + 8);
                long sum = ((first & HALVES) * pairs[filter]) + (((first >>> 16) & HALVES) * pairs[filter + 1]) + ((second & HALVES) * pairs[filter + 2]) + (((second >>> 16) & HALVES) * pairs[filter + 3]);
                row |= ((sum + bias) >>> shift) << (16 * x);
            }
            rows[y] = row;
            position += stride;
        }
    }

    /**
     * The result of the horizontal filter for whole pixels. All of its coefficients except for one are 0, so it only multiplies the pixels.
     */
    private void scaleRows(byte[] source, int position, int stride, int height) {
        long[] rows = this.rows;
        int shift = 6 - this.rowShift;
        for (int y = 0; y < height; y++) {
            rows[y] = ((long) LONGS.get(source, position) << shift) + (ROW_BIAS * ShortLanes.LANES);
            position += stride;
        }
    }

    /**
     * Writes the output if there is no vertical filter. Its result would be the same values again, because it multiplies them with 64 and divides them by 64.
     */
    private void writeRows(int height, byte[] target, int offset, int targetStride, long[] lanes, int lane, int rowStep) {
        long[] rows = this.rows;
        int shift = ShortPixelLanes.predictionShift(this.bitDepth);
        for (int y = 0; y < height; y++) {
            if (target == null) {
                lanes[lane + (y * rowStep)] = rows[y] + ((ShortPixelLanes.PREDICTION_BIAS - ROW_BIAS) * ShortLanes.LANES);
            } else {
                ShortPixelLanes.store(target, offset, rows[y] + (((1 << (shift - 1)) - ROW_BIAS) * ShortLanes.LANES), this.bitDepth, shift);
                offset += targetStride;
            }
        }
    }

    private void filterColumns(int filterY, int fractionY, int stepY, int height, byte[] target, int offset, int targetStride, long[] lanes, int lane, int rowStep) {
        long[] rows = this.rows;
        int shift = ShortPixelLanes.predictionShift(this.bitDepth);
        // Pixels get rounded only once, so they need the rounding of their own shift right here. The filter multiplies the bias of the rows with 64.
        int rounding = (target == null) ? (1 << (COLUMN_SHIFT - 1)) : (1 << (COLUMN_SHIFT + shift - 1));
        long bias = (rounding + ((long) (ShortPixelLanes.PREDICTION_BIAS - ROW_BIAS) << COLUMN_SHIFT)) * 0x0000000100000001L;
        for (int y = 0; y < height; y++) {
            int position = fractionY + (stepY * y);
            long value = filterColumn(rows, position >> 10, SubpelFilters.index(filterY, (position >> 6) & 15), bias);
            if (target == null) {
                lanes[lane + (y * rowStep)] = value;
            } else {
                ShortPixelLanes.store(target, offset, value - ShortPixelLanes.PREDICTION_BIASES, this.bitDepth, shift);
                offset += targetStride;
            }
        }
    }

    /**
     * Applies a vertical filter to 8 rows with 4 values each. The sums need 22 bits, so every long gets split into the lanes 0 and 2 and the lanes 1 and 3 with 32 bits each.
     */
    private static long filterColumn(long[] rows, int row, int filter, long bias) {
        long sum0 = bias;
        long sum1 = bias;
        for (int i = 0; i < 8; i++) {
            long values = rows[row + i];
            int weight = SubpelFilters.COEFFICIENTS[filter + i];
            sum0 += (values & HALVES) * weight;
            sum1 += ((values >>> 16) & HALVES) * weight;
        }
        return ((sum0 >>> COLUMN_SHIFT) & HALVES) | ((sum1 << (16 - COLUMN_SHIFT)) & ~HALVES);
    }

}
