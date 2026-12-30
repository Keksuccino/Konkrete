package de.keksuccino.persephone.media.video.av1.filter;

import java.util.Arrays;

import static de.keksuccino.persephone.media.util.ByteAccess.LONGS;

/**
 * Finds the direction that the edges in a block run along, so {@link CdefFilter} can filter along them (the CDEF direction process, section 7.15.2 of the specification). One object per thread, because it has
 * scratch memory.<br><br>
 *
 * For each of the 8 directions, it adds up the pixels of every line that runs in this direction. The squares of these sums, multiplied with a weight for the length of the line, are the cost of the direction. The
 * cost is high if the pixels on every line are similar, but the lines differ from each other. So unlike the name suggests, <b>the direction with the highest cost is the best one</b>.<br><br>
 *
 * It handles many blocks at once: every array has one int per block, and all loops go over the blocks. That's a lot faster than one block after the other, because the JIT compiler turns such loops into vector
 * instructions, as long as they use very few arrays.<br><br>
 *
 * Every line has a twin with the same length: the one at its place after turning the block by 180 degrees. So every int holds a pixel of the upper 4 rows in its lower half, and the pixel that it swaps places with
 * in its upper half, for example the pixels (0, 1) and (7, 6). Adding up the ints of the pixels on a line gives the sum of the line in the lower half, and the one of its twin in the upper half. That's half of the
 * work. A line can also have pixels in the lower 4 rows. These are in the upper halves of the ints on its twin, so {@link #turn} swaps the halves of these ints first.<br><br>
 *
 * The specification subtracts 128 from all pixels. That changes the costs of all directions by the same amount, and only differences between costs matter, so this class leaves it out. Every cost still fits into 32
 * bits then (without a sign), and all sums of pixels into 16 bits. With more than 8 bits per pixel, only the highest 8 bits count.
 */
final class CdefDirection {

    /** Number of blocks that get handled at once. */
    private static final int CAPACITY = 256;
    private static final int LOW = 0xFFFF;

    private final int bitDepth;
    // For each of the upper 4 rows, the pixels 0 to 3 and 4 to 7 as bytes. After that the pixels that they swap places with, in the same order
    private final int[][] halves = new int[8][CAPACITY];
    private final int[][] oppositeHalves = new int[8][CAPACITY];
    /** The pixels of the upper 4 rows with their opposite pixels: {@code pixels[row][column]}. */
    private final int[][][] pixels = new int[4][8][CAPACITY];
    /** The sums of two pixels next to each other: {@code pairs[row][column / 2]}. */
    private final int[][][] pairs = new int[4][4][CAPACITY];
    /** The sums of two pixels above each other: {@code columnPairs[row / 2][column]}. */
    private final int[][][] columnPairs = new int[2][8][CAPACITY];
    // The same arrays with the columns from right to left. The directions 3, 4 and 5 are the mirrored directions 1, 0 and 7
    private final int[][][] flippedPixels = new int[4][8][];
    private final int[][][] flippedPairs = new int[4][4][];
    private final int[][][] flippedColumnPairs = new int[2][8][];
    private final int[][] costs = new int[8][CAPACITY];

    /**
     * @param bitDepth Bits per pixel.
     */
    CdefDirection(int bitDepth) {
        this.bitDepth = bitDepth;
        flip(this.pixels, this.flippedPixels);
        flip(this.pairs, this.flippedPairs);
        flip(this.columnPairs, this.flippedColumnPairs);
    }

    private static void flip(int[][][] source, int[][][] target) {
        for (int row = 0; row < source.length; row++) {
            for (int column = 0; column < source[row].length; column++) target[row][column] = source[row][source[row].length - 1 - column];
        }
    }

    /**
     * Finds the directions of luma blocks. All of their pixels have to be inside of the picture.
     *
     * @param source {@link CdefSource#pixels} with the luma pixels, for the bit depth of this object.
     * @param positions The index of the first pixel of every block.
     * @param results Gets one int per block. The lowest 3 bits are the direction (yDir), and the bits above it are the variance (var), which tells how clear the direction is.
     */
    void find(byte[] source, int[] positions, int count, int[] results) {
        for (int start = 0; start < count; start += CAPACITY) {
            int size = Math.min(CAPACITY, count - start);
            this.load(source, positions, start, size);
            addSteepLines(this.pixels, this.costs[0], size);
            addFlatLines(this.pairs, this.costs[1], size);
            addRows(this.pairs, this.costs[2], size);
            addFlatLines(this.flippedPairs, this.costs[3], size);
            addSteepLines(this.flippedPixels, this.costs[4], size);
            addColumnLines(this.flippedColumnPairs, this.costs[5], size);
            addColumns(this.columnPairs, this.costs[6], size);
            addColumnLines(this.columnPairs, this.costs[7], size);
            chooseDirections(this.costs, results, start, size);
        }
    }

