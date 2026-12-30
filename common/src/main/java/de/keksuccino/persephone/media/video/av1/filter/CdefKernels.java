package de.keksuccino.persephone.media.video.av1.filter;

import de.keksuccino.persephone.media.video.av1.frame.DecodingFrame;
import de.keksuccino.persephone.media.video.decoder.frame.PixelFormat;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Does the calculations of CDEF for the luma plane or for both chroma planes, while {@link CdefFilter} decides which blocks get filtered and how. One object per thread, because it has scratch memory.<br><br>
 *
 * A stripe needs these calls: {@link #start}, {@link #findDirections} for luma, then {@link #startRow}, {@link #filter} or {@link #filterSecondary} for the blocks, and {@link #finishRow} for every row of
 * blocks, and {@link #finish} at the end. Blocks are areas of 8x8 luma pixels. Their rows and columns count from 0 at the top of the stripe and at the left side of the picture.<br><br>
 *
 * The filters write directly into the picture, but every pixel gets calculated from the unfiltered pixels around it. So {@link #start} copies everything that gets read later. It takes the rows above and
 * below the stripe from the {@link StripeBoundaries}, because other threads may already have filtered them.<br><br>
 *
 * Unlike the other filters, there are no separate kernels for each size of a pixel. The differences between neighbor pixels always have 8 bits, so everything that calculates with them is the same. Only the
 * classes with "Byte" and "Short" in their names, which load and write pixels, depend on their size.
 */
final class CdefKernels {

    // One filter for every plane, or a single one for both chroma planes if they have half the width of the luma plane. A loop over an array of them would be slower
    private final CdefPlaneFilter first;
    @Nullable
    private final CdefPlaneFilter second;
    /** NULL for chroma. */
    @Nullable
    private final CdefDirection direction;
    /** The positions of the blocks for {@link #direction}. */
    private int[] positions = new int[0];

    private CdefKernels(@Nullable CdefDirection direction, @NotNull CdefPlaneFilter first, @Nullable CdefPlaneFilter second) {
        this.direction = direction;
        this.first = first;
        this.second = second;
    }

    /**
     * @param bitDepth Bits per pixel.
     */
    @NotNull
    static CdefKernels createLuma(int bitDepth) {
        return new CdefKernels(new CdefDirection(bitDepth), createFilter(0, false, 8, bitDepth), null);
    }

    @NotNull
    static CdefKernels createChroma(@NotNull PixelFormat format) {
        if (format.chromaShiftX() == 0) return new CdefKernels(null, createFilter(1, false, 8, format.bitDepth()), createFilter(2, false, 8, format.bitDepth()));
        return new CdefKernels(null, createFilter(1, true, 8 >> format.chromaShiftY(), format.bitDepth()), null);
    }

    @NotNull
    private static CdefPlaneFilter createFilter(int plane, boolean both, int blockRows, int bitDepth) {
        return (bitDepth == 8) ? new ByteCdefPlaneFilter(plane, both, blockRows) : new ShortCdefPlaneFilter(plane, both, blockRows, bitDepth);
    }

    /**
     * Prepares a stripe and copies its unfiltered pixels.
     *
     * @param startBlockRow First row of blocks of the stripe, counted from the top of the picture.
     * @param endBlockRow End of the rows of blocks, exclusive.
     * @param needed For every column of 64x64 luma pixels if anything in it gets filtered. The pixels of all others don't get copied, except for the ones next to a column that gets filtered.
     * @param damping The final damping for the plane and the bit depth: {@code CdefDamping + coeffShift} for luma, and 1 less for chroma.
     */
    void start(@NotNull DecodingFrame frame, int stripe, int startBlockRow, int endBlockRow, boolean @NotNull [] needed, int damping) {
        this.first.start(frame, stripe, startBlockRow, endBlockRow, needed, damping);
        if (this.second != null) this.second.start(frame, stripe, startBlockRow, endBlockRow, needed, damping);
    }

    /**
     * Finds out how the edges in luma blocks run (the CDEF direction process, section 7.15.2 of the specification).
     *
     * @param blocks The blocks: {@code column | row << 16}. Only the lowest 3 bits of the row count, so the bits above them can have other information.
     * @param results Gets one int per block. The lowest 3 bits are the direction (yDir), and the bits above it are the variance (var), which tells how clear the direction is. The variance is the one for 8 bits.
     */
    void findDirections(int @NotNull [] blocks, int count, int @NotNull [] results) {
        if (this.positions.length < count) this.positions = new int[blocks.length];
        CdefSource source = this.first.source;
        for (int i = 0; i < count; i++) {
            this.positions[i] = source.position(((blocks[i] >> 16) & 7) * 8) + ((blocks[i] & 0xFFFF) * source.blockBytes);
        }
        this.direction.find(source.pixels, this.positions, count, results);
    }

    /** Starts with a row of blocks. */
    void startRow(int row) {
        this.first.startRow(row);
        if (this.second != null) this.second.startRow(row);
    }

    /**
     * Filters a block of the current row. That can also happen later, but {@link #finish} is done with all of them.
     *
     * @param direction The direction in the plane, from 0 to 7.
     * @param primaryStrength The final strength for the bit depth. For luma, it's lower than the one in the frame header if the block has no clear direction. 0 to 15 with 8 bits per pixel, 0 to 60 with 10
     *                        bits and 0 to 240 with 12 bits.
     * @param secondaryStrength 0, 1, 2 or 4 with 8 bits per pixel, and multiplied by 4 or 16 with more bits. At least one of the strengths isn't 0.
     */
    void filter(int column, int direction, int primaryStrength, int secondaryStrength) {
        this.first.filter(column, direction, primaryStrength, secondaryStrength);
        if (this.second != null) this.second.filter(column, direction, primaryStrength, secondaryStrength);
    }

    /**
     * Filters a block of the current row without a primary strength in the frame header. All of these blocks have direction 0. Many of them are next to each other most of the time, so they get collected until
     * {@link #finishRow} and filtered together. They have to come from the left to the right.
     *
     * @param strength The secondary strength, not 0.
     */
    void filterSecondary(int column, int strength) {
        this.first.addCrossBlock(column, strength);
        if (this.second != null) this.second.addCrossBlock(column, strength);
    }

    /** Ends the current row of blocks. */
    void finishRow() {
        this.first.filterCrossBlocks();
        if (this.second != null) this.second.filterCrossBlocks();
    }

    /** Ends the stripe. */
    void finish() {
        this.first.finish();
        if (this.second != null) this.second.finish();
    }

    /** Forgets the frame, so a thread without work doesn't keep its memory alive. */
    void clearFrame() {
        this.first.clearFrame();
        if (this.second != null) this.second.clearFrame();
    }

}
