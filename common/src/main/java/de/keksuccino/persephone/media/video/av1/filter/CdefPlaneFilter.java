package de.keksuccino.persephone.media.video.av1.filter;

import de.keksuccino.persephone.media.video.av1.frame.Av1Frame;
import de.keksuccino.persephone.media.video.av1.frame.DecodingFrame;
import org.jetbrains.annotations.NotNull;

/**
 * Filters the blocks of a stripe in one plane, or in both chroma planes at once if they have half the width of the luma plane, and decides for every block which way is the fastest one. All of them have the same
 * result. Most blocks wait in a {@link CdefQueue} until the end of the stripe. Blocks without a primary strength that are next to each other go to a {@link CdefCrossFilter}.
 */
abstract class CdefPlaneFilter {

    /** The secondary strengths are 1, 2 and 4, with more bits per pixel multiplied by 4 or 16. */
    private static final int SECONDARY_STRENGTHS = 3;

    final CdefSource source;
    protected final CdefQueue queue;
    private final CdefCrossFilter crossFilter;
    private final int strengthShift;
    // The columns of blocks without a primary strength in the current row of blocks, for every secondary strength
    private final int[][] crossColumns = new int[SECONDARY_STRENGTHS][0];
    private final int[] crossCounts = new int[SECONDARY_STRENGTHS];

    protected DecodingFrame frame;
    /** The first row of blocks of the stripe. */
    private int startRow;
    protected int columnCount;
    protected int damping;
    // The current row of blocks: its number in the stripe, the index of its first pixel in the source and in the picture, and if it's at the top or the bottom of the picture
    protected int row;
    protected int position;
    protected int picturePosition;
    protected int rowEdges;

    protected CdefPlaneFilter(@NotNull CdefSource source, @NotNull CdefBatch batch, @NotNull CdefCrossFilter crossFilter, int bitDepth) {
        this.source = source;
        this.queue = new CdefQueue(batch, bitDepth);
        this.crossFilter = crossFilter;
        this.strengthShift = bitDepth - 8;
    }

    /**
     * Prepares the filter for a stripe and copies the unfiltered pixels, see {@link CdefSource#copy}. After that, every row of blocks starts with {@link #startRow(int)}.
     * {@link #finish()} has to get called at the end, otherwise some blocks never get written into the picture.
     *
     * @param startBlockRow First row of 8x8 blocks of the stripe.
     * @param endBlockRow End of the rows of 8x8 blocks, exclusive.
     * @param needed For every column of 64x64 blocks if anything in it gets filtered.
     * @param damping The final damping of the plane.
     */
    void start(@NotNull DecodingFrame frame, int stripe, int startBlockRow, int endBlockRow, boolean @NotNull [] needed, int damping) {
        this.source.copy(frame, stripe, startBlockRow, endBlockRow, needed);
        this.crossFilter.start();
        this.frame = frame;
        this.startRow = startBlockRow;
        this.columnCount = frame.header.miCols >> 1;
        this.damping = damping;
        // Another stripe may have failed with an exception, so there can be leftovers of it
        this.queue.clear();
        for (int i = 0; i < SECONDARY_STRENGTHS; i++) {
            if (this.crossColumns[i].length < this.columnCount) this.crossColumns[i] = new int[this.columnCount];
            this.crossCounts[i] = 0;
        }
    }

    /**
     * Forgets the frame, so a thread without work doesn't keep its memory alive.
     */
    void clearFrame() {
        this.frame = null;
    }

    /** Has to get called before anything gets filtered in a row of blocks. */
    void startRow(int row) {
        this.row = row;
        this.position = this.source.position(row * this.source.blockRows);
        this.picturePosition = Av1Frame.ORIGIN + ((this.startRow + row) * this.source.blockRows * this.frame.picture.strides[this.source.plane]);
        this.rowEdges = 0;
        if ((this.startRow + row) == 0) this.rowEdges |= CdefSource.EDGE_TOP;
        if ((this.startRow + row) == ((this.frame.header.miRows >> 1) - 1)) this.rowEdges |= CdefSource.EDGE_BOTTOM;
    }

    /**
     * Filters a block of the current row, in the fastest way that is possible for it. That may happen later, but {@link #finish()} filters all that are left. The parameters are the ones of
     * {@link CdefKernels#filter}.
     */
    abstract void filter(int column, int direction, int primaryStrength, int secondaryStrength);

    /** At which edges of the picture a block of the current row is, a combination of the EDGE flags of {@link CdefSource}. */
    protected final int getEdges(int column) {
        int edges = this.rowEdges;
        if (column == 0) edges |= CdefSource.EDGE_LEFT;
        if (column == (this.columnCount - 1)) edges |= CdefSource.EDGE_RIGHT;
        return edges;
    }

    /** Adds a block without a primary strength. The blocks of a row have to come from the left to the right. {@link #filterCrossBlocks()} filters them. */
    void addCrossBlock(int column, int secondaryStrength) {
        int index = 31 - Integer.numberOfLeadingZeros(secondaryStrength >> this.strengthShift);
        this.crossColumns[index][this.crossCounts[index]++] = column;
    }

    /** Filters all blocks from {@link #addCrossBlock} in the current row. */
    void filterCrossBlocks() {
        for (int i = 0; i < SECONDARY_STRENGTHS; i++) {
            int strength = 1 << (i + this.strengthShift);
            int count = this.crossCounts[i];
            int[] columns = this.crossColumns[i];
            for (int start = 0; start < count;) {
                int end = start + 1;
                while ((end < count) && ((columns[end] - columns[end - 1]) <= (CdefCrossFilter.MAX_GAP + 1))) {
                    end++;
                }
                if (((end - start) >= CdefCrossFilter.MIN_BLOCKS) && (strength <= CdefCrossFilter.MAX_STRENGTH)) {
                    this.filterRun(columns, start, end, strength);
                } else {
                    for (int j = start; j < end; j++) {
                        this.filter(columns[j], 0, 0, strength);
                    }
                }
                start = end;
            }
            this.crossCounts[i] = 0;
        }
    }

    /** Filters the blocks in the columns from {@code columns[start]} to {@code columns[end - 1]} with the {@link CdefCrossFilter}. */
    protected void filterRun(int[] columns, int start, int end, int strength) {
        this.crossFilter.filter(this.source, this.row * this.source.blockRows, columns, start, end, this.columnCount, this.frame.picture, this.picturePosition, this.rowEdges, strength, this.damping);
    }

    /** Filters all blocks that are still waiting. */
    void finish() {
        this.queue.filter(this.source, this.frame.picture, this.damping);
    }

}
