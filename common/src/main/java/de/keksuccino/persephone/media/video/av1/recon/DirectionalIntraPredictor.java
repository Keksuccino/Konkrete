package de.keksuccino.persephone.media.video.av1.recon;

/**
 * The directional intra prediction process (section 7.11.2.4 of the specification) for all angles except 90 and 180, which are simple copies. One object per thread, because it has
 * scratch memory.<br><br>
 *
 * Every pixel is a mix of two neighboring pixels of an edge. All pixels of a row have the same weights if they come from the edge above, so rows can get calculated several pixels at
 * once. The same is true for the columns of pixels that come from the left edge. Those get calculated like rows and transposed afterwards.<br><br>
 *
 * This class prepares the edges and decides which pixels come from which one. There is one subclass per size of a pixel, which calculates them.
 */
abstract class DirectionalIntraPredictor {

    /** Dr_Intra_Derivative: 64 / tan(angle), 0 for angles that don't exist. */
    static final short[] DERIVATIVES = {
            0, 0, 0, 1023, 0, 0, 547, 0, 0, 372, 0, 0, 0, 0,
            273, 0, 0, 215, 0, 0, 178, 0, 0, 151, 0, 0, 132, 0, 0,
            116, 0, 0, 102, 0, 0, 0, 90, 0, 0, 80, 0, 0, 71, 0, 0,
            64, 0, 0, 57, 0, 0, 51, 0, 0, 45, 0, 0, 0, 40, 0, 0,
            35, 0, 0, 31, 0, 0, 27, 0, 0, 23, 0, 0, 19, 0, 0,
            15, 0, 0, 0, 0, 11, 0, 0, 7, 0, 0, 3, 0, 0
    };

    private final IntraEdge aboveEdge;
    private final IntraEdge leftEdge;
    /** Bytes per pixel. */
    private final int pixelSize;
    /** The middle of the brightness range. */
    private final int middle;

    /**
     * @param aboveEdge For the row above the block, only for this object.
     * @param leftEdge For the column on the left of the block, only for this object.
     */
    DirectionalIntraPredictor(IntraEdge aboveEdge, IntraEdge leftEdge, int bitDepth) {
        this.aboveEdge = aboveEdge;
        this.leftEdge = leftEdge;
        this.pixelSize = (bitDepth == 8) ? 1 : 2;
        this.middle = 1 << (bitDepth - 1);
    }

    /**
     * Predicts a block. The left edge always gets read from the target.
     *
     * @param angle Where the pixels come from, in degrees (pAngle). Below 90, that's from the top right, so only the row above gets used. Between 90 and 180, it's from the top left
     *              with both edges. Above 180, it's from the bottom left, so only the left column gets used. <b>90 and 180 aren't allowed</b> and give an exception or wrong pixels.
     *              {@link IntraKernels#vertical} and {@link IntraKernels#horizontal} are for them.
     * @param above Array with the row above the block. The pixel in front of it has to be the one at the top left of the block, if there is one.
     * @param aboveCount How many pixels of the row above are available. Up to width + height for angles below 90, otherwise up to the width.
     * @param leftCount How many pixels of the left column are available. Up to width + height for angles above 180, otherwise up to the height.
     * @param filterEdges If the edges get filtered or upsampled first, see {@link IntraEdge#selectFilter} (enable_intra_edge_filter).
     * @param smooth If a neighbor block uses a smooth mode.
     */
    final void predict(byte[] target, int offset, int stride, int width, int height, int angle, byte[] above, int aboveOffset, int aboveCount, int leftCount, boolean haveAbove, boolean haveLeft, boolean filterEdges, boolean smooth) {
        if (angle < 90) {
            if (haveAbove) {
                int corner = this.getPixel(above, haveLeft ? (aboveOffset - this.pixelSize) : aboveOffset);
                this.predictFromAbove(target, offset, stride, width, height, angle, above, aboveOffset, aboveCount, corner, filterEdges, smooth);
            } else {
                // All pixels of the edge are the same
                this.fill(target, offset, stride, width, height, haveLeft ? this.getPixel(target, offset - this.pixelSize) : (this.middle - 1));
            }
        } else if (angle > 180) {
            if (haveLeft) {
                int corner = haveAbove ? this.getPixel(above, aboveOffset - this.pixelSize) : this.getPixel(target, offset - this.pixelSize);
                this.predictFromLeft(target, offset, stride, width, height, angle, leftCount, corner, filterEdges, smooth);
            } else {
                this.fill(target, offset, stride, width, height, haveAbove ? this.getPixel(above, aboveOffset) : (this.middle + 1));
            }
        } else {
            this.predictFromBoth(target, offset, stride, width, height, angle, above, aboveOffset, aboveCount, leftCount, haveAbove, haveLeft, filterEdges, smooth);
        }
    }

