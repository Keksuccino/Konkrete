package de.keksuccino.persephone.media.video.av1.filter;

import de.keksuccino.persephone.media.video.av1.frame.Av1Frame;
import org.jetbrains.annotations.NotNull;
import java.util.Arrays;

/**
 * Collects blocks of a stripe and hands them to a {@link CdefBatch}, sorted by their strengths. All blocks with the same strengths need the same calculations, no matter where they are and which direction they
 * have, so a batch can filter many of them with a few long loops.
 */
final class CdefQueue {

    /** The lowest 3 bits of {@link #kinds} are the direction. */
    static final int DIRECTION_MASK = 7;
    /** The bits after that are the EDGE flags of {@link CdefSource}. */
    static final int EDGES_SHIFT = 3;
    static final int EDGES_MASK = 15;
    /** Free to use for the batch. */
    static final int FLAG = 128;
    private static final int KEY_SHIFT = 8;

    private final CdefBatch batch;
    /** Strengths above 0 have at least this number of zero bits at the end in the frame header, but the primary strength of luma blocks can be any number. */
    private final int strengthShift;
    private final int primaryBits;

    private int count;
    // The blocks in the order of the calls of add
    private int[] unsortedPositions = new int[256];
    private int[] unsortedPicturePositions = new int[256];
    /** Like {@link #kinds}, with the strengths in the bits from {@link #KEY_SHIFT} on. */
    private int[] unsortedKinds = new int[256];
    /** The end of the sorted blocks with each combination of strengths. */
    private final int[] ends;

    // The sorted blocks
    /** Index of the first pixel of a block in the source. */
    int[] positions = new int[256];
    /** Index of the first pixel of a block in the planes of the picture. */
    int[] picturePositions = new int[256];
    /** The direction and the flags of a block. */
    int[] kinds = new int[256];

    /**
     * @param bitDepth Bits per pixel.
     */
    CdefQueue(@NotNull CdefBatch batch, int bitDepth) {
        this.batch = batch;
        this.strengthShift = bitDepth - 8;
        // Primary strengths have 4 bits in the frame header, and secondary strengths are one of 4 numbers
        this.primaryBits = 4 + this.strengthShift;
        this.ends = new int[(4 << this.primaryBits) + 1];
    }

    /** Removes all blocks, in case that another stripe failed before it got to {@link #filter}. */
    void clear() {
        this.count = 0;
    }

    /**
     * Adds a block. {@link #filter} filters it later.
     *
     * @param kind The direction, the edges of the picture that the block touches and {@link #FLAG}, in the format of {@link #kinds}.
     * @param primaryStrength At least one of the strengths isn't 0.
     */
    void add(int position, int picturePosition, int kind, int primaryStrength, int secondaryStrength) {
        int index = this.count;
        if (index == this.unsortedKinds.length) this.grow();
        this.count = index + 1;
        this.unsortedPositions[index] = position;
        this.unsortedPicturePositions[index] = picturePosition;
        // 0, 1, 2 or 3 for the secondary strengths 0, 1, 2 and 4
        int secondary = 32 - Integer.numberOfLeadingZeros(secondaryStrength >> this.strengthShift);
        this.unsortedKinds[index] = kind | (((secondary << this.primaryBits) | primaryStrength) << KEY_SHIFT);
    }

    private void grow() {
        int size = this.unsortedKinds.length * 2;
        this.unsortedPositions = Arrays.copyOf(this.unsortedPositions, size);
        this.unsortedPicturePositions = Arrays.copyOf(this.unsortedPicturePositions, size);
        this.unsortedKinds = Arrays.copyOf(this.unsortedKinds, size);
        this.positions = new int[size];
        this.picturePositions = new int[size];
        this.kinds = new int[size];
    }

    /**
     * Filters all blocks and removes them from the queue.
     */
    void filter(@NotNull CdefSource source, @NotNull Av1Frame picture, int damping) {
        if (this.count == 0) return;
        this.sort();
        int maxBlocks = CdefBatch.MAX_ROWS / source.blockRows;
        int start = 0;
        for (int key = 0; start < this.count; key++) {
            int end = this.ends[key];
            int secondary = key >> this.primaryBits;
            int primaryStrength = key & ((1 << this.primaryBits) - 1);
            int secondaryStrength = (secondary == 0) ? 0 : (1 << (secondary - 1 + this.strengthShift));
            while (start < end) {
                int blocks = Math.min(maxBlocks, end - start);
                this.batch.filter(source, picture, this, start, blocks, primaryStrength, secondaryStrength, damping);
                start += blocks;
            }
        }
        this.count = 0;
    }

    /** Counting sort, because there are only a few different strengths. */
    private void sort() {
        int[] ends = this.ends;
        Arrays.fill(ends, 0);
        for (int i = 0; i < this.count; i++) {
            ends[(this.unsortedKinds[i] >> KEY_SHIFT) + 1]++;
        }
        for (int key = 1; key < ends.length; key++) {
            ends[key] += ends[key - 1];
        }
        // An entry is the start of its blocks first, and moves to their end with every block
        for (int i = 0; i < this.count; i++) {
            int target = ends[this.unsortedKinds[i] >> KEY_SHIFT]++;
            this.positions[target] = this.unsortedPositions[i];
            this.picturePositions[target] = this.unsortedPicturePositions[i];
            this.kinds[target] = this.unsortedKinds[i] & ((1 << KEY_SHIFT) - 1);
        }
    }

}
