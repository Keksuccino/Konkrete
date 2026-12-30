package de.keksuccino.persephone.media.video.decoder.grain;

import de.keksuccino.persephone.media.video.decoder.frame.PixelFormat;
import org.jetbrains.annotations.NotNull;

import static de.keksuccino.persephone.media.util.ByteAccess.INTS;
import static de.keksuccino.persephone.media.util.ByteAccess.LONGS;

/**
 * Cuts random blocks out of a {@link GrainTemplate} until they cover a whole plane, one row of pixels at a time. That's the noise stripe process of the specification (section 7.18.3.5). Blocks have a size of
 * 32x32 luma pixels, and up to 2 more rows and columns that overlap with the next ones. In planes with half the width or height, all of that is only half as large.
 */
final class NoiseRows {

    private final byte[] samples;
    /** Bytes per row of the template. */
    private final int stride;
    private final int shiftX;
    private final int shiftY;
    /** Width of a block: 16, 32 or 64 bytes. */
    private final int blockBytes;
    private final int pixelShift;
    private final int min;
    private final int max;
    /** Where every block of the current row of blocks starts in the template, as an index of a byte. */
    private int[] starts = new int[0];
    /** The same for the row of blocks above it. Only valid if blocks overlap. */
    private int[] upperStarts = new int[0];
    /** Row of blocks that {@link #starts} belongs to, -1 for none. */
    private int blockRow;
    private int blocks;
    private int seed;
    private boolean overlap;

    NoiseRows(@NotNull GrainTemplate template, @NotNull PixelFormat format, int plane) {
        this.samples = template.samples;
        this.pixelShift = format.pixelShift();
        this.stride = template.width << this.pixelShift;
        this.shiftX = format.shiftX(plane);
        this.shiftY = format.shiftY(plane);
        this.blockBytes = (32 >> this.shiftX) << this.pixelShift;
        this.max = (1 << (format.bitDepth() - 1)) - 1;
        this.min = -this.max - 1;
    }

    /**
     * How many bytes the rows of {@link #cut} need. The last block can be wider than the picture.
     */
    static int getRowBytes(@NotNull PixelFormat format, int width) {
        return (((width + 31) >> 5) << 5) << format.pixelShift();
    }

    /**
     * Has to get called after the template got its samples, before the first row of a picture.
     *
     * @param seed The grain seed of the picture, for the random places.
     * @param width Width of the picture in luma pixels.
     * @param overlap If neighboring blocks get blended (overlap_flag).
     */
    void start(int seed, int width, boolean overlap) {
        this.seed = seed;
        this.overlap = overlap;
        this.blocks = (width + 31) >> 5;
        this.blockRow = -1;
        if (this.starts.length < this.blocks) {
            this.starts = new int[this.blocks];
            this.upperStarts = new int[this.blocks];
        }
    }

    /**
     * Finds the places of the blocks for the row of a plane. Rows that come one after another are fast, all others need a bit longer.
     */
    void moveTo(int y) {
        int blockRow = y >> (5 - this.shiftY);
        if (blockRow == this.blockRow) return;
        if (this.overlap && (blockRow > 0)) {
            int[] starts = this.starts;
            this.starts = this.upperStarts;
            this.upperStarts = starts;
            if (blockRow != (this.blockRow + 1)) this.findBlocks(blockRow - 1, starts);
        }
        this.findBlocks(blockRow, this.starts);
        this.blockRow = blockRow;
    }

    /**
     * The random number process (section 7.18.3.2) with a new seed for every row of blocks, so the rows don't depend on each other. Of every number, 4 bits are for the row and 4 for the column.
     */
    private void findBlocks(int blockRow, int[] starts) {
        int register = this.seed ^ ((((blockRow * 37) + 178) & 255) << 8) ^ (((blockRow * 173) + 105) & 255);
        int firstX = (this.shiftX == 0) ? 9 : 6;
        int firstY = (this.shiftY == 0) ? 9 : 6;
        for (int block = 0; block < this.blocks; block++) {
            register = (register >> 1) | (((register ^ (register >> 1) ^ (register >> 3) ^ (register >> 12)) & 1) << 15);
            int x = firstX + ((register >> 12) << (1 - this.shiftX));
            int y = firstY + (((register >> 8) & 15) << (1 - this.shiftY));
            starts[block] = (y * this.stride) + (x << this.pixelShift);
        }
    }

