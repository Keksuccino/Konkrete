package de.keksuccino.persephone.media.video.vpx;

import de.keksuccino.persephone.media.video.decoder.pixel.IntraLanes;
import org.jetbrains.annotations.NotNull;
import static de.keksuccino.persephone.media.video.decoder.pixel.ByteAccess.INTS;
import static de.keksuccino.persephone.media.video.decoder.pixel.ByteAccess.LONGS;

/**
 * Predicts blocks from reference frames that have the same size as the current frame. One object per thread, because it has scratch memory.<br><br>
 *
 * Blocks get filtered horizontally by {@link SubpelRowFilter} and then vertically by {@link SubpelLaneFilter}. Both of them have the cheapest kernel that gives the exact result for every filter.
 * Only blocks with a width of 4 have kernels of their own.
 */
public final class SubpelPredictor {

    /** Width of a strip, the filters process blocks in columns of that size. */
    private static final int STRIP = 8;

    // The kernels get called through interfaces on purpose: there are so many targets that the JIT compiler can't inline them. With direct calls, it would put several kernels into one huge method
    // and run out of registers in their loops.
    /** The horizontal kernels, with {@link SubpelFilters#index(int, int)} / 8 as index. */
    private static final RowFilter[] ROW_FILTERS = new RowFilter[SubpelFilters.COEFFICIENTS.length / 8];
    /** The vertical kernels, with their kind (see {@link SubpelFilters}) as index. */
    private static final LaneFilter[] LANE_FILTERS = {SubpelLaneFilter::join, SubpelLaneFilter::taps2, SubpelLaneFilter::taps4, SubpelLaneFilter::taps6, SubpelLaneFilter::symmetric8, SubpelLaneFilter::unit8, SubpelLaneFilter::taps8};

    static {
        RowFilter split = SubpelRowFilter::split;
        RowFilter taps2 = SubpelRowFilter::taps2;
        RowFilter taps4 = SubpelRowFilter::taps4;
        RowFilter packed = SubpelRowFilter::packed;
        RowFilter taps8 = SubpelRowFilter::taps8;
        for (int i = 0; i < ROW_FILTERS.length; i++) {
            ROW_FILTERS[i] = switch (SubpelFilters.kind(i * 8)) {
                case SubpelFilters.NONE -> split;
                case SubpelFilters.TAPS_2 -> taps2;
                case SubpelFilters.TAPS_4 -> taps4;
                default -> SubpelFilters.isPackable(i * 8) ? packed : taps8;
            };
        }
    }

    // The output of the horizontal filter for two strips next to each other. Two arrays are better than a single one, because the JIT compiler can only move the bounds checks out of the loops
    // of the kernels if the indexes don't depend on a start position.
    private final long[] rows = new long[2 * (64 + 7)];
    private final long[] secondRows = new long[2 * (64 + 7)];
    private final NarrowSubpelPredictor narrow = new NarrowSubpelPredictor();

    /**
     * Predicts a block: filters it horizontally and then vertically, with rounding and clipping to 8 bits after each of both. Directions without a fraction don't get filtered.
     *
     * @param source The pixels of the reference frame. All pixels that the filters read have to be there: 3 before and 4 after the block in every direction with a fraction. The array has to have
     * at least 8 more bytes before and after them. The filters read those too, but it doesn't matter what's in there.
     * @param position Index of the whole-pixel position of the first pixel in {@code source}.
     * @param filter See {@link SubpelFilters}.
     * @param fractionX Position between two pixels, in units of 1/16 pixels.
     * @param width 4 or a multiple of 8, up to 64.
     * @param height 1 to 64.
     * @param average If the target gets the average of its old pixels and the prediction, rounded up. That's how VP9 combines two predictions.
     */
    public void predict(byte @NotNull [] source, int position, int stride, int filter, int fractionX, int fractionY, int width, int height, byte @NotNull [] target, int offset, int targetStride, boolean average) {
        if ((fractionX | fractionY) == 0) {
            if (width == 4) {
                copyNarrow(source, position, stride, height, target, offset, targetStride, average);
            } else if (average) {
                averagePixels(source, position, stride, width, height, target, offset, targetStride);
            } else {
                copyPixels(source, position, stride, width, height, target, offset, targetStride);
            }
            return;
        }
        int x = SubpelFilters.index(filter, fractionX);
        int y = SubpelFilters.index(filter, fractionY);
        if (width == 4) {
            this.narrow.predict(source, position, stride, x, y, height, target, offset, targetStride, average);
            return;
        }
        int kindY = SubpelFilters.kind(y);
        RowFilter rowFilter = ROW_FILTERS[x >> 3];
        LaneFilter laneFilter = LANE_FILTERS[kindY];
        position -= SubpelFilters.lead(kindY) * stride;
        int count = height + SubpelFilters.extra(kindY);
        for (int column = 0; column < width; column += 2 * STRIP) {
            boolean wide = (column + STRIP) < width;
            rowFilter.filter(source, position + column, stride, count, x, this.rows, wide ? this.secondRows : null);
            laneFilter.filter(this.rows, height, y, target, offset + column, targetStride, average);
            if (wide) laneFilter.filter(this.secondRows, height, y, target, offset + column + STRIP, targetStride, average);
        }
    }

    private static void copyPixels(byte[] source, int position, int stride, int width, int height, byte[] target, int offset, int targetStride) {
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x += 8) LONGS.set(target, offset + x, (long) LONGS.get(source, position + x));
            position += stride;
            offset += targetStride;
        }
    }

    private static void averagePixels(byte[] source, int position, int stride, int width, int height, byte[] target, int offset, int targetStride) {
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x += 8) LONGS.set(target, offset + x, IntraLanes.average2((long) LONGS.get(target, offset + x), (long) LONGS.get(source, position + x)));
            position += stride;
            offset += targetStride;
        }
    }

    private static void copyNarrow(byte[] source, int position, int stride, int height, byte[] target, int offset, int targetStride, boolean average) {
        for (int y = 0; y < height; y++) {
            int pixels = (int) INTS.get(source, position);
            INTS.set(target, offset, average ? (int) IntraLanes.average2((int) INTS.get(target, offset), pixels) : pixels);
            position += stride;
            offset += targetStride;
        }
    }

    private interface RowFilter {

        void filter(byte[] source, int position, int stride, int height, int filter, long[] lanes, long[] second);

    }

    private interface LaneFilter {

        void filter(long[] rows, int height, int filter, byte[] target, int offset, int targetStride, boolean average);

    }

}
