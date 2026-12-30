package de.keksuccino.persephone.media.video.vpx;

import de.keksuccino.persephone.media.video.decoder.pixel.BlockCopier;
import de.keksuccino.persephone.media.video.decoder.pixel.ShortLanes;
import org.jetbrains.annotations.NotNull;

/**
 * Predicts blocks with 10 bits from reference frames that have the same size as the current frame. {@link SubpelPredictor} does it for pixels with one byte, and {@link ShortScaledPredictor} for 12 bits. One
 * object per thread, because it has scratch memory.<br><br>
 *
 * Blocks get filtered horizontally by {@link ShortSubpelRowFilter} and then vertically by {@link ShortSubpelLaneFilter}. Both of them have the cheapest kernel that gives the exact result for every filter. Large
 * blocks are faster with the loops of {@link ShortLargeBlockPredictor}, which can do nearly all filters. Blocks without a fraction are only a copy.
 */
public final class ShortSubpelPredictor {

    /** Width of a strip in pixels and in bytes, the filters process blocks in columns of that size. */
    private static final int STRIP = 4;
    private static final int STRIP_BYTES = 2 * STRIP;

    // All kernels, with the kind of the filter (see SubpelFilters) as index. SubpelPredictor explains why they get called through interfaces. The kinds with fewer coefficients are rare, except for the bilinear ones
    private static final RowFilter[] ROW_FILTERS = {ShortSubpelRowFilter::load, ShortSubpelRowFilter::taps2, ShortSubpelRowFilter::taps8, ShortSubpelRowFilter::taps8, ShortSubpelRowFilter::symmetric8, ShortSubpelRowFilter::unit8, ShortSubpelRowFilter::taps8};
    private static final LaneFilter[] LANE_FILTERS = {ShortSubpelLaneFilter::store, ShortSubpelLaneFilter::taps2, ShortSubpelLaneFilter::taps8, ShortSubpelLaneFilter::taps8, ShortSubpelLaneFilter::symmetric8, ShortSubpelLaneFilter::unit8, ShortSubpelLaneFilter::taps8};

    // The output of the horizontal filter for two strips next to each other
    private final long[] rows = new long[64 + 7];
    private final long[] secondRows = new long[64 + 7];
    private final ShortLargeBlockPredictor large = new ShortLargeBlockPredictor();

    /**
     * Predicts a block: filters it horizontally and then vertically, with rounding and clipping to 10 bits after each of both. Directions without a fraction don't get filtered. All positions, offsets and strides
     * count bytes.
     *
     * @param source The pixels of the reference frame. All pixels that the filters read have to be there: 3 before and 4 after the block in every direction with a fraction. The array has to have at least 8 more
     *               bytes before and after them. The filters read those too, but it doesn't matter what's in there.
     * @param position Index of the whole-pixel position of the first pixel in {@code source}.
     * @param filter See {@link SubpelFilters}.
     * @param fractionX Position between two pixels, in units of 1/16 pixels.
     * @param width In pixels, 4 or a multiple of 8, up to 64.
     * @param height 1 to 64.
     * @param average If the target gets the average of its old pixels and the prediction, rounded up. That's how VP9 combines two predictions.
     */
    public void predict(byte @NotNull [] source, int position, int stride, int filter, int fractionX, int fractionY, int width, int height, byte @NotNull [] target, int offset, int targetStride, boolean average) {
        if ((fractionX | fractionY) == 0) {
            if (average) {
                averagePixels(source, position, stride, width, height, target, offset, targetStride);
            } else {
                BlockCopier.copy(source, position, stride, target, offset, targetStride, 2 * width, height);
            }
            return;
        }
        int x = SubpelFilters.index(filter, fractionX);
        int y = SubpelFilters.index(filter, fractionY);
        if (((width * height) >= ShortLargeBlockPredictor.MIN_PIXELS) && !ShortSubpelFilters.isWide(x) && !ShortSubpelFilters.isWide(y)) {
            this.large.predict(source, position, stride, x, y, width, height, target, offset, targetStride, average);
            return;
        }
        int kindY = SubpelFilters.kind(y);
        RowFilter rowFilter = ROW_FILTERS[SubpelFilters.kind(x)];
        LaneFilter laneFilter = LANE_FILTERS[kindY];
        // All filters with more than 2 coefficients read all 8 rows
        int count = height;
        if (kindY == SubpelFilters.TAPS_2) {
            count++;
        } else if (kindY != SubpelFilters.NONE) {
            count += 7;
            position -= 3 * stride;
        }
        for (int column = 0; column < (2 * width); column += 2 * STRIP_BYTES) {
            boolean wide = (column + STRIP_BYTES) < (2 * width);
            rowFilter.filter(source, position + column, stride, count, x, this.rows, wide ? this.secondRows : null);
            laneFilter.filter(this.rows, height, y, target, offset + column, targetStride, average);
            if (wide) laneFilter.filter(this.secondRows, height, y, target, offset + column + STRIP_BYTES, targetStride, average);
        }
    }

    /**
     * Turns the target into the average of its old pixels and the ones of the source.
     */
    static void averagePixels(byte[] source, int position, int stride, int width, int height, byte[] target, int offset, int targetStride) {
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < (2 * width); x += 8) ShortSubpelSums.write(ShortLanes.getRow(source, position + x), target, offset + x, true);
            position += stride;
            offset += targetStride;
        }
    }

    private interface RowFilter {

        void filter(byte[] source, int position, int stride, int height, int filter, long[] rows, long[] second);

    }

    private interface LaneFilter {

        void filter(long[] rows, int height, int filter, byte[] target, int offset, int targetStride, boolean average);

    }

}
