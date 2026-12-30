package de.keksuccino.persephone.media.video.vpx;

import de.keksuccino.persephone.media.video.decoder.pixel.ShortLanes;
import org.jetbrains.annotations.NotNull;

/**
 * Predicts blocks with 10 and 12 bits where every column and every row can have its own filter (section 8.5.2.4 of the VP9 specification, VP8 only has 8 bits). That's necessary for reference frames with another
 * size than the current frame. With steps of a whole pixel, it's also the filter for all other blocks with 12 bits: {@link ShortSubpelPredictor} is faster, but only has enough space in its lanes for 10 bits. One
 * object per thread, because it has scratch memory.<br><br>
 *
 * A direction with steps of a whole pixel and no fraction has nothing to filter. It has to be left out, because the pixels around the block don't have to be there then.<br><br>
 *
 * The sum of a filter needs up to 21 bits. So it gets calculated in 32 bits, two of them in a {@code long}. With 12 bits per pixel, it's between -221130 and 745290.
 */
public final class ShortScaledPredictor {

    /** Distance between two columns or rows that are neighbors in the reference frame, in units of 1/16 pixels. */
    public static final int WHOLE_PIXEL = 16;
    /** References have up to twice the size of the current frame. */
    private static final int MAX_ROWS = (2 * 64) + 8;

    /** The lanes 0 and 2 of four pixels, each with 32 bits. */
    private static final long HALVES = ShortLanes.EVEN_LANES;
    /** Every filter ends with Round2( , 7 ). */
    private static final int SHIFT = 7;
    /** Makes all results positive, before they get clipped. The lowest one is -1728. */
    private static final int BIAS = 2048;
    /** The same before the shift, together with the rounding. */
    private static final long SUM_BIAS = (BIAS << SHIFT) + (1 << (SHIFT - 1));
    /** What {@link ShortLanes#clampRarely} needs additional to {@link #BIAS}. */
    private static final long CLAMP_BIAS = ShortLanes.TOP_BITS - (BIAS * ShortLanes.LANES);
    /** The lowest sum of a lower half is above this, so it never takes 1 from the upper half. */
    private static final long LOW_BIAS = 1L << 30;

    /**
     * All filters for multiplications with pairs of pixels, at {@link SubpelFilters#index} / 2: the coefficients 2 and 0, 3 and 1, 6 and 4, 7 and 5. The second one is in the upper 32 bits. So the upper half of the
     * product with the pixels 0 and 2 is the sum of both pixels multiplied with their own coefficients.
     */
    private static final long[] PAIRS = new long[SubpelFilters.COEFFICIENTS.length / 2];

    static {
        for (int i = 0; i < PAIRS.length; i++) {
            // The four pixels that belong to one long, and the first or second one of them
            int first = (i & 2) * 2 + (i & 1);
            PAIRS[i] = ((long) SubpelFilters.coefficient((i >> 2) * 8, first) << 32) + SubpelFilters.coefficient((i >> 2) * 8, first + 2);
        }
    }

    /** The highest value of a pixel in every lane. */
    private final long maximum;
    /** The output of the horizontal filter for a strip with 4 columns, one long per row. */
    private final long[] rows = new long[MAX_ROWS];
    // Where the filter of every column of the strip starts to read, in bytes, and where its coefficients are
    private final int[] columns = new int[4];
    private final int[] filters = new int[4];

    /**
     * @param bitDepth Bits per pixel, 10 or 12.
     */
    public ShortScaledPredictor(int bitDepth) {
        this.maximum = ((1 << bitDepth) - 1) * ShortLanes.LANES;
    }

    /**
     * Predicts a block. All positions, offsets and strides count bytes.
     *
     * @param source The pixels of the reference frame. All pixels that the filters read have to be there: 3 before and 4 after the block in every direction that isn't whole pixels.
     * @param position Index of the whole-pixel position of the first pixel in {@code source}.
     * @param filter See {@link SubpelFilters}.
     * @param fractionX Position of the first pixel between two pixels of the reference frame, in units of 1/16 pixels.
     * @param stepX Distance between two columns in the reference frame, in units of 1/16 pixels, up to 32.
     * @param width In pixels, a multiple of 4 up to 64.
     * @param height Up to 64.
     * @param average If the target gets the average of its old pixels and the prediction, rounded up.
     */
    public void predict(byte @NotNull [] source, int position, int stride, int filter, int fractionX, int stepX, int fractionY, int stepY, int width, int height, byte @NotNull [] target, int offset, int targetStride, boolean average) {
        boolean filterX = (fractionX != 0) || (stepX != WHOLE_PIXEL);
        boolean filterY = (fractionY != 0) || (stepY != WHOLE_PIXEL);
        int count = filterY ? (((fractionY + (stepY * (height - 1))) >> 4) + 8) : height;
        if (filterY) position -= 3 * stride;
        for (int column = 0; column < width; column += 4) {
            if (filterX) {
                for (int x = 0; x < 4; x++) {
                    int sourceX = fractionX + (stepX * (column + x));
                    this.columns[x] = 2 * ((sourceX >> 4) - 3);
                    this.filters[x] = SubpelFilters.index(filter, sourceX & 15) >> 1;
                }
                this.filterRows(source, position, stride, count);
            } else {
                for (int y = 0; y < count; y++) this.rows[y] = ShortLanes.getRow(source, position + (2 * column) + (y * stride));
            }
            for (int y = 0; y < height; y++) {
                int sourceY = fractionY + (stepY * y);
                long pixels = filterY ? this.filterColumns(sourceY >> 4, SubpelFilters.index(filter, sourceY & 15)) : this.rows[y];
                ShortSubpelSums.write(pixels, target, offset + (2 * column) + (y * targetStride), average);
            }
        }
    }

    private void filterRows(byte[] source, int position, int stride, int height) {
        int[] columns = this.columns;
        int[] filters = this.filters;
        for (int y = 0; y < height; y++) {
            long row = 0L;
            for (int x = 0; x < 4; x++) {
                int filter = filters[x];
                long first = ShortLanes.getRow(source, position + columns[x]);
                long second = ShortLanes.getRow(source, position + columns[x] + 8);
                long sum = ((first & HALVES) * PAIRS[filter]) + (((first >>> 16) & HALVES) * PAIRS[filter + 1]) + ((second & HALVES) * PAIRS[filter + 2]) + (((second >>> 16) & HALVES) * PAIRS[filter + 3]);
                row |= ((sum + (SUM_BIAS << 32) + LOW_BIAS) >>> (32 + SHIFT)) << (16 * x);
            }
            this.rows[y] = ShortLanes.clampRarely(row + CLAMP_BIAS, this.maximum);
            position += stride;
        }
    }

    /**
     * Applies a vertical filter to 8 rows with 4 pixels each.
     */
    private long filterColumns(int row, int filter) {
        long even = SUM_BIAS * 0x0000000100000001L;
        long odd = even;
        for (int i = 0; i < 8; i++) {
            long pixels = this.rows[row + i];
            int coefficient = SubpelFilters.coefficient(filter, i);
            even += (pixels & HALVES) * coefficient;
            odd += ((pixels >>> 16) & HALVES) * coefficient;
        }
        // The results have at most 13 bits, so the 7 bits that the shift moves out of the upper halves are all above them
        long results = ((even >>> SHIFT) & HALVES) | (((odd >>> SHIFT) & HALVES) << 16);
        return ShortLanes.clampRarely(results + CLAMP_BIAS, this.maximum);
    }

}
