package de.keksuccino.persephone.media.video.av1.filter;

import de.keksuccino.persephone.media.video.av1.frame.Av1Frame;
import org.jetbrains.annotations.NotNull;
import java.util.Arrays;

import static de.keksuccino.persephone.media.video.av1.filter.CdefLanes.*;

/**
 * The CDEF filter process (section 7.15.3 of the specification) for blocks without a primary strength. {@link CdefFilter} explains the terms. The direction of these blocks is always 0, so all of them use the same
 * neighbors: the 2 pixels on the left, on the right, above and below.<br><br>
 *
 * That's why this class can filter long runs of blocks at once, row by row, with loops that the JIT compiler turns into vector instructions. It also needs only half of the constrain functions: the result for a
 * pixel and its right neighbor is the same as the one for the neighbor and its left neighbor, just with the other sign, and the same goes for the pixels above and below.<br><br>
 *
 * Differences always have 8 bits, see {@link CdefTaps}, so every row of a block is one long. The subclasses know which lane belongs to which pixel.
 */
abstract class CdefCrossFilter {

    /** Shorter runs of blocks are faster in a {@link CdefBatch}. */
    static final int MIN_BLOCKS = 8;
    /** Gaps up to this number of blocks are no reason to end a run. */
    static final int MAX_GAP = 7;
    /** With higher strengths, the sums don't fit into the lanes. */
    static final int MAX_STRENGTH = 8;
    /** A constrained difference of 0. They get this offset, because their lanes get moved. */
    protected static final long NEUTRAL = ONES * 16L;
    /** What all lanes from {@link #calculateChange} have on top. */
    protected static final int CHANGE_BIAS = 8;

    /** Neighbor - pixel + 127, for the last neighbors that got subtracted. Index 1 of all arrays is the first block of the picture. */
    protected long[] differences;
    // Constrained differences to the neighbors 1 and 2 pixels on the right, and the same moved by one long, so all loops can use the same index
    private long[] right1;
    private long[] right2;
    private long[] right1Before;
    private long[] right2Before;
    // Constrained differences to the pixels 1 and 2 rows below. Row r of the source is in array r modulo the number of arrays
    private final long[][] below1 = new long[2][];
    private final long[][] below2 = new long[3][];
    // The sums of the near and the far taps
    private long[] near;
    private long[] far;
    // For every column the row up to which its pixels and the differences to the rows below them are still known from the row of blocks above
    private int[] knownRows = new int[0];
    /** The strength that {@link #knownRows} belong to. */
    private int knownStrength;

    /** Has to get called before the first block of a stripe. Otherwise, the filter can take pixels of the stripe before for the ones it already knows from the row of blocks above. */
    void start() {
        Arrays.fill(this.knownRows, -1);
    }

    /**
     * Makes sure that all arrays are large enough.
     *
     * @param length Number of blocks in a row, plus one on both sides and one more.
     */
    protected void prepare(int length) {
        this.differences = new long[length];
        this.right1 = new long[length];
        this.right2 = new long[length];
        this.right1Before = new long[length];
        this.right2Before = new long[length];
        prepareRows(this.below1, length);
        prepareRows(this.below2, length);
        this.near = new long[length];
        this.far = new long[length];
        this.knownRows = new int[length];
        this.start();
    }

    protected static void prepareRows(long[][] rows, int length) {
        for (int i = 0; i < rows.length; i++) {
            rows[i] = new long[length];
        }
    }

    /**
     * Filters the blocks in the columns from {@code columns[from]} to {@code columns[to - 1]}. All of them are in the same row of blocks and have the same strength.<br>
     * It's faster to go through the rows of blocks from the top to the bottom, because the filter still knows some rows of pixels from the row of blocks above. But the result
     * is the same in any order.
     *
     * @param firstRow The first row of the blocks in the source.
     * @param columns Columns of blocks from left to right. There should be no large gaps between them, because this also calculates everything in between.
     * @param columnCount Number of columns of 8x8 luma pixels of the picture.
     * @param pictureRow Index of the first pixel of the first row of the picture that the blocks are in.
     * @param edges If the blocks are at the top or the bottom of the picture: {@link CdefSource#EDGE_TOP} and {@link CdefSource#EDGE_BOTTOM}.
     * @param strength The secondary strength, at most {@link #MAX_STRENGTH}.
     * @param damping The damping of the plane.
     */
    void filter(@NotNull CdefSource source, int firstRow, int @NotNull [] columns, int from, int to, int columnCount, @NotNull Av1Frame picture, int pictureRow, int edges, int strength, int damping) {
        if (this.knownRows.length < (columnCount + 3)) this.prepare(columnCount + 3);
        // Index 1 is column 0
        int start = columns[from] + 1;
        int end = columns[to - 1] + 2;
        int shift = CdefTaps.shift(strength, damping);
        long bias = CdefTaps.bias(strength, shift);
        boolean top = (edges & CdefSource.EDGE_TOP) != 0;
        boolean bottom = (edges & CdefSource.EDGE_BOTTOM) != 0;
        if (strength != this.knownStrength) this.start();
        this.knownStrength = strength;
        boolean known = this.isKnown(firstRow, start, end);
        this.startRun(start, end, known);
        if (!known) {
            // What the first two rows need from the rows above them
            for (int row = firstRow - 2; row < (firstRow + 2); row++) {
                this.loadRow(source, row, start, end);
                if (row >= firstRow) this.constrainBelow(row, row - 2, select(this.below2, row - 2), start, end, bias, shift, top);
                if (row == firstRow) this.constrainBelow(row, row - 1, select(this.below1, row - 1), start, end, bias, shift, top);
            }
        }
        this.startBlocks(start, end);
        int stride = picture.strides[source.plane];
        int lastRow = firstRow + source.blockRows - 1;
        for (int row = firstRow; row <= lastRow; row++) {
            this.loadRow(source, row + 2, start, end);
            long[] below1 = select(this.below1, row);
            long[] below2 = select(this.below2, row);
            this.constrainBelow(row + 1, row, below1, start, end, bias, shift, bottom && (row == lastRow));
            this.constrainBelow(row + 2, row, below2, start, end, bias, shift, bottom && (row >= (lastRow - 1)));
            this.constrainRight(source, row, 1, this.right1, this.right1Before, start, end, columnCount, bias, shift);
            this.constrainRight(source, row, 2, this.right2, this.right2Before, start, end, columnCount, bias, shift);
            this.addTaps(1, this.right1, this.right1Before, below1, select(this.below1, row - 1), this.near, start, end);
            this.addTaps(2, this.right2, this.right2Before, below2, select(this.below2, row - 2), this.far, start, end);
            this.applyTaps(row, this.near, this.far, start, end);
            this.writeRow(source, columns, from, to, picture, pictureRow + ((row - firstRow) * stride));
        }
        Arrays.fill(this.knownRows, start, end, lastRow + 1);
    }

