package de.keksuccino.persephone.media.subtitle.raster;

import de.keksuccino.persephone.media.video.decoder.pixel.ByteAccess;
import java.util.Arrays;

/**
 * Collects the edges that go through some rows of pixels, and turns them into the coverage of these pixels.<br><br>
 *
 * An edge covers everything at its right side: completely behind the last pixel that it touches, and partly inside of the pixels that it goes through. Edges that go down count positive, the ones that go up negative, so the sum is the
 * winding number. Only the difference from each pixel to the next one gets stored. That way, an edge only changes the few pixels that it touches, and everything between two edges has the same coverage and gets filled at once.<br><br>
 *
 * Nearly all shapes are so small that all of their rows fit into one band. Then every edge can simply be followed from its top to its bottom, in any order.
 */
final class CoverageBand {

    /** A coverage of 1 in the calculations is 1 shifted by this. The upper bits are free for up to 8192 overlapping shapes. */
    private static final int COVERAGE_BITS = 18;
    /** The covered height comes in 1/64 pixels. */
    private static final int HEIGHT_SHIFT = COVERAGE_BITS - EdgeList.FRACTION_BITS;
    private static final int OUTPUT_SHIFT = COVERAGE_BITS - 8;
    /** So many differences fit into the caches of a processor. Bands get as many rows as possible with it. */
    private static final int MAX_DIFFERENCES = 1 << 16;

    private int width;
    /** The difference of the coverage between each pixel and the one before, row by row. Rows have space for two more pixels, because edges in the last column also change the one after it. All of them are 0 between two bands. */
    private int[] differences = new int[0];
    /** The length of a row of {@link #differences}, a multiple of 8. */
    private int stride;
    /** One bit for every group of 8 pixels with differences in it. */
    private long[] touched = new long[0];
    /** The length of a row of {@link #touched}. */
    private int words;

    /**
     * Has to be called before the first band of a shape.
     *
     * @return How many rows a band has. Never more than the shape.
     */
    int setSize(int width, int height) {
        this.width = width;
        int groups = ((width + 1) >> 3) + 1;
        this.stride = groups * 8;
        this.words = (groups + 63) >> 6;
        int rows = Math.max(1, Math.min(height, MAX_DIFFERENCES / this.stride));
        if (this.differences.length < (this.stride * rows)) this.differences = new int[this.stride * rows];
        if (this.touched.length < (this.words * rows)) this.touched = new long[this.words * rows];
        return rows;
    }

    /**
     * Adds the part of an edge that is inside of the band. All numbers are 1/64 pixels, relative to the shape.
     *
     * @param y0 The edge must not be horizontal, so this has to be different from the other end.
     * @param top The first row of the band. It has to be a whole pixel.
     */
    void add(int x0, int y0, int x1, int y1, int top, int bottom) {
        int direction = 1;
        int start = y0;
        int end = y1;
        double position = x0 / (double) EdgeList.ONE;
        if (y0 > y1) {
            direction = -1;
            start = y1;
            end = y0;
            position = x1 / (double) EdgeList.ONE;
        }
        // Pixels to the right for every 1/64 pixel down
        double slope = (x1 - x0) / ((double) EdgeList.ONE * (y1 - y0));
        int y = Math.max(start, top);
        end = Math.min(end, bottom);
        double x = position + ((y - start) * slope);
        for (int row = (y - top) >> EdgeList.FRACTION_BITS; y < end; row++) {
            int nextY = Math.min(end, (y | (EdgeList.ONE - 1)) + 1);
            // Always calculated from the start, so errors don't add up
            double nextX = position + ((nextY - start) * slope);
            this.addPiece(row, x, nextX, (nextY - y) * direction);
            x = nextX;
            y = nextY;
        }
    }