    private void predictFromAbove(byte[] target, int offset, int stride, int width, int height, int angle, byte[] above, int aboveOffset, int aboveCount, int corner, boolean filterEdges, boolean smooth) {
        int length = width + height;
        int filter = filterEdges ? IntraEdge.selectFilter(length, 90 - angle, smooth) : 0;
        this.aboveEdge.loadRow(above, aboveOffset, aboveCount, length);
        byte[] edge = this.aboveEdge.finish(corner, filter, Math.min(width, aboveCount) + height, length);
        int step = DERIVATIVES[angle];
        if (filter == IntraEdge.UPSAMPLE) {
            this.predictRowsUpsampled(target, offset, stride, width, height, edge, step);
        } else if (step == 64) {
            this.copyRows(target, offset, stride, width, height, edge, 1, 1);
        } else {
            this.predictRows(target, offset, stride, width, height, edge, step);
        }
    }

    private void predictFromLeft(byte[] target, int offset, int stride, int width, int height, int angle, int leftCount, int corner, boolean filterEdges, boolean smooth) {
        int length = width + height;
        int filter = filterEdges ? IntraEdge.selectFilter(length, angle - 180, smooth) : 0;
        this.leftEdge.loadColumn(target, offset - this.pixelSize, stride, leftCount, length);
        byte[] edge = this.leftEdge.finish(corner, filter, Math.min(height, leftCount) + width, length);
        int step = DERIVATIVES[270 - angle];
        if (filter == IntraEdge.UPSAMPLE) {
            this.predictColumnsUpsampled(target, offset, stride, width, height, edge, step, 0);
        } else {
            this.predictColumns(target, offset, stride, width, height, edge, step, 0);
        }
    }

    private void predictFromBoth(byte[] target, int offset, int stride, int width, int height, int angle, byte[] above, int aboveOffset, int aboveCount, int leftCount, boolean haveAbove, boolean haveLeft, boolean filterEdges, boolean smooth) {
        // An edge that isn't available has the same value everywhere
        int firstAbove = haveAbove ? this.getPixel(above, aboveOffset) : (this.middle - 1);
        int firstLeft = haveLeft ? this.getPixel(target, offset - this.pixelSize) : (this.middle + 1);
        int corner = this.middle;
        if (haveAbove && haveLeft) {
            corner = this.getPixel(above, aboveOffset - this.pixelSize);
        } else if (haveAbove) {
            corner = firstAbove;
            firstLeft = firstAbove;
        } else if (haveLeft) {
            corner = firstLeft;
            firstAbove = firstLeft;
        }
        int aboveFilter = 0;
        int leftFilter = 0;
        if (filterEdges) {
            int size = width + height;
            // The filter corner process (section 7.11.2.7 of the specification)
            if (size >= 24) corner = (((firstLeft + firstAbove) * 5) + (corner * 6) + 8) >> 4;
            aboveFilter = IntraEdge.selectFilter(size, angle - 90, smooth);
            leftFilter = IntraEdge.selectFilter(size, 180 - angle, smooth);
            // Upsampling also happens to edges that aren't available
            if (!haveAbove && (aboveFilter != IntraEdge.UPSAMPLE)) aboveFilter = 0;
            if (!haveLeft && (leftFilter != IntraEdge.UPSAMPLE)) leftFilter = 0;
        }
        int aboveStep = DERIVATIVES[180 - angle];
        // Small blocks with angles near 90 or 180 often need only one of the edges
        boolean useAbove = countLeftPixels(0, aboveStep) < width;
        boolean useLeft = countLeftPixels(height - 1, aboveStep) > 0;
        // Loading both edges before filtering them is faster, because filtering reads the pixels that got written by loading them
        if (useAbove) {
            if (haveAbove) {
                this.aboveEdge.loadRow(above, aboveOffset, aboveCount, width);
            } else {
                this.aboveEdge.fill(firstAbove, width);
            }
        }
        if (useLeft) {
            if (haveLeft) {
                this.leftEdge.loadColumn(target, offset - this.pixelSize, stride, leftCount, height);
            } else {
                this.leftEdge.fill(firstLeft, height);
            }
        }
        byte[] aboveLine = useAbove ? this.aboveEdge.finish(corner, aboveFilter, aboveCount, width) : null;
        byte[] leftLine = useLeft ? this.leftEdge.finish(corner, leftFilter, leftCount, height) : null;
        if (angle == 135) {
            // Every row is a copy of one line that starts one pixel further left than in the row before
            this.joinEdges(aboveLine, leftLine, height);
            this.copyRows(target, offset, stride, width, height, aboveLine, -1, -1);
            return;
        }
        if (useLeft) {
            int leftStep = DERIVATIVES[angle - 90];
            if (leftFilter == IntraEdge.UPSAMPLE) {
                this.predictColumnsUpsampled(target, offset, stride, width, height, leftLine, -leftStep, aboveStep);
            } else {
                this.predictColumns(target, offset, stride, width, height, leftLine, -leftStep, aboveStep);
            }
        }
        if (useAbove) {
            if (aboveFilter == IntraEdge.UPSAMPLE) {
                this.predictRemainingRowsUpsampled(target, offset, stride, width, height, aboveLine, aboveStep);
            } else {
                this.predictRemainingRows(target, offset, stride, width, height, aboveLine, aboveStep);
            }
        }
    }

