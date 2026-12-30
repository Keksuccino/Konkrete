package de.keksuccino.persephone.media.subtitle.raster;

import org.jetbrains.annotations.NotNull;
import java.util.Arrays;

/**
 * Finds a small number of rectangles that don't overlap and cover everything that a frame draws, without much empty space.<br><br>
 *
 * The canvas gets split into tiles, and all tiles with something in them get marked. It starts with one rectangle around all of them. Then the rectangle gets cut into two at the row or column where the boxes around the tiles of both
 * sides need the least space together, and so on with both halves. It ends where a cut doesn't save enough, because every image has a price too: a texture, an upload and a draw call.
 */
final class RegionFinder {

    private static final int TILE_BITS = 4;
    private static final int TILE_SIZE = 1 << TILE_BITS;
    /** How many tiles without anything in them a cut has to remove. This is 64 KB of pixels. */
    private static final int MIN_SAVED_TILES = 64;

    /** Left, top, right and bottom of all rectangles in pixels. They can go over the edge of the canvas, because they consist of whole tiles. */
    int[] regions = new int[4 * 8];
    int count;
    /** How many longs a row of tiles has, with one bit per tile. */
    private int words;
    private long[] tiles = new long[0];
    /** For the tiles that a cut looks at: the first and the last one of every row and column, and the area of the box around everything behind a cut. */
    private int[] firsts = new int[0];
    private int[] lasts = new int[0];
    private int[] areasBehind = new int[0];

    void find(@NotNull DrawList list, int width, int height) {
        this.count = 0;
        int columns = (width + TILE_SIZE - 1) >> TILE_BITS;
        int rows = (height + TILE_SIZE - 1) >> TILE_BITS;
        this.words = (columns + 63) >> 6;
        if (this.tiles.length < (this.words * rows)) this.tiles = new long[this.words * rows];
        Arrays.fill(this.tiles, 0, this.words * rows, 0L);
        int size = Math.max(columns, rows) + 1;
        if (this.firsts.length < size) {
            this.firsts = new int[size];
            this.lasts = new int[size];
            this.areasBehind = new int[size];
        }
        for (int i = 0; i < list.count; i++) {
            if (list.isGroupEdge(i)) continue;
            int offset = i * DrawList.SIZE;
            this.mark(list.values[offset + DrawList.LEFT] >> TILE_BITS, list.values[offset + DrawList.TOP] >> TILE_BITS, (list.values[offset + DrawList.RIGHT] - 1) >> TILE_BITS, (list.values[offset + DrawList.BOTTOM] - 1) >> TILE_BITS);
        }
        if (list.count > 0) this.split(0, 0, columns, rows);
    }

    /**
     * Marks a rectangle of tiles. The last column and row belong to it.
     */
    private void mark(int left, int top, int right, int bottom) {
        for (int word = left >> 6; word <= (right >> 6); word++) {
            long bits = getBits(word, left, right + 1);
            for (int row = top; row <= bottom; row++) this.tiles[(row * this.words) + word] |= bits;
        }
    }

    /**
     * The bits of a range of columns, as far as they belong to a word.
     */
    private static long getBits(int word, int left, int right) {
        int first = Math.max(0, left - (word << 6));
        int end = Math.min(64, right - (word << 6));
        return (-1L << first) & (-1L >>> (64 - end));
    }

    private void split(int left, int top, int right, int bottom) {
        // The box around the marked tiles, and the best row to cut
        this.scanRows(left, top, right, bottom);
        while (this.firsts[top] < 0) top++;
        while (this.firsts[bottom - 1] < 0) bottom--;
        int boxLeft = right;
        int boxRight = left;
        for (int row = top; row < bottom; row++) {
            if (this.firsts[row] < 0) continue;
            boxLeft = Math.min(boxLeft, this.firsts[row]);
            boxRight = Math.max(boxRight, this.lasts[row] + 1);
        }
        left = boxLeft;
        right = boxRight;
        int area = (right - left) * (bottom - top);
        long rowCut = this.findCut(top, bottom);
        this.scanColumns(left, top, right, bottom);
        long columnCut = this.findCut(left, right);
        long cut = Math.min(rowCut, columnCut);
        if ((area - (int) (cut >> 32)) < MIN_SAVED_TILES) {
            this.add(left << TILE_BITS, top << TILE_BITS, right << TILE_BITS, bottom << TILE_BITS);
        } else if (cut == rowCut) {
            this.split(left, top, right, (int) cut);
            this.split(left, (int) cut, right, bottom);
        } else {
            this.split(left, top, (int) cut, bottom);
            this.split((int) cut, top, right, bottom);
        }
    }