    /**
     * Adds the piece of an edge that is inside of one row.<br>
     * Sloped edges get two samples per pixel instead of an exact integral. That's the same everywhere except for pixels where an edge only cuts off a small corner. They count as completely covered or as empty, up to a part of 1/32.
     * This is important for {@link MaskOperations#subtract}, which would turn nearly covered pixels inside of a shape into visible dots.
     *
     * @param x0 Where the piece starts and ends, in pixels. The order doesn't matter, and both can be outside of the row.
     * @param height The height of the piece in 1/64 pixels, negative if it goes up.
     */
    private void addPiece(int row, double x0, double x1, int height) {
        int full = height << HEIGHT_SHIFT;
        double extent = Math.abs(x1 - x0);
        if (extent > 1.0) {
            this.addWide(row, Math.min(x0, x1), extent, full);
            return;
        }
        // A steep edge is the same as two vertical ones with half of its height
        double center = (x0 + x1) * 0.5;
        double first = center - (extent * 0.25);
        double second = center + (extent * 0.25);
        if ((first >= 0.0) && ((int) first == (int) second)) {
            this.addVertical(row, center, full);
        } else {
            this.addVertical(row, first, full >> 1);
            this.addVertical(row, second, full - (full >> 1));
        }
    }

    private void addVertical(int row, double x, int height) {
        if (x >= this.width) return;
        x = Math.max(0.0, x);
        int column = (int) x;
        int right = (int) (height * (x - column));
        int position = (row * this.stride) + column;
        this.differences[position] += height - right;
        this.differences[position + 1] += right;
        this.touch(row, column);
        this.touch(row, column + 1);
    }

    /**
     * An edge that goes through several pixels, and rises a bit more in each of them.
     */
    private void addWide(int row, double start, double extent, int full) {
        if (start >= this.width) return;
        int column = Math.max(0, (int) start);
        int lastColumn = (int) Math.min(this.width - 1, start + extent);
        double slope = (0.5 * full) / extent;
        int coverage = 0;
        int offset = row * this.stride;
        for (; column <= lastColumn; column++) {
            double first = Math.max(0.0, Math.min(extent, column + 0.25 - start));
            double second = Math.max(0.0, Math.min(extent, column + 0.75 - start));
            int nextCoverage = (int) ((first + second) * slope);
            this.differences[offset + column] += nextCoverage - coverage;
            this.touch(row, column);
            coverage = nextCoverage;
        }
        this.differences[offset + column] += full - coverage;
        this.touch(row, column);
    }

    private void touch(int row, int column) {
        this.touched[(row * this.words) + (column >> 9)] |= 1L << (column >> 3);
    }

    /**
     * Writes a row, and makes it empty for the next band. Where nothing is covered, the pixels stay like they are. They are never smaller than before, so several shapes can go to the same row after another.
     */
    void write(int row, byte[] data, int offset) {
        int sum = 0;
        int column = 0;
        for (int word = 0; word < this.words; word++) {
            long bits = this.touched[(row * this.words) + word];
            if (bits == 0L) continue;
            this.touched[(row * this.words) + word] = 0L;
            while (bits != 0L) {
                int groupColumn = ((word << 6) + Long.numberOfTrailingZeros(bits)) << 3;
                bits &= bits - 1L;
                fill(data, offset + column, offset + groupColumn, toByte(sum));
                sum = this.writeGroup(row, data, offset, groupColumn, sum);
                column = groupColumn + 8;
            }
        }
        if (column < this.width) fill(data, offset + column, offset + this.width, toByte(sum));
    }

    /**
     * Writes 8 pixels that aren't all the same.
     *
     * @return The winding number after them.
     */
    private int writeGroup(int row, byte[] data, int offset, int column, int sum) {
        long pixels = 0L;
        int[] differences = this.differences;
        int position = (row * this.stride) + column;
        for (int i = 0; i < 8; i++) {
            sum += differences[position + i];
            differences[position + i] = 0;
            pixels |= (long) toByte(sum) << (i << 3);
        }
        int visible = this.width - column;
        if (visible < 8) {
            if (visible <= 0) return sum;
            pixels &= (1L << (visible << 3)) - 1L;
        }
        int target = offset + column;
        long before = (long) ByteAccess.LONGS.get(data, target);
        ByteAccess.LONGS.set(data, target, (before == 0L) ? pixels : PixelLanes.max(before, pixels));
        return sum;
    }

    private static int toByte(int sum) {
        return Math.min(255, Math.abs(sum) >> OUTPUT_SHIFT);
    }

    private static void fill(byte[] data, int start, int end, int value) {
        if ((value == 0) || (start >= end)) return;
        if (value == 255) {
            Arrays.fill(data, start, end, (byte) 255);
            return;
        }
        for (int i = start; i < end; i++) {
            if ((data[i] & 0xFF) < value) data[i] = (byte) value;
        }
    }

}
