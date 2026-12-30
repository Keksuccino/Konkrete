package de.keksuccino.persephone.media.video.av1.filter;

import de.keksuccino.persephone.media.video.av1.Av1Constants;
import org.jetbrains.annotations.NotNull;

/**
 * Loop restoration exactly like section 7.17 of the specification describes it, pixel by pixel. The names are the ones of the specification. It doesn't know super resolution.
 */
final class RestorationReference {

    /** Sgr_Params: the radius and the strength of both passes. */
    private static final int[][] SGR_PARAMS = {{2, 12, 1, 4}, {2, 15, 1, 6}, {2, 18, 1, 8}, {2, 21, 1, 9}, {2, 24, 1, 10}, {2, 29, 1, 11}, {2, 36, 1, 12}, {2, 45, 1, 13}, {2, 56, 1, 14}, {2, 68, 1, 15}, {0, 0, 1, 5}, {0, 0, 1, 8}, {0, 0, 1, 11}, {0, 0, 1, 14}, {2, 30, 0, 0}, {2, 75, 0, 0}};

    private final int bitDepth;
    private final int[][] upscaledCurrFrame;
    private final int[][] upscaledCdefFrame;
    private final int[][] lrFrame;
    private final int planeEndX;
    private final int planeEndY;
    private int stripeStartY;
    private int stripeEndY;

    private RestorationReference(TestFrame test, int plane, int[][] deblocked) {
        this.bitDepth = test.format.bitDepth();
        this.upscaledCurrFrame = deblocked;
        this.upscaledCdefFrame = test.read(plane);
        this.lrFrame = test.read(plane);
        this.planeEndX = test.format.planeWidth(plane, test.header.upscaledWidth) - 1;
        this.planeEndY = test.format.planeHeight(plane, test.header.frameHeight) - 1;
    }

    /**
     * Returns the filtered plane and doesn't change the frame.
     *
     * @param deblocked The plane before CDEF. The rows around a stripe come from it.
     */
    static int @NotNull [][] filter(@NotNull TestFrame test, int plane, int @NotNull [][] deblocked) {
        RestorationReference reference = new RestorationReference(test, plane, deblocked);
        RestorationInfo info = test.frame.restoration;
        int subY = test.format.shiftY(plane);
        int unitSize = test.header.loopRestorationSize[plane];
        for (int y = 0; y <= reference.planeEndY; y++) {
            int lumaY = y << subY;
            int stripeNum = (lumaY + 8) / 64;
            reference.stripeStartY = (-8 + (stripeNum * 64)) >> subY;
            reference.stripeEndY = reference.stripeStartY + (64 >> subY) - 1;
            int unitRow = Math.min(info.unitRows(plane) - 1, ((lumaY + 8) >> subY) / unitSize);
            // The filter doesn't work with single pixels, but with parts of 2 rows. Their position in the stripe matters for the self-guided filter, and all stripes start at an even row
            if ((y & 1) != 0) continue;
            int h = Math.min(2, reference.planeEndY - y + 1);
            for (int unitCol = 0; unitCol < info.unitColumns(plane); unitCol++) {
                int x = unitCol * unitSize;
                int w = (unitCol == (info.unitColumns(plane) - 1)) ? (reference.planeEndX - x + 1) : unitSize;
                long unit = info.get(plane, unitRow, unitCol);
                int type = RestorationInfo.type(unit);
                if (type == Av1Constants.RESTORE_WIENER) reference.filterWiener(x, y, w, h, unit);
                else if (type == Av1Constants.RESTORE_SGRPROJ) reference.filterSelfGuided(x, y, w, h, RestorationInfo.parameter(unit, 0), RestorationInfo.parameter(unit, 1), RestorationInfo.parameter(unit, 2));
            }
        }
        return reference.lrFrame;
    }

    /** The wiener filter process, section 7.17.4. */
    private void filterWiener(int x, int y, int w, int h, long unit) {
        int interRound0 = (this.bitDepth == 12) ? 5 : 3;
        int interRound1 = (this.bitDepth == 12) ? 9 : 11;
        int[] vfilter = getFilter(unit, 0);
        int[] hfilter = getFilter(unit, 3);
        int offset = 1 << (this.bitDepth + 7 - interRound0 - 1);
        int limit = (1 << (this.bitDepth + 1 + 7 - interRound0)) - 1;
        int[][] intermediate = new int[h + 6][w];
        for (int r = 0; r < (h + 6); r++) {
            for (int c = 0; c < w; c++) {
                long s = 0;
                for (int t = 0; t < 7; t++) s += hfilter[t] * this.getSourceSample(x + c + t - 3, y + r - 3);
                intermediate[r][c] = Math.max(-offset, Math.min(limit - offset, (int) round2(s, interRound0)));
            }
        }
        for (int r = 0; r < h; r++) {
            for (int c = 0; c < w; c++) {
                long s = 0;
                for (int t = 0; t < 7; t++) s += vfilter[t] * intermediate[r + t][c];
                this.lrFrame[y + r][x + c] = Math.max(0, Math.min((1 << this.bitDepth) - 1, (int) round2(s, interRound1)));
            }
        }
    }

