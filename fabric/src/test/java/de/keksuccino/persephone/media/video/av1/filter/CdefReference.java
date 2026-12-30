package de.keksuccino.persephone.media.video.av1.filter;

import de.keksuccino.persephone.media.video.av1.header.FrameHeader;
import org.jetbrains.annotations.NotNull;

/**
 * CDEF exactly like section 7.15 of the specification describes it, pixel by pixel. The names are the ones of the specification.
 */
final class CdefReference {

    private static final int[][][] CDEF_DIRECTIONS = {{{-1, 1}, {-2, 2}}, {{0, 1}, {-1, 2}}, {{0, 1}, {0, 2}}, {{0, 1}, {1, 2}}, {{1, 1}, {2, 2}}, {{1, 0}, {2, 1}}, {{1, 0}, {2, 0}}, {{1, 0}, {2, -1}}};
    private static final int[] CDEF_UV_DIR_422 = {7, 0, 2, 4, 5, 6, 6, 6};
    private static final int[] DIV_TABLE = {0, 840, 420, 280, 210, 168, 140, 120, 105};
    private static final int[][] CDEF_PRI_TAPS = {{4, 2}, {3, 3}};
    private static final int[] CDEF_SEC_TAPS = {2, 1};

    private final TestFrame test;
    private final int coeffShift;
    private final int[][][] currFrame;
    private final int[][][] cdefFrame;

    private CdefReference(TestFrame test) {
        this.test = test;
        this.coeffShift = test.format.bitDepth() - 8;
        this.currFrame = new int[test.format.numPlanes()][][];
        this.cdefFrame = new int[test.format.numPlanes()][][];
        for (int plane = 0; plane < this.currFrame.length; plane++) {
            this.currFrame[plane] = test.read(plane);
            this.cdefFrame[plane] = test.read(plane);
        }
    }

    /** Returns the filtered planes and doesn't change the frame. */
    static int @NotNull [][][] filter(@NotNull TestFrame test) {
        CdefReference reference = new CdefReference(test);
        if (!test.frame.cdef.isUsed()) return reference.cdefFrame;
        for (int row = 0; row < (test.header.miRows / 2); row++) {
            for (int column = 0; column < (test.header.miCols / 2); column++) {
                int index = test.frame.cdef.getIndex(row >> 3, column >> 3);
                boolean coded = ((test.frame.cdef.getCoded(row >> 3, column >> 3) >>> (((row & 7) * 8) + (column & 7))) & 1L) != 0L;
                if ((index >= 0) && coded) reference.filterBlock(row, column, index);
            }
        }
        return reference.cdefFrame;
    }

    private void filterBlock(int row, int column, int idx) {
        FrameHeader header = this.test.header;
        int[] found = this.findDirection(row * 8, column * 8);
        int yDir = found[0];
        int var = found[1];
        int priStr = header.cdefYPriStrength[idx] << this.coeffShift;
        int secStr = header.cdefYSecStrength[idx] << this.coeffShift;
        int dir = (priStr == 0) ? 0 : yDir;
        int varStr = ((var >> 6) != 0) ? Math.min(floorLog2(var >> 6), 12) : 0;
        priStr = (var != 0) ? (((priStr * (4 + varStr)) + 8) >> 4) : 0;
        this.filterPlane(0, row, column, priStr, secStr, header.cdefDamping + this.coeffShift, dir);
        priStr = header.cdefUvPriStrength[idx] << this.coeffShift;
        secStr = header.cdefUvSecStrength[idx] << this.coeffShift;
        boolean is422 = (this.test.format.chromaShiftX() == 1) && (this.test.format.chromaShiftY() == 0);
        dir = (priStr == 0) ? 0 : is422 ? CDEF_UV_DIR_422[yDir] : yDir;
        for (int plane = 1; plane < this.currFrame.length; plane++) {
            this.filterPlane(plane, row, column, priStr, secStr, header.cdefDamping + this.coeffShift - 1, dir);
        }
    }