    private void load(byte[] source, int[] positions, int start, int count) {
        for (int row = 0; row < 4; row++) {
            int[] left = this.halves[row * 2];
            int[] right = this.halves[(row * 2) + 1];
            int[] oppositeLeft = this.oppositeHalves[row * 2];
            int[] oppositeRight = this.oppositeHalves[(row * 2) + 1];
            if (this.bitDepth == 8) {
                loadRows(source, positions, start, row * ByteCdefSource.STRIDE, (7 - row) * ByteCdefSource.STRIDE, left, right, oppositeLeft, oppositeRight, count);
            } else {
                loadShortRows(source, positions, start, row * ShortCdefSource.STRIDE, (7 - row) * ShortCdefSource.STRIDE, left, right, oppositeLeft, oppositeRight, count, this.bitDepth - 8);
            }
            for (int half = 0; half < 2; half++) {
                int[][] target = this.pixels[row];
                splitFirst(this.halves[(row * 2) + half], this.oppositeHalves[(row * 2) + half], target[half * 4], target[(half * 4) + 1], this.pairs[row][half * 2], count);
                splitSecond(this.halves[(row * 2) + half], this.oppositeHalves[(row * 2) + half], target[(half * 4) + 2], target[(half * 4) + 3], this.pairs[row][(half * 2) + 1], count);
            }
        }
        for (int row = 0; row < 2; row++) {
            for (int column = 0; column < 8; column += 2) {
                addPairs(this.pixels[row * 2][column], this.pixels[(row * 2) + 1][column], this.pixels[row * 2][column + 1], this.pixels[(row * 2) + 1][column + 1], this.columnPairs[row][column], this.columnPairs[row][column + 1], count);
            }
        }
    }

    private static void loadRows(byte[] source, int[] positions, int start, int offset, int oppositeOffset, int[] left, int[] right, int[] oppositeLeft, int[] oppositeRight, int count) {
        for (int i = 0; i < count; i++) {
            long row = (long) LONGS.get(source, positions[start + i] + offset);
            long opposite = Long.reverseBytes((long) LONGS.get(source, positions[start + i] + oppositeOffset));
            left[i] = (int) row;
            right[i] = (int) (row >>> 32);
            oppositeLeft[i] = (int) opposite;
            oppositeRight[i] = (int) (opposite >>> 32);
        }
    }

    /** The same as {@link #loadRows} for pixels with two bytes. The shift removes all bits below the highest 8. */
    private static void loadShortRows(byte[] source, int[] positions, int start, int offset, int oppositeOffset, int[] left, int[] right, int[] oppositeLeft, int[] oppositeRight, int count, int shift) {
        for (int i = 0; i < count; i++) {
            int position = positions[start + i] + offset;
            left[i] = pack((long) LONGS.get(source, position) >>> shift);
            right[i] = pack((long) LONGS.get(source, position + 8) >>> shift);
            position = positions[start + i] + oppositeOffset;
            oppositeLeft[i] = Integer.reverseBytes(pack((long) LONGS.get(source, position + 8) >>> shift));
            oppositeRight[i] = Integer.reverseBytes(pack((long) LONGS.get(source, position) >>> shift));
        }
    }

    /** Moves the lowest 8 bits of the four 16-bit lanes into an int. */
    private static int pack(long pixels) {
        long value = pixels & CdefLanes.EVEN;
        value = (value | (value >>> 8)) & 0x0000FFFF0000FFFFL;
        return (int) (value | (value >>> 16));
    }

    /** Splits the bytes 0 and 1 of the upper rows and their opposite pixels into ints with one pixel of both, and adds them up. */
    private static void splitFirst(int[] bytes, int[] opposite, int[] pixels0, int[] pixels1, int[] pairs, int count) {
        for (int i = 0; i < count; i++) {
            int first = (bytes[i] & 0xFF) | ((opposite[i] & 0xFF) << 16);
            int second = ((bytes[i] >>> 8) & 0xFF) | ((opposite[i] << 8) & 0xFF0000);
            pixels0[i] = first;
            pixels1[i] = second;
            pairs[i] = first + second;
        }
    }