    /**
     * Finds the first and the last marked column of every row. Empty rows get -1.
     */
    private void scanRows(int left, int top, int right, int bottom) {
        int firstWord = left >> 6;
        int lastWord = (right - 1) >> 6;
        for (int row = top; row < bottom; row++) {
            int first = -1;
            int last = -1;
            for (int word = firstWord; word <= lastWord; word++) {
                long bits = this.tiles[(row * this.words) + word] & getBits(word, left, right);
                if (bits == 0L) continue;
                if (first < 0) first = (word << 6) + Long.numberOfTrailingZeros(bits);
                last = (word << 6) + 63 - Long.numberOfLeadingZeros(bits);
            }
            this.firsts[row] = first;
            this.lasts[row] = last;
        }
    }

    /**
     * Finds the first and the last marked row of every column. Empty columns get -1.
     */
    private void scanColumns(int left, int top, int right, int bottom) {
        Arrays.fill(this.firsts, left, right, -1);
        Arrays.fill(this.lasts, left, right, -1);
        for (int word = left >> 6; word <= ((right - 1) >> 6); word++) {
            long allBits = getBits(word, left, right);
            this.scanColumns(word, allBits, top, bottom, 1, this.firsts);
            this.scanColumns(word, allBits, bottom - 1, top - 1, -1, this.lasts);
        }
    }

    /**
     * Goes through the rows and stores for every column where it saw the first tile.
     */
    private void scanColumns(int word, long missing, int start, int end, int step, int[] target) {
        for (int row = start; (row != end) && (missing != 0L); row += step) {
            long found = this.tiles[(row * this.words) + word] & missing;
            missing ^= found;
            while (found != 0L) {
                target[(word << 6) + Long.numberOfTrailingZeros(found)] = row;
                found &= found - 1L;
            }
        }
    }

    /**
     * Finds the cut between two rows or columns where the boxes at both sides are the smallest.
     *
     * @return The area of both boxes in the upper half, and the first row or column behind the cut in the lower half. The first and the last one must not be empty.
     */
    private long findCut(int start, int end) {
        int min = Integer.MAX_VALUE;
        int max = -1;
        int last = -1;
        for (int i = end - 1; i > start; i--) {
            if (this.firsts[i] >= 0) {
                min = Math.min(min, this.firsts[i]);
                max = Math.max(max, this.lasts[i]);
                last = i;
            }
            this.areasBehind[i] = (max - min + 1) * (end - last);
        }
        min = Integer.MAX_VALUE;
        max = -1;
        long best = Long.MAX_VALUE;
        for (int i = start; i < (end - 1); i++) {
            // Cutting after an empty one never gives smaller boxes than cutting before it
            if (this.firsts[i] < 0) continue;
            min = Math.min(min, this.firsts[i]);
            max = Math.max(max, this.lasts[i]);
            int area = ((max - min + 1) * (i + 1 - start)) + this.areasBehind[i + 1];
            best = Math.min(best, ((long) area << 32) | (i + 1));
        }
        return best;
    }

    private void add(int left, int top, int right, int bottom) {
        int target = this.count * 4;
        if (target == this.regions.length) this.regions = Arrays.copyOf(this.regions, target * 2);
        this.regions[target] = left;
        this.regions[target + 1] = top;
        this.regions[target + 2] = right;
        this.regions[target + 3] = bottom;
        this.count++;
    }

}