    /** If the row of blocks above has left everything that some blocks need. */
    private boolean isKnown(int firstRow, int start, int end) {
        for (int i = start; i < end; i++) {
            if (this.knownRows[i] != firstRow) return false;
        }
        return true;
    }

    /** The array for a row of the source. Row -2 is the first one. */
    protected static long[] select(long[][] arrays, int row) {
        return arrays[(row + arrays.length) % arrays.length];
    }

    /** Constrains the differences between two rows, or sets them to 0 if one of them is outside of the picture (CdefAvailable is 0). */
    private void constrainBelow(int neighborRow, int row, long[] target, int start, int end, long bias, int shift, boolean outside) {
        if (outside) {
            Arrays.fill(target, start, end, NEUTRAL);
            return;
        }
        this.subtractRows(neighborRow, row, start, end);
        CdefTaps.constrain(this.differences, target, start, end, bias, shift, NEUTRAL);
    }

    /** Constrains the differences to a neighbor on the right. It starts 8 pixels earlier, because the first pixels need the differences between them and their left neighbors. */
    private void constrainRight(CdefSource source, int row, int distance, long[] target, long[] targetBefore, int start, int end, int columnCount, long bias, int shift) {
        this.subtractRight(source, row, distance, start - 1, end);
        CdefTaps.constrain(this.differences, target, start - 1, end, bias, shift, NEUTRAL);
        // Pixels outside of the picture don't count
        if (start == 1) target[0] = NEUTRAL;
        if (end == (columnCount + 1)) target[end - 1] ^= (target[end - 1] ^ NEUTRAL) & source.findOutside(distance, CdefSource.EDGE_RIGHT);
        System.arraycopy(target, start - 1, targetBefore, start, end - start);
    }

    /**
     * The change of all pixels, plus {@link #CHANGE_BIAS}.
     *
     * @param near The sum of the 4 constrained differences of the near taps, as signed lanes.
     */
    protected static long calculateChange(long near, long far) {
        // Cdef_Sec_Taps are 2 and 1. With strengths up to 8, the sum is between -96 and 96, plus 128
        long sum = (near << 1) + far + HIGH;
        // (8 + sum - (sum < 0)) >> 4, plus 8
        return ((sum + ((sum >>> 7) & ONES) + (ONES * 7L)) >>> 4) & (ONES * 15L);
    }

    /**
     * Gets called at the start of every {@link #filter}.
     *
     * @param known If the differences to the two rows above the blocks are known from the last run.
     */
    protected void startRun(int start, int end, boolean known) {
    }

    /** Gets called after the differences to the two rows above the blocks are known, and before the first row of the blocks. */
    protected void startBlocks(int start, int end) {
    }

    /** Loads a row of pixels. It stays valid until the third row after it gets loaded. */
    protected abstract void loadRow(CdefSource source, int row, int start, int end);

    /** Calculates {@link #differences} between two loaded rows. */
    protected abstract void subtractRows(int neighborRow, int row, int start, int end);

    /**
     * Calculates {@link #differences} between the pixels of a loaded row and their neighbors on the right.
     *
     * @param distance 1 or 2 pixels.
     */
    protected abstract void subtractRight(CdefSource source, int row, int distance, int start, int end);

    /**
     * Adds up the constrained differences to 4 neighbors. The ones to the left and above are the negative ones of those neighbors to this pixel.
     *
     * @param distance How far the neighbors are away, 1 or 2 pixels.
     * @param rightBefore The same as {@code right}, but for the 8 pixels on the left.
     * @param target Gets the sums as signed lanes.
     */
    protected abstract void addTaps(int distance, long[] right, long[] rightBefore, long[] below, long[] above, long[] target, int start, int end);

    /** Calculates the new pixels of a loaded row with {@link #calculateChange}. */
    protected abstract void applyTaps(int row, long[] near, long[] far, int start, int end);

    /**
     * Writes the new pixels of the last row into the picture.
     *
     * @param position Index of the first pixel of the row in the picture.
     */
    protected abstract void writeRow(CdefSource source, int[] columns, int from, int to, Av1Frame picture, int position);

}