    /** The CDEF direction process, section 7.15.2. Returns yDir and var. */
    private int[] findDirection(int y0, int x0) {
        int[] cost = new int[8];
        int[][] partial = new int[8][15];
        for (int i = 0; i < 8; i++) {
            for (int j = 0; j < 8; j++) {
                int x = (this.currFrame[0][y0 + i][x0 + j] >> this.coeffShift) - 128;
                partial[0][i + j] += x;
                partial[1][i + (j / 2)] += x;
                partial[2][i] += x;
                partial[3][3 + i - (j / 2)] += x;
                partial[4][7 + i - j] += x;
                partial[5][3 - (i / 2) + j] += x;
                partial[6][j] += x;
                partial[7][(i / 2) + j] += x;
            }
        }
        for (int i = 0; i < 8; i++) {
            cost[2] += partial[2][i] * partial[2][i];
            cost[6] += partial[6][i] * partial[6][i];
        }
        cost[2] *= DIV_TABLE[8];
        cost[6] *= DIV_TABLE[8];
        for (int i = 0; i < 7; i++) {
            cost[0] += ((partial[0][i] * partial[0][i]) + (partial[0][14 - i] * partial[0][14 - i])) * DIV_TABLE[i + 1];
            cost[4] += ((partial[4][i] * partial[4][i]) + (partial[4][14 - i] * partial[4][14 - i])) * DIV_TABLE[i + 1];
        }
        cost[0] += partial[0][7] * partial[0][7] * DIV_TABLE[8];
        cost[4] += partial[4][7] * partial[4][7] * DIV_TABLE[8];
        for (int i = 1; i < 8; i += 2) {
            for (int j = 0; j < 5; j++) cost[i] += partial[i][3 + j] * partial[i][3 + j];
            cost[i] *= DIV_TABLE[8];
            for (int j = 0; j < 3; j++) cost[i] += ((partial[i][j] * partial[i][j]) + (partial[i][10 - j] * partial[i][10 - j])) * DIV_TABLE[(2 * j) + 2];
        }
        int bestCost = 0;
        int yDir = 0;
        for (int d = 0; d < 8; d++) {
            if (cost[d] > bestCost) {
                bestCost = cost[d];
                yDir = d;
            }
        }
        return new int[]{yDir, (bestCost - cost[(yDir + 4) & 7]) >> 10};
    }

    /** The CDEF filter process, section 7.15.3. */
    private void filterPlane(int plane, int row, int column, int priStr, int secStr, int damping, int dir) {
        int w = 8 >> this.test.format.shiftX(plane);
        int h = 8 >> this.test.format.shiftY(plane);
        int[][] source = this.currFrame[plane];
        for (int y = row * h; y < ((row + 1) * h); y++) {
            for (int x = column * w; x < ((column + 1) * w); x++) {
                int pixel = source[y][x];
                int sum = 0;
                int max = pixel;
                int min = pixel;
                for (int k = 0; k < 2; k++) {
                    for (int sign = -1; sign <= 1; sign += 2) {
                        for (int dirOff = -2; dirOff <= 2; dirOff += 2) {
                            int[] offset = CDEF_DIRECTIONS[(dir + dirOff) & 7][k];
                            int tapY = y + (sign * offset[0]);
                            int tapX = x + (sign * offset[1]);
                            // CdefAvailable
                            if ((tapY < 0) || (tapX < 0) || (tapY >= source.length) || (tapX >= source[0].length)) continue;
                            int p = source[tapY][tapX];
                            sum += (dirOff == 0) ? (CDEF_PRI_TAPS[(priStr >> this.coeffShift) & 1][k] * constrain(p - pixel, priStr, damping)) : (CDEF_SEC_TAPS[k] * constrain(p - pixel, secStr, damping));
                            max = Math.max(p, max);
                            min = Math.min(p, min);
                        }
                    }
                }
                this.cdefFrame[plane][y][x] = Math.max(min, Math.min(max, pixel + ((8 + sum - ((sum < 0) ? 1 : 0)) >> 4)));
            }
        }
    }

    private static int constrain(int diff, int threshold, int damping) {
        if (threshold == 0) return 0;
        int dampingAdj = Math.max(0, damping - floorLog2(threshold));
        int size = Math.max(0, Math.min(Math.abs(diff), threshold - (Math.abs(diff) >> dampingAdj)));
        return (diff < 0) ? -size : size;
    }

    private static int floorLog2(int x) {
        return 31 - Integer.numberOfLeadingZeros(x);
    }

}
