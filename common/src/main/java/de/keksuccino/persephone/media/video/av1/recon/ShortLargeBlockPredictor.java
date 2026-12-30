package de.keksuccino.persephone.media.video.av1.recon;

import de.keksuccino.persephone.media.video.decoder.pixel.ProcessorType;

/**
 * Predicts large blocks with 10 bits from reference frames that have the same size as the current frame (section 7.11.3.4 of the specification). It does the same as {@link ShortSubpelPredictor}, but with a few
 * long loops over whole blocks instead of many short ones over strips. {@link ShortSubpelLoops} has these loops and explains the math. Smaller blocks are faster with
 * strips, {@link ShortPixelLanes#isLarge} has the limit. One object per thread, because it has scratch memory.<br><br>
 *
 * The rows of a frame have gaps between them, but a loop needs all rows without gaps. So the source gets copied first, and the finished pixels at the end. The horizontal filter runs over the ends of the rows as
 * if they were in the middle. That gives some useless results for every row, and {@link ShortPixelLanes#LARGE_ROW_PADDING} is the space for them.
 */
final class ShortLargeBlockPredictor {

    /**
     * If this class is faster than {@link ShortSubpelPredictor}, which gives the same pixels. PCs don't use it, because their slow cores lose with it in one of three videos, and
     * they decide if a cheap PC can play a video in time.
     * Clock cycles of the whole decoder without loop filters for three 1080p videos with 10 bits, compared with {@link ShortSubpelPredictor} for all blocks, with Java 25 and one thread:
     * <ul>
     *     <li>Apple M4 Pro, blocks from 512 pixels on: 15.4% less, 2.8% less and 0.3% less</li>
     *     <li>Apple M1, blocks from 512 pixels on, for five videos and with loop filters: 9.2% less in the first one, 2.5% to 2.8% less in three others, and the same in the last one</li>
     *     <li>Intel Core i7-1355U, fast cores, blocks from 2048 pixels on: 13.7% less, 3.1% less and 2.5% more</li>
     *     <li>Intel Core i7-1355U, slow cores, blocks from 2048 pixels on: 0.6% to 3.5% less, 0.7% more, and 3.1% to 5.7% more. The reason for the last one is unknown: less than
     *     2% of the filtered pixels of that video are in such large blocks</li>
     * </ul>
     * Other versions of Java can compile the loops in a different way, so it makes sense to measure this again for a new one.
     */
    static final boolean IS_FASTER = !ProcessorType.IS_X86;

    private final ShortSubpelLoops loops = new ShortSubpelLoops();

    /**
     * Predicts a block, see {@link InterKernels#subpel}. Whole pixels that only have to be copied don't come here.
     *
     * @param filterX Index of the first coefficient of the horizontal filter, see {@link SubpelFilters#index}.
     * @param width A multiple of 8.
     */
    void predict(byte[] source, int position, int stride, int filterX, int filterY, int width, int height, byte[] target, int offset, int targetStride, long[] predictions) {
        int tapsX = countTaps(filterX);
        int tapsY = countTaps(filterY);
        if ((tapsX == 0) && (tapsY == 0)) {
            this.predictWholePixels(source, position, stride, width, height, target, offset, targetStride, predictions);
            return;
        }
        ShortSubpelLoops loops = this.loops;
        boolean both = (tapsX != 0) && (tapsY != 0);
        // Pixels per row in all arrays. Both predictions of a block need the same number, even if one of them has no horizontal filter.
        int row = ((tapsX != 0) || (predictions != null)) ? (width + ShortPixelLanes.LARGE_ROW_PADDING) : width;
        int beforeX = Math.max(0, (tapsX >> 1) - 1);
        int beforeY = Math.max(0, (tapsY >> 1) - 1);
        int rows = height + Math.max(0, tapsY - 1);
        int rowBytes = 2 * (width + Math.max(0, tapsX - 1));
        position -= (beforeY * stride) + (2 * beforeX);
        // These copies are fragile: with a method for all of them, filtering blocks with 512 to 2047 pixels takes 7% longer. So every loop is right where it's needed.
        byte[] dense = loops.source;
        for (int y = 0; y < rows; y++) System.arraycopy(source, position + (y * stride), dense, 2 * y * row, rowBytes);

        // Pixels get rounded only once. After a horizontal filter, the specification rounds twice, even without a vertical one.
        boolean roundedOnce = (tapsX == 0) && (predictions == null);
        loops.setFirstFilter((tapsX != 0) ? filterX : filterY, roundedOnce ? 32 : 2);
        if (tapsX != 0) {
            this.filterFirst(tapsX, beforeX, 2, (row * rows) >> 1, both);
        } else {
            this.filterFirst(tapsY, beforeY, 2 * row, (row * height) >> 1, false);
        }

        if (both) {
            loops.setSecondFilter(filterY, (predictions == null) ? 512 : 32);
        } else {
            loops.rounding = (16384 + (roundedOnce ? 0 : 8)) * 0x00010001;
        }
        loops.block = predictions;
        int pieceRows = Math.max(8, (2 * ShortSubpelLoops.PIECE) / row);
        byte[] output = loops.output;
        for (int y = 0; y < height; y += pieceRows) {
            int count = Math.min(pieceRows, height - y);
            loops.start = (row * y) >> 1;
            loops.blockStart = (row * y) >> 2;
            if (both) this.filterSecond(tapsY, beforeY, row >> 1, (row * count) >> 1, predictions == null);
            else loops.run((predictions == null) ? ShortSubpelLoops.PIXELS_OF_RESULTS : ShortSubpelLoops.PREDICTIONS_OF_RESULTS, (row * count) >> 1);
            if (predictions != null) loops.run((target == null) ? ShortSubpelLoops.STORE_PREDICTIONS : ShortSubpelLoops.AVERAGE, (row * count) >> 1);
            if (target == null) continue;
            for (int i = 0; i < count; i++) System.arraycopy(output, 2 * i * row, target, offset + ((y + i) * targetStride), 2 * width);
        }
        loops.block = null;
    }

