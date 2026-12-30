package de.keksuccino.persephone.media.video.av1.recon;

/**
 * One edge of a directional intra prediction: AboveRow or LeftCol of the specification, with its filters. One object per thread and edge, because it has scratch memory. There is one subclass per size of
 * a pixel.<br>
 * An edge gets loaded with one of the {@code load} methods, and {@link #finish} returns the array with the edge that the prediction has to use. The subclasses have a constant with the index of the first
 * pixel, all positions here are relative to it: pixel {@code i} of the edge is at the position {@code i}, or at {@code 2 * i} if the edge got upsampled, and the corner is in front of them.
 */
abstract class IntraEdge {

    /** Results of {@link #selectFilter}: 0 for no filter, the strengths 1 to 3, or this if the edge has to be upsampled. */
    static final int UPSAMPLE = 4;

    /** How many pixels there have to be in front of the first one: 64 pixels of the other edge, see {@link DirectionalIntraPredictor#joinEdges}, and a few unused ones. */
    static final int PIXELS_BEFORE = 80;
    /** How many pixels there have to be from the first one on: the 128 pixels of the longest edge, 64 repetitions of the last one, and a few for accesses that go too far. */
    static final int PIXELS_AFTER = 128 + 64 + 24;

    /** All results of {@link #selectFilter}. */
    private static final byte[] FILTERS = createFilters();

    /** The edge, and another array of the same size for the result of a filter. */
    final byte[] pixels;
    final byte[] filtered;

    /**
     * @param pixelSize Bytes per pixel.
     */
    IntraEdge(int pixelSize) {
        this.pixels = new byte[(PIXELS_BEFORE + PIXELS_AFTER) * pixelSize];
        this.filtered = new byte[this.pixels.length];
    }

    /**
     * Selects what happens to an edge when the sequence has enable_intra_edge_filter: the intra edge filter strength selection process (section 7.11.2.9 of the specification) and
     * the intra edge upsample selection process (section 7.11.2.10). An edge never needs both.
     *
     * @param size Sum of the width and height of the transform block.
     * @param angle Difference between the angle and the one that points straight to the edge, 1 to 89.
     * @param smooth If a neighbor block uses a smooth mode (filterType).
     */
    static int selectFilter(int size, int angle, boolean smooth) {
        return FILTERS[filterIndex(size, angle, smooth)];
    }

    private static int filterIndex(int size, int angle, boolean smooth) {
        // All sizes above 32 use the same filters
        return (((Math.min(size, 36) >> 2) * 180) + (angle << 1)) + (smooth ? 1 : 0);
    }

    private static byte[] createFilters() {
        byte[] filters = new byte[10 * 180];
        for (int size = 8; size <= 36; size += 4) {
            for (int angle = 1; angle < 90; angle++) {
                filters[filterIndex(size, angle, false)] = (byte) (((angle < 40) && (size <= 16)) ? UPSAMPLE : strength(size, angle));
                filters[filterIndex(size, angle, true)] = (byte) (((angle < 40) && (size <= 8)) ? UPSAMPLE : smoothStrength(size, angle));
            }
        }
        return filters;
    }

    private static int strength(int size, int angle) {
        if (size <= 8) return (angle >= 56) ? 1 : 0;
        if (size <= 16) return (angle >= 40) ? 1 : 0;
        if (size <= 24) return (angle >= 32) ? 3 : (angle >= 16) ? 2 : (angle >= 8) ? 1 : 0;
        if (size <= 32) return (angle >= 32) ? 3 : (angle >= 4) ? 2 : 1;
        return 3;
    }

    private static int smoothStrength(int size, int angle) {
        if (size <= 8) return (angle >= 64) ? 2 : (angle >= 40) ? 1 : 0;
        if (size <= 16) return (angle >= 48) ? 2 : (angle >= 20) ? 1 : 0;
        if (size <= 24) return (angle >= 4) ? 3 : 0;
        return 3;
    }

    /**
     * Loads the edge from a row of pixels.
     *
     * @param offset Index of the first byte of the first pixel.
     * @param count How many pixels are available. The last one gets repeated for the rest.
     * @param length How many pixels the edge needs.
     */
    abstract void loadRow(byte[] source, int offset, int count, int length);

    /**
     * Loads the edge from a column of pixels, see {@link #loadRow}.
     *
     * @param stride Distance between two pixels in bytes.
     */
    abstract void loadColumn(byte[] source, int offset, int stride, int count, int length);

    /**
     * Fills an edge that isn't available.
     */
    abstract void fill(int value, int length);

    /**
     * Sets the corner, and filters or upsamples the edge.
     *
     * @param filter A result of {@link #selectFilter}.
     * @param filterCount How many pixels the filter changes (without the corner, that never gets changed). At the end of the frame it's less than the length of the edge.
     * @param length The length that the edge got loaded with. It's at most 16 if the edge gets upsampled.
     */
    final byte[] finish(int corner, int filter, int filterCount, int length) {
        byte[] pixels = this.pixels;
        this.setPixel(pixels, -1, corner);
        if (filter == 0) return pixels;
        this.setPixel(pixels, -2, corner);
        byte[] filtered = this.filtered;
        if (filter == UPSAMPLE) {
            this.upsample(pixels, filtered, length);
            this.setPixel(filtered, -2, corner);
            return filtered;
        }
        this.setPixel(filtered, -1, corner);
        switch (filter) {
            case 1 -> this.filterWeak(pixels, filtered, length);
            case 2 -> this.filterMedium(pixels, filtered, length);
            default -> this.filterStrong(pixels, filtered, length);
        }
        // All pixels after the filtered ones are the same, so filtering them too changes nothing. Only the first of them still sees a different one two pixels in front of it.
        if (filterCount < length) this.setPixel(filtered, filterCount, this.getPixel(pixels, filterCount));
        return filtered;
    }

    abstract int getPixel(byte[] edge, int position);

    abstract void setPixel(byte[] edge, int position, int value);

    /** The intra edge filter process (section 7.11.2.12 of the specification) with the kernel 0, 4, 8, 4, 0. */
    abstract void filterWeak(byte[] pixels, byte[] filtered, int length);

    /** The intra edge filter process with the kernel 0, 5, 6, 5, 0. */
    abstract void filterMedium(byte[] pixels, byte[] filtered, int length);

    /** The intra edge filter process with the kernel 2, 4, 4, 4, 2. */
    abstract void filterStrong(byte[] pixels, byte[] filtered, int length);

    /** The intra edge upsample process (section 7.11.2.11 of the specification): puts a new pixel in front of every pixel. */
    abstract void upsample(byte[] pixels, byte[] upsampled, int length);

}
