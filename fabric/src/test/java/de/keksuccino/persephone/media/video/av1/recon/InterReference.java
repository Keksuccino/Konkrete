package de.keksuccino.persephone.media.video.av1.recon;

/**
 * Inter prediction exactly like the specification describes it: one pixel after the other, without any tricks. The tests compare the kernels with it. Pixels, predictions and masks are plain arrays, row by row.
 */
final class InterReference {

    final int bitDepth;
    /** The rounding variables of section 7.11.3.2 that don't depend on the block. InterPostRound is the one for compound blocks. */
    private final int interRound0;
    final int interPostRound;

    InterReference(int bitDepth) {
        this.bitDepth = bitDepth;
        this.interRound0 = (bitDepth == 12) ? 5 : 3;
        this.interPostRound = 14 - (this.interRound0 + 7);
    }

    private int interRound1(boolean compound) {
        if (compound) return 7;
        return (this.bitDepth == 12) ? 9 : 11;
    }

    static int round2(int value, int bits) {
        return (bits == 0) ? value : ((value + (1 << (bits - 1))) >> bits);
    }

    int clip1(int value) {
        return Math.max(0, Math.min(value, (1 << this.bitDepth) - 1));
    }

    /**
     * The block inter prediction process (section 7.11.3.4), without the edges of the frame.
     *
     * @param position Index of the pixel at the whole-pixel position of the first pixel.
     * @param filterX The row of Subpel_Filters.
     * @param fractionX In units of 1/1024 pixels, like the steps.
     */
    int[] predict(int[] source, int position, int stride, int filterX, int fractionX, int stepX, int filterY, int fractionY, int stepY, int width, int height, boolean compound) {
        int rows = ((((height - 1) * stepY) + (1 << 10) - 1) >> 10) + 8;
        int[] intermediate = new int[(rows + 1) * width];
        for (int r = 0; r < rows; r++) {
            for (int c = 0; c < width; c++) {
                int p = fractionX + (stepX * c);
                int sum = 0;
                for (int t = 0; t < 8; t++) sum += subpelFilter(filterX, (p >> 6) & 15, t) * source[position + ((r - 3) * stride) + (p >> 10) + t - 3];
                intermediate[(r * width) + c] = round2(sum, this.interRound0);
            }
        }
        int[] prediction = new int[width * height];
        for (int r = 0; r < height; r++) {
            int p = fractionY + (stepY * r);
            for (int c = 0; c < width; c++) {
                int sum = 0;
                for (int t = 0; t < 8; t++) sum += subpelFilter(filterY, (p >> 6) & 15, t) * intermediate[(((p >> 10) + t) * width) + c];
                prediction[(r * width) + c] = round2(sum, this.interRound1(compound));
            }
        }
        return prediction;
    }

    static int subpelFilter(int filter, int fraction, int tap) {
        return 2 * SubpelFilters.COEFFICIENTS[(((filter * 16) + fraction) * 8) + tap];
    }

    /**
     * The block warp process (section 7.11.3.5) for one area of 8x8 pixels, without the edges of the frame.
     *
     * @param position Index of the pixel in the center of the area (ix4 and iy4).
     * @param fractionX Position of the center between two pixels (sx4), in units of 1/65536 pixels.
     */
    int[] warp(int[] source, int position, int stride, int fractionX, int fractionY, WarpModel model, boolean compound) {
        int[] intermediate = new int[15 * 8];
        for (int i1 = -7; i1 < 8; i1++) {
            for (int i2 = -4; i2 < 4; i2++) {
                int offset = round2(fractionX + (model.alpha * i2) + (model.beta * i1), 10) + 64;
                int sum = 0;
                for (int i3 = 0; i3 < 8; i3++) sum += PackedFilters.WARP_COEFFICIENTS[(offset * 8) + i3] * source[position + (i1 * stride) + i2 - 3 + i3];
                intermediate[((i1 + 7) * 8) + i2 + 4] = round2(sum, this.interRound0);
            }
        }
        int[] prediction = new int[8 * 8];
        for (int i1 = -4; i1 < 4; i1++) {
            for (int i2 = -4; i2 < 4; i2++) {
                int offset = round2(fractionY + (model.gamma * i2) + (model.delta * i1), 10) + 64;
                int sum = 0;
                for (int i3 = 0; i3 < 8; i3++) sum += PackedFilters.WARP_COEFFICIENTS[(offset * 8) + i3] * intermediate[((i1 + i3 + 4) * 8) + i2 + 4];
                prediction[((i1 + 4) * 8) + i2 + 4] = round2(sum, this.interRound1(compound));
            }
        }
        return prediction;
    }

    /** COMPOUND_AVERAGE (section 7.11.3.1). */
    int average(int first, int second) {
        return this.clip1(round2(first + second, 1 + this.interPostRound));
    }

    /** COMPOUND_DISTANCE (section 7.11.3.1). */
    int weighted(int first, int second, int weight) {
        return this.clip1(round2((first * weight) + (second * (16 - weight)), 4 + this.interPostRound));
    }

    /** The mask blend process (section 7.11.3.14) for compound blocks. */
    int masked(int first, int second, int weight) {
        return this.clip1(round2((first * weight) + (second * (64 - weight)), 6 + this.interPostRound));
    }

    /** The difference weight mask process (section 7.11.3.12). */
    int differenceWeight(int first, int second, boolean inverse) {
        int difference = round2(Math.abs(first - second), (this.bitDepth - 8) + this.interPostRound);
        int weight = Math.max(0, Math.min(64, 38 + (difference / 16)));
        return inverse ? (64 - weight) : weight;
    }

    /** The mask blend process for inter-intra blocks (section 7.11.3.14) and overlapped blending (section 7.11.3.10), which do the same with finished pixels. */
    static int blend(int pixel, int second, int weight) {
        return round2((second * weight) + (pixel * (64 - weight)), 6);
    }

}