    /**
     * How strong the noise of the blocks above is in a row, in 32nds. 0 if they don't reach into it. Then {@link #cut} is everything, otherwise {@link #cutUpper} has to get mixed with it.
     */
    int getUpperWeight(int y) {
        int line = y & ((32 >> this.shiftY) - 1);
        if (!this.overlap || (this.blockRow == 0) || (line >= (2 >> this.shiftY))) return 0;
        if (this.shiftY != 0) return 23;
        return (line == 0) ? 27 : 17;
    }

    /**
     * How strong the noise of {@link #cut} is in rows where the blocks above reach into it. Together with {@link #getUpperWeight}, that's more than 32, because adding two independent noises makes them weaker.
     */
    int getLowerWeight(int y) {
        if (this.shiftY != 0) return 22;
        return ((y & 31) == 0) ? 17 : 27;
    }

    /**
     * Writes the noise for the row that {@link #moveTo} got called with. It has the format of the {@link GrainTemplate#samples}.
     */
    void cut(int y, byte @NotNull [] target) {
        this.cut(this.starts, y & ((32 >> this.shiftY) - 1), target);
    }

    /**
     * The same for the blocks above.
     */
    void cutUpper(int y, byte @NotNull [] target) {
        int blockHeight = 32 >> this.shiftY;
        this.cut(this.upperStarts, (y & (blockHeight - 1)) + blockHeight, target);
    }

    private void cut(int[] starts, int line, byte[] target) {
        byte[] samples = this.samples;
        int blockBytes = this.blockBytes;
        int row = line * this.stride;
        for (int block = 0; block < this.blocks; block++) {
            int from = starts[block] + row;
            int to = block * blockBytes;
            // A loop would take noticeably longer for so few bytes
            copy(samples, from, target, to);
            if (blockBytes >= 32) copy(samples, from + 16, target, to + 16);
            if (blockBytes == 64) {
                copy(samples, from + 32, target, to + 32);
                copy(samples, from + 48, target, to + 48);
            }
        }
        if (!this.overlap) return;
        if (this.shiftX == 0) {
            this.blendTwoColumns(starts, row, target);
        } else {
            this.blendOneColumn(starts, row, target);
        }
    }

    /** Copies 16 bytes. */
    private static void copy(byte[] source, int from, byte[] target, int to) {
        LONGS.set(target, to, (long) LONGS.get(source, from));
        LONGS.set(target, to + 8, (long) LONGS.get(source, from + 8));
    }

    /**
     * Mixes the first two samples of every block with the two samples after the block on its left side.
     */
    private void blendTwoColumns(int[] starts, int row, byte[] target) {
        int bits = 8 << this.pixelShift;
        int unused = 32 - bits;
        int mask = -1 >>> unused;
        int left = (int) INTS.get(this.samples, starts[0] + row + this.blockBytes);
        for (int block = 1; block < this.blocks; block++) {
            int from = starts[block] + row;
            int right = (int) INTS.get(this.samples, from);
            // With 8 bits, the ints have two more samples in their upper half, which stay
            int first = this.blend((left << unused) >> unused, 27, (right << unused) >> unused, 17);
            int second = this.blend((left << (unused - bits)) >> unused, 17, (right << (unused - bits)) >> unused, 27);
            INTS.set(target, block * this.blockBytes, (right & ~(mask | (mask << bits))) | (first & mask) | ((second & mask) << bits));
            left = (int) INTS.get(this.samples, from + this.blockBytes);
        }
    }

    /**
     * Mixes the first sample of every block with the sample after the block on its left side.
     */
    private void blendOneColumn(int[] starts, int row, byte[] target) {
        int unused = 32 - (8 << this.pixelShift);
        int mask = -1 >>> unused;
        int left = (int) INTS.get(this.samples, starts[0] + row + this.blockBytes);
        for (int block = 1; block < this.blocks; block++) {
            int from = starts[block] + row;
            int right = (int) INTS.get(this.samples, from);
            int first = this.blend((left << unused) >> unused, 23, (right << unused) >> unused, 22);
            INTS.set(target, block * this.blockBytes, (right & ~mask) | (first & mask));
            left = (int) INTS.get(this.samples, from + this.blockBytes);
        }
    }

    private int blend(int left, int leftWeight, int right, int rightWeight) {
        return Math.max(this.min, Math.min(this.max, ((left * leftWeight) + (right * rightWeight) + 16) >> 5));
    }

}
