package de.keksuccino.persephone.media.video.av1.recon;

/**
 * Intra prediction exactly like the specification describes it: one pixel after the other, without any tricks. The tests compare the kernels with it. Predictions are plain arrays, row by row.<br>
 * One object is for one block. {@link #above} and {@link #left} are the arrays AboveRow and LeftCol, but their pixel {@code i} is at {@code ORIGIN + i}.
 */
final class IntraReference {

    static final int ORIGIN = 16;

    final int bitDepth;
    final int width;
    final int height;
    final int[] above;
    final int[] left;

    IntraReference(int bitDepth, int width, int height) {
        this.bitDepth = bitDepth;
        this.width = width;
        this.height = height;
        this.above = new int[ORIGIN + (2 * (width + height)) + 2];
        this.left = new int[ORIGIN + (2 * (width + height)) + 2];
    }

    static int round2(int value, int bits) {
        return (bits == 0) ? value : ((value + (1 << (bits - 1))) >> bits);
    }

    static int round2Signed(int value, int bits) {
        return (value >= 0) ? round2(value, bits) : -round2(-value, bits);
    }

    int clip1(int value) {
        return Math.max(0, Math.min(value, (1 << this.bitDepth) - 1));
    }

    interface Pixel {

        int get(int x, int y);

    }

    private int[] create(Pixel pixel) {
        int[] prediction = new int[this.width * this.height];
        for (int y = 0; y < this.height; y++) {
            for (int x = 0; x < this.width; x++) prediction[(y * this.width) + x] = pixel.get(x, y);
        }
        return prediction;
    }

    private int above(int x) {
        return this.above[ORIGIN + x];
    }

    private int left(int y) {
        return this.left[ORIGIN + y];
    }

    int[] vertical() {
        return this.create((x, y) -> this.above(x));
    }

    int[] horizontal() {
        return this.create((x, y) -> this.left(y));
    }

    /** The DC intra prediction process (section 7.11.2.5). */
    int[] dc(boolean haveAbove, boolean haveLeft) {
        int sum = 0;
        int count = (haveAbove ? this.width : 0) + (haveLeft ? this.height : 0);
        for (int x = 0; haveAbove && (x < this.width); x++) sum += this.above(x);
        for (int y = 0; haveLeft && (y < this.height); y++) sum += this.left(y);
        int average = (count == 0) ? (1 << (this.bitDepth - 1)) : ((sum + (count >> 1)) / count);
        return this.create((x, y) -> average);
    }

    /** The basic intra prediction process (section 7.11.2.2). */
    int[] paeth() {
        return this.create((x, y) -> {
            int base = this.above(x) + this.left(y) - this.above(-1);
            int distanceLeft = Math.abs(base - this.left(y));
            int distanceTop = Math.abs(base - this.above(x));
            int distanceTopLeft = Math.abs(base - this.above(-1));
            if ((distanceLeft <= distanceTop) && (distanceLeft <= distanceTopLeft)) return this.left(y);
            return (distanceTop <= distanceTopLeft) ? this.above(x) : this.above(-1);
        });
    }

    private static int smoothWeight(int size, int i) {
        return SmoothIntraPredictor.WEIGHTS[size - 4 + i];
    }

    // The smooth intra prediction process (section 7.11.2.6)

    private int smoothSumVertical(int x, int y) {
        int weight = smoothWeight(this.height, y);
        return (weight * this.above(x)) + ((256 - weight) * this.left(this.height - 1));
    }

    private int smoothSumHorizontal(int x, int y) {
        int weight = smoothWeight(this.width, x);
        return (weight * this.left(y)) + ((256 - weight) * this.above(this.width - 1));
    }

    int[] smooth() {
        return this.create((x, y) -> round2(this.smoothSumVertical(x, y) + this.smoothSumHorizontal(x, y), 9));
    }

    int[] smoothVertical() {
        return this.create((x, y) -> round2(this.smoothSumVertical(x, y), 8));
    }

    int[] smoothHorizontal() {
        return this.create((x, y) -> round2(this.smoothSumHorizontal(x, y), 8));
    }