    /** The same for the bytes 2 and 3. */
    private static void splitSecond(int[] bytes, int[] opposite, int[] pixels2, int[] pixels3, int[] pairs, int count) {
        for (int i = 0; i < count; i++) {
            int first = ((bytes[i] >>> 16) & 0xFF) | (opposite[i] & 0xFF0000);
            int second = (bytes[i] >>> 24) | ((opposite[i] >>> 8) & 0xFF0000);
            pixels2[i] = first;
            pixels3[i] = second;
            pairs[i] = first + second;
        }
    }

    private static void addPairs(int[] a0, int[] a1, int[] b0, int[] b1, int[] sumsA, int[] sumsB, int count) {
        for (int i = 0; i < count; i++) {
            sumsA[i] = a0[i] + a1[i];
            sumsB[i] = b0[i] + b1[i];
        }
    }

    /** Swaps the sums of a line and its twin. */
    private static int turn(int lines) {
        return (lines << 16) | (lines >>> 16);
    }

    /** The sum of the squares of a line and its twin. */
    private static int square(int lines) {
        int first = lines & LOW;
        int second = lines >>> 16;
        return (first * first) + (second * second);
    }

    /** The square of the line in the middle. It's its own twin, so each half of the int has the sum of one half of the line. */
    private static int squareMiddle(int line) {
        int sum = (line & LOW) + (line >>> 16);
        return sum * sum;
    }

    // Every direction is a sum of loops that calculate the costs of one to three lines. More lines per loop would be too many arrays for the JIT compiler. The digits in the names of the parameters are the row and
    // the column. The weights are the values of Div_Table for the length of the lines

    /** Lines with {@code row + column = n}. */
    private static void addSteepLines(int[][][] p, int[] cost, int count) {
        startWithLines012(p[0][0], p[0][1], p[1][0], p[0][2], p[1][1], p[2][0], cost, count, 840, 420, 280);
        addLine(p[0][3], p[1][2], p[2][1], p[3][0], cost, count, 210);
        addSteepLine4(p[0][4], p[1][3], p[2][2], p[3][1], p[3][7], cost, count);
        addSteepLine5(p[0][5], p[1][4], p[2][3], p[3][2], p[2][7], p[3][6], cost, count);
        addSteepLine6(p[0][6], p[1][5], p[2][4], p[3][3], p[1][7], p[2][6], p[3][5], cost, count);
        addSteepLine7(p[0][7], p[1][6], p[2][5], p[3][4], cost, count);
    }

    private static void addSteepLine4(int[] p04, int[] p13, int[] p22, int[] p31, int[] p37, int[] cost, int count) {
        for (int i = 0; i < count; i++) {
            cost[i] += square(p04[i] + p13[i] + p22[i] + p31[i] + turn(p37[i])) * 168;
        }
    }

    private static void addSteepLine5(int[] p05, int[] p14, int[] p23, int[] p32, int[] p27, int[] p36, int[] cost, int count) {
        for (int i = 0; i < count; i++) {
            cost[i] += square(p05[i] + p14[i] + p23[i] + p32[i] + turn(p27[i] + p36[i])) * 140;
        }
    }

    private static void addSteepLine6(int[] p06, int[] p15, int[] p24, int[] p33, int[] p17, int[] p26, int[] p35, int[] cost, int count) {
        for (int i = 0; i < count; i++) {
            cost[i] += square(p06[i] + p15[i] + p24[i] + p33[i] + turn(p17[i] + p26[i] + p35[i])) * 120;
        }
    }

    private static void addSteepLine7(int[] p07, int[] p16, int[] p25, int[] p34, int[] cost, int count) {
        for (int i = 0; i < count; i++) {
            cost[i] += squareMiddle(p07[i] + p16[i] + p25[i] + p34[i]) * 105;
        }
    }

    /** Lines with {@code row + column / 2 = n}. */
    private static void addFlatLines(int[][][] s, int[] cost, int count) {
        startWithLines012(s[0][0], s[0][1], s[1][0], s[0][2], s[1][1], s[2][0], cost, count, 420, 210, 140);
        addLine(s[0][3], s[1][2], s[2][1], s[3][0], cost, count, 105);
        addFlatLine4(s[1][3], s[2][2], s[3][1], s[3][3], cost, count);
        addMiddleLine(s[2][3], s[3][2], cost, count);
    }