    /**
     * Turns whole pixels into predictions, or into the pixels of the average with the ones that are there already.
     */
    private void predictWholePixels(byte[] source, int position, int stride, int width, int height, byte[] target, int offset, int targetStride, long[] predictions) {
        ShortSubpelLoops loops = this.loops;
        byte[] output = loops.output;
        loops.block = predictions;
        int row = width + ShortPixelLanes.LARGE_ROW_PADDING;
        int pieceRows = Math.max(8, (2 * ShortSubpelLoops.PIECE) / row);
        for (int y = 0; y < height; y += pieceRows) {
            int count = Math.min(pieceRows, height - y);
            for (int i = 0; i < count; i++) System.arraycopy(source, position + ((y + i) * stride), output, 2 * i * row, 2 * width);
            loops.blockStart = (row * y) >> 2;
            loops.run((target == null) ? ShortSubpelLoops.STORE_WHOLE_PIXELS : ShortSubpelLoops.AVERAGE_WHOLE_PIXELS, (row * count) >> 1);
            if (target == null) continue;
            for (int i = 0; i < count; i++) System.arraycopy(output, 2 * i * row, target, offset + ((y + i) * targetStride), 2 * width);
        }
        loops.block = null;
    }

    /**
     * How many coefficients a filter needs: 0 for whole pixels, otherwise 4, 6 or 8 in the middle.
     */
    private static int countTaps(int filter) {
        byte[] c = SubpelFilters.COEFFICIENTS;
        if (SubpelFilters.kind(filter) == SubpelFilters.NONE) return 0;
        if ((c[filter] != 0) || (c[filter + 7] != 0)) return 8;
        return ((c[filter + 1] != 0) || (c[filter + 6] != 0)) ? 6 : 4;
    }

    /**
     * Runs the first filter, or the only one.
     *
     * @param before How many pixels in front of the current one the source starts.
     * @param step Distance between two pixels that belong to one sum, in bytes.
     * @param total Number of ints for the whole block, with two pixels each.
     */
    private void filterFirst(int taps, int before, int step, int total, boolean split) {
        ShortSubpelLoops loops = this.loops;
        for (int start = 0; start < total; start += ShortSubpelLoops.PIECE) {
            int count = Math.min(ShortSubpelLoops.PIECE, total - start);
            loops.start = start;
            for (int i = 0; i < 8; i++) loops.positions[i] = ((i - 3 + before) * step) + (4 * start);
            if (taps == 4) {
                loops.run(split ? ShortSubpelLoops.FILTER_4_AND_SPLIT : ShortSubpelLoops.FILTER_4, count);
            } else {
                loops.run((taps == 6) ? ShortSubpelLoops.OUTER_4 : ShortSubpelLoops.OUTER_5, count);
                if (taps == 8) loops.run(ShortSubpelLoops.ADD_LAST, count);
                loops.run(split ? ShortSubpelLoops.CENTER_AND_SPLIT : ShortSubpelLoops.CENTER, count);
            }
        }
    }

    /**
     * Runs the vertical filter behind a horizontal one for some rows.
     *
     * @param row Distance between two rows in ints.
     */
    private void filterSecond(int taps, int before, int row, int count, boolean pixels) {
        ShortSubpelLoops loops = this.loops;
        for (int i = 0; i < 8; i++) loops.positions[i] = ((i - 3 + before) * row) + loops.start;
        if (taps == 4) {
            loops.run(ShortSubpelLoops.HIGH_4, count);
            loops.run(ShortSubpelLoops.LOW_4, count);
            loops.run(pixels ? ShortSubpelLoops.PIXELS : ShortSubpelLoops.PREDICTIONS, count);
        } else {
            loops.run(ShortSubpelLoops.HIGH_5, count);
            loops.run(ShortSubpelLoops.LOW_5, count);
            if (taps == 8) {
                loops.run(ShortSubpelLoops.ADD_HIGH_2, count);
                loops.run(ShortSubpelLoops.ADD_LOW_2, count);
            }
            loops.run(pixels ? ShortSubpelLoops.PIXELS_AND_LAST_ROW : ShortSubpelLoops.PREDICTIONS_AND_LAST_ROW, count);
        }
    }

}