    /** The recursive intra prediction process (section 7.11.2.3). */
    int[] recursive(int mode) {
        int width = this.width;
        int[] prediction = new int[width * this.height];
        int[] p = new int[7];
        for (int y = 0; y < this.height; y += 2) {
            for (int x = 0; x < width; x += 4) {
                for (int i = 0; i < 5; i++) {
                    if (y == 0) {
                        p[i] = this.above(x + i - 1);
                    } else if ((x == 0) && (i == 0)) {
                        p[i] = this.left(y - 1);
                    } else {
                        p[i] = prediction[((y - 1) * width) + x + i - 1];
                    }
                }
                for (int i = 5; i < 7; i++) p[i] = (x == 0) ? this.left(y + i - 5) : prediction[((y + i - 5) * width) + x - 1];
                for (int pixel = 0; pixel < 8; pixel++) {
                    int sum = 0;
                    for (int i = 0; i < 7; i++) sum += RecursiveIntraPredictor.TAPS[(((mode * 8) + pixel) * 7) + i] * p[i];
                    prediction[((y + (pixel >> 2)) * width) + x + (pixel & 3)] = this.clip1(round2Signed(sum, 4));
                }
            }
        }
        return prediction;
    }

    /**
     * The directional intra prediction process (section 7.11.2.4). It changes the edges.
     *
     * @param angle pAngle, not 90 or 180.
     * @param pixelsLeft How many pixels there are up to the right side of the frame ({@code maxX - x + 1}).
     * @param pixelsBelow The same for the bottom.
     * @param filterType If a neighbor block uses a smooth mode.
     */
    int[] directional(int angle, boolean haveAbove, boolean haveLeft, int pixelsLeft, int pixelsBelow, boolean filterEdges, boolean filterType) {
        int upsampleAbove = 0;
        int upsampleLeft = 0;
        if (filterEdges) {
            int size = this.width + this.height;
            if ((angle > 90) && (angle < 180) && (size >= 24)) {
                // The filter corner process (section 7.11.2.7)
                int corner = round2((this.left(0) * 5) + (this.above(-1) * 6) + (this.above(0) * 5), 4);
                this.above[ORIGIN - 1] = corner;
                this.left[ORIGIN - 1] = corner;
            }
            if (haveAbove) filterEdge(this.above, Math.min(this.width, pixelsLeft) + ((angle < 90) ? this.height : 0) + 1, filterStrength(size, filterType, Math.abs(angle - 90)));
            if (haveLeft) filterEdge(this.left, Math.min(this.height, pixelsBelow) + ((angle > 180) ? this.width : 0) + 1, filterStrength(size, filterType, Math.abs(angle - 180)));
            if (isUpsampled(size, filterType, Math.abs(angle - 90))) {
                upsampleAbove = 1;
                this.upsample(this.above, this.width + ((angle < 90) ? this.height : 0));
            }
            if (isUpsampled(size, filterType, Math.abs(angle - 180))) {
                upsampleLeft = 1;
                this.upsample(this.left, this.height + ((angle > 180) ? this.width : 0));
            }
        }
        int shiftAbove = upsampleAbove;
        int shiftLeft = upsampleLeft;
        if (angle < 90) {
            int step = DirectionalIntraPredictor.DERIVATIVES[angle];
            int last = (this.width + this.height - 1) << shiftAbove;
            return this.create((x, y) -> {
                int position = (y + 1) * step;
                int base = (position >> (6 - shiftAbove)) + (x << shiftAbove);
                return (base < last) ? mix(this.above, base, position << shiftAbove) : this.above(last);
            });
        }
        if (angle > 180) {
            int step = DirectionalIntraPredictor.DERIVATIVES[270 - angle];
            return this.create((x, y) -> {
                int position = (x + 1) * step;
                return mix(this.left, (position >> (6 - shiftLeft)) + (y << shiftLeft), position << shiftLeft);
            });
        }
        int stepX = DirectionalIntraPredictor.DERIVATIVES[180 - angle];
        int stepY = DirectionalIntraPredictor.DERIVATIVES[angle - 90];
        return this.create((x, y) -> {
            int position = (x << 6) - ((y + 1) * stepX);
            int base = position >> (6 - shiftAbove);
            if (base >= -(1 << shiftAbove)) return mix(this.above, base, position << shiftAbove);
            position = (y << 6) - ((x + 1) * stepY);
            return mix(this.left, position >> (6 - shiftLeft), position << shiftLeft);
        });
    }