    /**
     * How many pixels at the start of a row come from the left edge for angles between 90 and 180. It can be more than the width of the block.
     */
    static int countLeftPixels(int y, int aboveStep) {
        return (((y + 1) * aboveStep) - 1) >> 6;
    }

    /**
     * @param offset Index of the first byte of the pixel.
     */
    abstract int getPixel(byte[] pixels, int offset);

    /** Sets all pixels of a block to the same value. */
    abstract void fill(byte[] target, int offset, int stride, int width, int height, int value);

    // The arrays with the edges come from IntraEdge.finish

    /**
     * Puts the reversed left edge in front of the corner of the edge above, so both become one line around the block.
     */
    abstract void joinEdges(byte[] aboveEdge, byte[] leftEdge, int height);

    /**
     * Fills every row with a copy of the edge.
     *
     * @param position Where the copy for the first row starts, in pixels from the first pixel of the edge.
     * @param step How many pixels every other row starts after the one before it.
     */
    abstract void copyRows(byte[] target, int offset, int stride, int width, int height, byte[] edge, int position, int step);

    /**
     * Predicts from the edge above, for angles below 90.
     *
     * @param step How far the position on the edge moves with every row, in 1/64 pixels.
     */
    abstract void predictRows(byte[] target, int offset, int stride, int width, int height, byte[] edge, int step);

    /**
     * Like {@link #predictRows}, but for an edge that {@link IntraEdge} upsampled, so it has twice as many pixels. Only blocks up to 8x8 pixels have those.
     */
    abstract void predictRowsUpsampled(byte[] target, int offset, int stride, int width, int height, byte[] edge, int step);

    /**
     * Predicts the pixels that come from the edge above for angles between 90 and 180, after {@link #predictColumns} predicted the ones from the left edge.
     */
    abstract void predictRemainingRows(byte[] target, int offset, int stride, int width, int height, byte[] edge, int step);

    /**
     * Like {@link #predictRemainingRows}, but for an edge that {@link IntraEdge} upsampled, so it has twice as many pixels. Only blocks up to 8x8 pixels have those.
     */
    abstract void predictRemainingRowsUpsampled(byte[] target, int offset, int stride, int width, int height, byte[] edge, int step);

    /**
     * Predicts from the left edge.
     *
     * @param step How far the position on the edge moves with every column, in 1/64 pixels.
     * @param aboveStep For angles between 90 and 180 the step of the edge above. Then only the pixels that come from the left edge are right, and others may be missing. Otherwise 0.
     */
    abstract void predictColumns(byte[] target, int offset, int stride, int width, int height, byte[] edge, int step, int aboveStep);

    /**
     * Like {@link #predictColumns}, but for an edge that {@link IntraEdge} upsampled, so it has twice as many pixels. Only blocks up to 8x8 pixels have those.
     */
    abstract void predictColumnsUpsampled(byte[] target, int offset, int stride, int width, int height, byte[] edge, int step, int aboveStep);

}