    private static void addFlatLine4(int[] s13, int[] s22, int[] s31, int[] s33, int[] cost, int count) {
        for (int i = 0; i < count; i++) {
            cost[i] += square(s13[i] + s22[i] + s31[i] + turn(s33[i])) * 105;
        }
    }

    /** Lines with {@code row / 2 + column = n}. */
    private static void addColumnLines(int[][][] c, int[] cost, int count) {
        startWithColumnLines012(c[0][0], c[0][1], c[1][0], c[0][2], c[1][1], c[1][7], cost, count);
        addTurnedLine(c[0][3], c[1][2], c[0][7], c[1][6], cost, count);
        addTurnedLine(c[0][4], c[1][3], c[0][6], c[1][5], cost, count);
        addMiddleLine(c[0][5], c[1][4], cost, count);
    }

    private static void startWithColumnLines012(int[] c00, int[] c01, int[] c10, int[] c02, int[] c11, int[] c17, int[] cost, int count) {
        for (int i = 0; i < count; i++) {
            cost[i] = (square(c00[i]) * 420) + (square(c01[i] + c10[i]) * 210) + (square(c02[i] + c11[i] + turn(c17[i])) * 140);
        }
    }

    private static void addRows(int[][][] s, int[] cost, int count) {
        Arrays.fill(cost, 0, count, 0);
        for (int row = 0; row < 4; row++) {
            addLine(s[row][0], s[row][1], s[row][2], s[row][3], cost, count, 105);
        }
    }

    private static void addColumns(int[][][] c, int[] cost, int count) {
        Arrays.fill(cost, 0, count, 0);
        for (int column = 0; column < 4; column++) {
            addTurnedLine(c[0][column], c[1][column], c[0][7 - column], c[1][7 - column], cost, count);
        }
    }

    /** The first 3 lines of a direction, with their weights. They overwrite the costs of the last blocks. */
    private static void startWithLines012(int[] p00, int[] p01, int[] p10, int[] p02, int[] p11, int[] p20, int[] cost, int count, int weight0, int weight1, int weight2) {
        for (int i = 0; i < count; i++) {
            cost[i] = (square(p00[i]) * weight0) + (square(p01[i] + p10[i]) * weight1) + (square(p02[i] + p11[i] + p20[i]) * weight2);
        }
    }

    private static void addLine(int[] a, int[] b, int[] c, int[] d, int[] cost, int count, int weight) {
        for (int i = 0; i < count; i++) {
            cost[i] += square(a[i] + b[i] + c[i] + d[i]) * weight;
        }
    }

    /** A line with 8 pixels, where the last two arrays are on its twin. */
    private static void addTurnedLine(int[] a, int[] b, int[] c, int[] d, int[] cost, int count) {
        for (int i = 0; i < count; i++) {
            cost[i] += square(a[i] + b[i] + turn(c[i] + d[i])) * 105;
        }
    }

    /** The line with 8 pixels that is its own twin. */
    private static void addMiddleLine(int[] a, int[] b, int[] cost, int count) {
        for (int i = 0; i < count; i++) {
            cost[i] += squareMiddle(a[i] + b[i]) * 105;
        }
    }

    private static void chooseDirections(int[][] costs, int[] results, int start, int count) {
        int[] costs0 = costs[0], costs1 = costs[1], costs2 = costs[2], costs3 = costs[3], costs4 = costs[4], costs5 = costs[5], costs6 = costs[6], costs7 = costs[7];
        for (int i = 0; i < count; i++) {
            long best = Math.max(rank(costs0[i], 0), rank(costs1[i], 1));
            best = Math.max(best, rank(costs2[i], 2));
            best = Math.max(best, rank(costs3[i], 3));
            best = Math.max(best, rank(costs4[i], 4));
            best = Math.max(best, rank(costs5[i], 5));
            best = Math.max(best, rank(costs6[i], 6));
            best = Math.max(best, rank(costs7[i], 7));
            int direction = 7 - (int) (best & 7L);
            long orthogonal = costs[(direction + 4) & 7][i] & 0xFFFFFFFFL;
            results[start + i] = ((int) (((best >>> 3) - orthogonal) >> 10) << 3) | direction;
        }
    }

    private static long rank(int cost, int direction) {
        return ((cost & 0xFFFFFFFFL) << 3) | (7 - direction);
    }

}