    private static int mix(int[] edge, int base, int position) {
        int shift = (position >> 1) & 31;
        return round2((edge[ORIGIN + base] * (32 - shift)) + (edge[ORIGIN + base + 1] * shift), 5);
    }

    /** The intra edge filter strength selection process (section 7.11.2.9). */
    private static int filterStrength(int size, boolean filterType, int d) {
        if (!filterType) {
            if (size <= 8) return (d >= 56) ? 1 : 0;
            if (size <= 16) return (d >= 40) ? 1 : 0;
            if (size <= 24) return (d >= 32) ? 3 : (d >= 16) ? 2 : (d >= 8) ? 1 : 0;
            if (size <= 32) return (d >= 32) ? 3 : (d >= 4) ? 2 : 1;
            return 3;
        }
        if (size <= 8) return (d >= 64) ? 2 : (d >= 40) ? 1 : 0;
        if (size <= 16) return (d >= 48) ? 2 : (d >= 20) ? 1 : 0;
        if (size <= 24) return (d >= 4) ? 3 : 0;
        return 3;
    }

    /** The intra edge upsample selection process (section 7.11.2.10). */
    private static boolean isUpsampled(int size, boolean filterType, int d) {
        return (d > 0) && (d < 40) && (size <= (filterType ? 8 : 16));
    }

    /** The intra edge filter process (section 7.11.2.12). */
    private static void filterEdge(int[] pixels, int size, int strength) {
        if (strength == 0) return;
        int[] kernel = new int[][] {{0, 4, 8, 4, 0}, {0, 5, 6, 5, 0}, {2, 4, 4, 4, 2}}[strength - 1];
        int[] edge = new int[size];
        System.arraycopy(pixels, ORIGIN - 1, edge, 0, size);
        for (int i = 1; i < size; i++) {
            int sum = 0;
            for (int j = 0; j < 5; j++) sum += kernel[j] * edge[Math.max(0, Math.min(i - 2 + j, size - 1))];
            pixels[ORIGIN + i - 1] = (sum + 8) >> 4;
        }
    }

    /** The intra edge upsample process (section 7.11.2.11). */
    private void upsample(int[] pixels, int count) {
        int[] copy = new int[count + 3];
        System.arraycopy(pixels, ORIGIN - 1, copy, 1, count + 1);
        copy[0] = copy[1];
        copy[count + 2] = copy[count + 1];
        pixels[ORIGIN - 2] = copy[0];
        for (int i = 0; i < count; i++) {
            pixels[ORIGIN + (2 * i) - 1] = this.clip1(round2((9 * copy[i + 1]) + (9 * copy[i + 2]) - copy[i] - copy[i + 3], 4));
            pixels[ORIGIN + (2 * i)] = copy[i + 2];
        }
    }

    /**
     * The predict chroma from luma process (section 7.11.5).
     *
     * @param luma All luma pixels of the block.
     * @param maxLumaWidth How many of them exist (MaxLumaW, but relative to the block).
     */
    int[] chromaFromLuma(Pixel luma, int shiftX, int shiftY, int maxLumaWidth, int maxLumaHeight, int alpha, int dc) {
        int[] values = this.create((x, y) -> {
            int lumaX = Math.min(x << shiftX, maxLumaWidth - (1 << shiftX));
            int lumaY = Math.min(y << shiftY, maxLumaHeight - (1 << shiftY));
            int sum = 0;
            for (int dy = 0; dy <= shiftY; dy++) {
                for (int dx = 0; dx <= shiftX; dx++) sum += luma.get(lumaX + dx, lumaY + dy);
            }
            return sum << (3 - shiftX - shiftY);
        });
        int sum = 0;
        for (int value : values) sum += value;
        int average = round2(sum, Integer.numberOfTrailingZeros(values.length));
        return this.create((x, y) -> this.clip1(dc + round2Signed(alpha * (values[(y * this.width) + x] - average), 6)));
    }

}