    /** The get filter process, section 7.17.5. The 3 parameters of the unit from the given one on are the coefficients. */
    static int @NotNull [] getFilter(long unit, int parameter) {
        int[] filter = new int[7];
        filter[3] = 128;
        for (int i = 0; i < 3; i++) {
            int c = RestorationInfo.parameter(unit, parameter + i);
            filter[i] = c;
            filter[6 - i] = c;
            filter[3] -= 2 * c;
        }
        return filter;
    }

    /** The self guided filter process, section 7.17.2. */
    private void filterSelfGuided(int x, int y, int w, int h, int set, int xqd0, int xqd1) {
        int w2 = (1 << 7) - xqd0 - xqd1;
        int[][] flt0 = this.filterBox(x, y, w, h, set, 0);
        int[][] flt1 = this.filterBox(x, y, w, h, set, 1);
        for (int i = 0; i < h; i++) {
            for (int j = 0; j < w; j++) {
                int u = this.upscaledCdefFrame[y + i][x + j] << 4;
                int v = xqd1 * u;
                v += xqd0 * ((flt0 != null) ? flt0[i][j] : u);
                v += w2 * ((flt1 != null) ? flt1[i][j] : u);
                this.lrFrame[y + i][x + j] = Math.max(0, Math.min((1 << this.bitDepth) - 1, (int) round2(v, 4 + 7)));
            }
        }
    }

    /** The box filter process, section 7.17.3. Returns NULL if the set doesn't use the pass. */
    private int[][] filterBox(int x, int y, int w, int h, int set, int pass) {
        int r = SGR_PARAMS[set][pass * 2];
        if (r == 0) return null;
        int eps = SGR_PARAMS[set][(pass * 2) + 1];
        int n = ((2 * r) + 1) * ((2 * r) + 1);
        int n2e = n * n * eps;
        int s = ((1 << 20) + (n2e / 2)) / n2e;
        int oneByN = ((1 << 12) + (n / 2)) / n;
        long[][] boxA = new long[h + 2][w + 2];
        long[][] boxB = new long[h + 2][w + 2];
        for (int i = -1; i < (h + 1); i++) {
            for (int j = -1; j < (w + 1); j++) {
                long a = 0;
                long b = 0;
                for (int dy = -r; dy <= r; dy++) {
                    for (int dx = -r; dx <= r; dx++) {
                        long c = this.getSourceSample(x + j + dx, y + i + dy);
                        a += c * c;
                        b += c;
                    }
                }
                a = round2(a, 2 * (this.bitDepth - 8));
                long d = round2(b, this.bitDepth - 8);
                long p = Math.max(0, (a * n) - (d * d));
                long z = round2(p * s, 20);
                long a2 = (z >= 255) ? 256 : (z == 0) ? 1 : (((z << 8) + (z / 2)) / (z + 1));
                boxA[i + 1][j + 1] = a2;
                boxB[i + 1][j + 1] = round2(((1 << 8) - a2) * b * oneByN, 12);
            }
        }
        int[][] result = new int[h][w];
        for (int i = 0; i < h; i++) {
            int shift = ((pass == 0) && ((i & 1) != 0)) ? 4 : 5;
            for (int j = 0; j < w; j++) {
                long a = 0;
                long b = 0;
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dx = -1; dx <= 1; dx++) {
                        int weight = (pass != 0) ? (((dx == 0) || (dy == 0)) ? 4 : 3) : (((i + dy) & 1) == 0) ? 0 : (dx == 0) ? 6 : 5;
                        a += weight * boxA[i + dy + 1][j + dx + 1];
                        b += weight * boxB[i + dy + 1][j + dx + 1];
                    }
                }
                long v = (a * this.upscaledCdefFrame[y + i][x + j]) + b;
                result[i][j] = (int) round2(v, 8 + shift - 4);
            }
        }
        return result;
    }

    /** The get source sample process, section 7.17.6. */
    private int getSourceSample(int x, int y) {
        x = Math.max(0, Math.min(this.planeEndX, x));
        y = Math.max(0, Math.min(this.planeEndY, y));
        if (y < this.stripeStartY) return this.upscaledCurrFrame[Math.max(this.stripeStartY - 2, y)][x];
        if (y > this.stripeEndY) return this.upscaledCurrFrame[Math.min(this.stripeEndY + 2, y)][x];
        return this.upscaledCdefFrame[y][x];
    }

    private static long round2(long value, int bits) {
        return (bits == 0) ? value : ((value + (1L << (bits - 1))) >> bits);
    }

}
