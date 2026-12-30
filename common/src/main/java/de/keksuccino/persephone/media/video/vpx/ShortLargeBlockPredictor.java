package de.keksuccino.persephone.media.video.vpx;

/**
 * Filters large blocks with 10 bits. It does the same as the filters of {@link ShortSubpelPredictor}, but with a few long loops over whole blocks instead of many short ones over strips. {@link ShortSubpelLoops} has
 * these loops and explains why they are fast. One object per thread, because it has scratch memory.<br><br>
 *
 * The rows of a frame have gaps between them, but a loop needs all rows without gaps. So the source gets copied first, and the finished pixels at the end. The horizontal filter runs over the ends of the rows as if
 * they were in the middle. That gives some useless pixels for every row, and {@link ShortSubpelLoops#ROW_PADDING} is the space for them.
 */
final class ShortLargeBlockPredictor {

    /**
     * The smallest number of pixels that is worth it. The loops need some time to start, so smaller blocks are slower this way. Clock cycles of the whole decoder for a 1080p video with 10 bits, compared with only
     * the filters of {@link ShortSubpelPredictor}, with Java 25 and one thread:
     * <ul>
     *     <li>Intel Core i7-1355U, fast cores: 20% less, but only 10% less from 2048 pixels on</li>
     *     <li>Intel Core i7-1355U, slow cores: 8 to 10% less, and 6 to 9% less from 2048 pixels on</li>
     *     <li>Apple M1: 22% less, but only 5% less from 2048 pixels on</li>
     *     <li>Apple M4: 25% less</li>
     * </ul>
     * Videos that mostly consist of copies and small blocks win nothing. With a 4K video like that, the slow cores of the Intel processor need 3% more, and all others stay the same.
     */
    static final int MIN_PIXELS = 256;

    private final ShortSubpelLoops loops = new ShortSubpelLoops();

    /**
     * Predicts a block, see {@link ShortSubpelPredictor#predict}.
     *
     * @param filterX Index of the first coefficient of the horizontal filter, see {@link SubpelFilters#index}. At least one of both filters has to be for a position between pixels, and none of them can be
     *                {@link ShortSubpelFilters#isWide wide}.
     * @param width A multiple of 4.
     */
    void predict(byte[] source, int position, int stride, int filterX, int filterY, int width, int height, byte[] target, int offset, int targetStride, boolean average) {
        ShortSubpelLoops loops = this.loops;
        boolean filterRows = SubpelFilters.kind(filterX) != SubpelFilters.NONE;
        boolean filterColumns = SubpelFilters.kind(filterY) != SubpelFilters.NONE;
        // All filters have 8 coefficients here, also if some of them are 0. The current pixel is the fourth one.
        int row = width + (filterRows ? ShortSubpelLoops.ROW_PADDING : 0);
        int rows = height + (filterColumns ? ShortSubpelLoops.MORE_ROWS : 0);
        int rowBytes = 2 * (width + (filterRows ? 7 : 0));
        position -= (filterRows ? 6 : 0) + (filterColumns ? (3 * stride) : 0);
        for (int y = 0; y < rows; y++) System.arraycopy(source, position + (y * stride), loops.source, 2 * y * row, rowBytes);

        // Two pixels per int
        int count = (row * height) >> 1;
        loops.setFilter(filterRows ? filterX : filterY, filterRows ? 2 : (2 * row));
        if (filterRows && filterColumns) {
            int firstCount = (row * rows) >> 1;
            boolean clip = loops.filter(ShortSubpelLoops.OUTER, firstCount);
            loops.run(clip ? ShortSubpelLoops.CLIPPED_PIXELS : ShortSubpelLoops.PIXELS, firstCount);
            loops.setFilter(filterY, row >> 1);
            clip = loops.filter(ShortSubpelLoops.COLUMN_OUTER, count);
            loops.run(clip ? ShortSubpelLoops.CLIPPED_OUTPUT : ShortSubpelLoops.OUTPUT, count);
        } else {
            boolean clip = loops.filter(ShortSubpelLoops.OUTER, count);
            loops.run(clip ? ShortSubpelLoops.CLIPPED_RESULT_OUTPUT : ShortSubpelLoops.RESULT_OUTPUT, count);
        }

        if (average) {
            ShortSubpelPredictor.averagePixels(loops.output, 0, 2 * row, width, height, target, offset, targetStride);
        } else {
            for (int y = 0; y < height; y++) System.arraycopy(loops.output, 2 * y * row, target, offset + (y * targetStride), 2 * width);
        }
    }

}
