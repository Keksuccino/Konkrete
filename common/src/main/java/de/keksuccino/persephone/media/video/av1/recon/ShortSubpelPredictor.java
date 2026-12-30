package de.keksuccino.persephone.media.video.av1.recon;

import static de.keksuccino.persephone.media.util.ByteAccess.LONGS;

/**
 * Predicts small blocks with 10 bits from reference frames that have the same size as the current frame (section 7.11.3.4 of the specification). It picks the cheapest filters that give the exact result.
 * {@link ShortLargeBlockPredictor} does the same for large ones. One object per thread, because it has scratch memory.
 */
final class ShortSubpelPredictor {

    private static final int PREDICTION_SHIFT = 4;

    // All filters, with their kind (see SubpelFilters) as index. SubpelPredictor explains why they get called through interfaces.
    private static final SubpelPredictor.PixelFilter[] ROW_FILTERS = {null, ShortSubpelRowFilter::taps4, ShortSubpelRowFilter::taps5, ShortSubpelRowFilter::taps5, ShortSubpelRowFilter::taps6, ShortSubpelRowFilter::symmetric6, ShortSubpelRowFilter::taps8};
    private static final SubpelPredictor.PixelFilter[] COLUMN_FILTERS = {null, ShortSubpelColumnFilter::taps4, ShortSubpelColumnFilter::taps5, ShortSubpelColumnFilter::taps5, ShortSubpelColumnFilter::taps6, ShortSubpelColumnFilter::symmetric6, ShortSubpelColumnFilter::taps8};
    private static final SubpelPredictor.Splitter[] SPLITTERS = {null, ShortSubpelRowSplitter::taps4, ShortSubpelRowSplitter::taps5, ShortSubpelRowSplitter::taps5, ShortSubpelRowSplitter::taps6, ShortSubpelRowSplitter::symmetric6, ShortSubpelRowSplitter::taps8};
    private static final SubpelPredictor.LaneFilter[] LANE_FILTERS = {null, ShortSubpelLaneFilter::taps4, ShortSubpelLaneFilter::taps5, ShortSubpelLaneFilter::taps5, ShortSubpelLaneFilter::taps6, ShortSubpelLaneFilter::symmetric6, ShortSubpelLaneFilter::taps8};

    /** The largest height of a block, and the additional rows that a filter with 8 coefficients reads. */
    private static final int MAX_ROWS = 128 + 7;

    private final ShortCompoundBlender blender;
    // The output of ShortSubpelRowSplitter for two strips next to each other
    private final long[] rows = new long[ShortSubpelSums.ROW * MAX_ROWS];
    private final long[] secondRows = new long[ShortSubpelSums.ROW * MAX_ROWS];
    /** The second prediction of one strip, if it gets averaged with the first one. */
    private final long[] strip = new long[128];

    ShortSubpelPredictor(ShortCompoundBlender blender) {
        this.blender = blender;
    }

    /**
     * Predicts a block, see {@link InterKernels#subpel}. Whole pixels that only have to be copied don't come here.
     *
     * @param x Index of the first coefficient of the horizontal filter, see {@link SubpelFilters#index}.
     * @param y The same for the vertical filter.
     */
    void predict(byte[] source, int position, int stride, int x, int y, int width, int height, byte[] target, int offset, int targetStride, long[] lanes) {
        int kindX = SubpelFilters.kind(x);
        int kindY = SubpelFilters.kind(y);
        if ((kindX != SubpelFilters.NONE) && (kindY != SubpelFilters.NONE)) {
            this.filterBoth(source, position, stride, x, kindX, y, kindY, width, height, target, offset, targetStride, lanes);
            return;
        }
        SubpelPredictor.PixelFilter filter = (kindX != SubpelFilters.NONE) ? ROW_FILTERS[kindX] : COLUMN_FILTERS[kindY];
        int index = (kindX != SubpelFilters.NONE) ? x : y;
        for (int column = 0; column < width; column += 4) {
            int lane = (column >> 2) * height;
            int stripPosition = position + (2 * column);
            int stripOffset = offset + (2 * column);
            if (filter == null) {
                if (target == null) {
                    copyPredictions(source, stripPosition, stride, height, lanes, lane);
                } else {
                    this.blender.averageStrip(lanes, lane, source, stripPosition, stride, target, stripOffset, targetStride, height);
                }
            } else if ((target != null) && (lanes != null)) {
                filter.filter(source, stripPosition, stride, height, index, null, 0, 0, this.strip, 0);
                this.blender.averageStrip(lanes, lane, this.strip, 0, target, stripOffset, targetStride, height);
            } else {
                filter.filter(source, stripPosition, stride, height, index, target, stripOffset, targetStride, lanes, lane);
            }
        }
    }

    /**
     * Filters a block in both directions, two strips at once if possible.
     */
    private void filterBoth(byte[] source, int position, int stride, int x, int kindX, int y, int kindY, int width, int height, byte[] target, int offset, int targetStride, long[] lanes) {
        SubpelPredictor.Splitter splitter = SPLITTERS[kindX];
        SubpelPredictor.LaneFilter laneFilter = LANE_FILTERS[kindY];
        long[] rows = this.rows;
        position -= SubpelFilters.lead(kindY) * stride;
        int count = height + SubpelFilters.extra(kindY);
        for (int column = 0; column < width; column += 8) {
            boolean wide = (column + 4) < width;
            splitter.split(source, position + (2 * column), stride, count, x, rows, wide ? this.secondRows : null);
            laneFilter.filter(rows, height, y, target, offset + (2 * column), targetStride, lanes, (column >> 2) * height);
            if (wide) laneFilter.filter(this.secondRows, height, y, target, offset + (2 * column) + 8, targetStride, lanes, ((column + 4) >> 2) * height);
        }
    }

    /**
     * Turns whole pixels into predictions.
     */
    private static void copyPredictions(byte[] source, int position, int stride, int height, long[] lanes, int lane) {
        for (int y = 0; y < height; y++) {
            lanes[lane + y] = ((long) LONGS.get(source, position) << PREDICTION_SHIFT) + ShortPixelLanes.PREDICTION_BIASES;
            position += stride;
        }
    }

}
