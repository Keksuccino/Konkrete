package de.keksuccino.persephone.media.video.player.loop;

import de.keksuccino.persephone.media.video.decoder.frame.PixelFormat;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Arrays;

import static de.keksuccino.persephone.media.util.ByteAccess.LONGS;

/**
 * Stores the pixels of a picture as differences, and turns them back into exactly the same pixels. It works with one row of blocks of a plane at a time. A block has 8x8 pixels, only the last row of blocks can be lower.
 * <br><br>
 *
 * <b>The format of a row of blocks:</b> first one bit per block, in longs for 64 blocks each. It's set if the block isn't the same as in the picture before. Then all of these blocks from the left to the right:
 * <pre>
 * [header]   bits 0 to 3: how many bits every difference has. With 8-bit video, 8 means that these are the pixels themselves instead.
 *            {@link #FROM_ABOVE}: these are the differences to the row of pixels above, otherwise to the same pixels of the picture before
 *            {@link #PARTIAL}: some rows are the same as in the picture before
 *            {@link #HAS_BASE}: the lowest difference isn't the default one
 * [mask]     only with PARTIAL: one byte with a bit for every row of pixels that isn't the same
 * [base]     only with HAS_BASE: the lowest difference. Without it, it's -(2 ^ bits / 2), so the differences are around 0.
 * [rows]     for every row of pixels that isn't the same: 8 differences minus the base, without any space between them. So a row has as many bytes as a difference has bits.
 * </pre>
 * There are two reasons for having two kinds of differences. If nothing moves, the picture before is the best guess. If something moves or a new scene starts, the pixels in a block are still similar to their neighbors.
 * Both only need an addition to get the pixels back.<br><br>
 *
 * <b>Calculating:</b> a long has several pixels, one per "lane". Adding or subtracting whole longs is exact as long as the final result of every lane fits into it. It doesn't matter if lanes borrow from each other on the
 * way, because that's undone again until the end. So negative differences and bases need no special treatment.<br><br>
 *
 * Pixels on the right of the picture, up to the end of the last block, get the value of the last visible pixel. The ones in the frames of a decoder are leftovers that change all the time, and nobody sees them.
 */
abstract class BlockRows {

    /** Width and height of a block in pixels. */
    static final int BLOCK_SIZE = 8;
    /** How many bytes after the end of a row of blocks can get read or written, because all accesses have 8 bytes. */
    static final int SLACK = 8;

    static final int BITS_MASK = 15;
    static final int FROM_ABOVE = 1 << 4;
    static final int PARTIAL = 1 << 5;
    static final int HAS_BASE = 1 << 6;

    private static final int BLOCKS_PER_LONG = 64;
    /** Distance between two rows in {@link #edgeBefore} and {@link #edgeAfter}. */
    private static final int EDGE_STRIDE = 16;

    /** Larger than every position in a plane, but small enough for adding a row without an overflow. */
    static final int MAX_POSITION = (1 << 30) - 1;
    static final long LANES_16 = 0x0001000100010001L;

    private final int pixelShift;
    /** Copies of blocks that are only partly visible, with the row of pixels above them. */
    private final byte[] edgeBefore = new byte[EDGE_STRIDE * (BLOCK_SIZE + 1)];
    private final byte[] edgeAfter = new byte[EDGE_STRIDE * (BLOCK_SIZE + 1)];

    // Working memory for writing a row of blocks, allocated when it's needed. See findRanges and findRangesAbove
    private int[] lowest = new int[0];
    private int[] highest = new int[0];
    private int[] lowestAbove = new int[0];
    private int[] highestAbove = new int[0];
    /** The row of pixels above the first one of a plane. */
    private byte[] zeros = new byte[0];

    // The smallest way to store the current block that got found so far
    private int header;
    private int base;
    private int blockBytes;

    BlockRows(int pixelShift) {
        this.pixelShift = pixelShift;
    }

    @NotNull
    static BlockRows create(@NotNull PixelFormat format) {
        return (format.pixelShift() == 0) ? new ByteBlockRows() : new ShortBlockRows();
    }

    static int countBlocks(int pixels) {
        return (pixels + BLOCK_SIZE - 1) / BLOCK_SIZE;
    }

    /**
     * How many bytes a row of blocks can need at most, with {@link #SLACK}.
     */
    final int getMaxBytes(int width) {
        int blocks = countBlocks(width);
        return (((blocks + BLOCKS_PER_LONG - 1) / BLOCKS_PER_LONG) * Long.BYTES) + (blocks * this.getMaxBlockBytes()) + SLACK;
    }

    abstract int getMaxBlockBytes();

    /**
     * Stores a row of blocks.
     *
     * @param before The plane of the picture before, NULL if there is none. Then everything gets stored, so it can be read without knowing anything else.
     * @param beforeStart Index of the first pixel of the row of blocks in there.
     * @param after The plane of the picture. The row of pixels above the row of blocks gets read too, except for the first one.
     * @param width Visible width of the plane in pixels.
     * @param rows How many rows of pixels are visible, 1 to 8.
     * @param first If it's the first row of blocks of the plane, so there are no pixels above it.
     * @param target Needs space for {@link #getMaxBytes}.
     * @return Index of the first byte after the data.
     */
    final int write(byte @Nullable [] before, int beforeStart, int beforeStride, byte @NotNull [] after, int afterStart, int afterStride, int width, int rows, boolean first, byte @NotNull [] target, int position) {
        int blocks = countBlocks(width);
        int fullBlocks = width / BLOCK_SIZE;
        int blockBytes = BLOCK_SIZE << this.pixelShift;
        if (fullBlocks < blocks) {
            int offset = fullBlocks * blockBytes;
            int visibleBytes = (width << this.pixelShift) - offset;
            if (before != null) this.copyEdge(before, beforeStart + offset, beforeStride, visibleBytes, rows, first, this.edgeBefore);
            this.copyEdge(after, afterStart + offset, afterStride, visibleBytes, rows, first, this.edgeAfter);
        }
        this.allocateRanges(blocks);
        int firstBlock = 0;
        int endBlock = blocks;
        if (before != null) {
            this.findRanges(before, beforeStart, beforeStride, after, afterStart, afterStride, blocks, fullBlocks, rows);
            while ((firstBlock < endBlock) && this.isUnchanged(firstBlock)) firstBlock++;
            while ((firstBlock < endBlock) && this.isUnchanged(endBlock - 1)) endBlock--;
        }
        if (firstBlock < endBlock) this.findRangesAbove(after, afterStart, afterStride, blocks, fullBlocks, firstBlock, endBlock, rows, first);
        for (int start = 0; start < blocks; start += BLOCKS_PER_LONG) {
            int bitsPosition = position;
            long changed = 0L;
            position += Long.BYTES;
            for (int block = start, end = Math.min(blocks, start + BLOCKS_PER_LONG); block < end; block++) {
                if ((before != null) && this.isUnchanged(block)) continue;
                changed |= 1L << (block - start);
                int offset = block * blockBytes;
                if (block < fullBlocks) {
                    position = this.writeBlock(block, before, beforeStart + offset, beforeStride, after, afterStart + offset, afterStride, rows, first, target, position);
                } else {
                    position = this.writeBlock(block, (before != null) ? this.edgeBefore : null, EDGE_STRIDE, EDGE_STRIDE, this.edgeAfter, EDGE_STRIDE, EDGE_STRIDE, rows, first, target, position);
                }
            }
            LONGS.set(target, bitsPosition, changed);
        }
        return position;
    }

    private void allocateRanges(int blocks) {
        int columns = this.getColumn(blocks);
        if (this.lowest.length >= columns) return;
        this.lowest = new int[columns];
        this.highest = new int[columns];
        this.lowestAbove = new int[columns];
        this.highestAbove = new int[columns];
        this.zeros = new byte[columns * Integer.BYTES];
    }

    /** Copies the visible part of a block with the row above it, and repeats the last visible pixel of every row. */
    private void copyEdge(byte[] plane, int start, int stride, int visibleBytes, int rows, boolean first, byte[] edge) {
        int pixelBytes = 1 << this.pixelShift;
        for (int row = first ? 0 : -1; row < rows; row++) {
            int target = (row + 1) * EDGE_STRIDE;
            System.arraycopy(plane, start + (row * stride), edge, target, visibleBytes);
            for (int i = visibleBytes; i < (BLOCK_SIZE * pixelBytes); i++) {
                edge[target + i] = edge[target + i - pixelBytes];
            }
        }
    }

    /**
     * Finds the lowest and the highest difference to the picture before in every block. That's the slowest part of writing, so whole rows of pixels get compared at once. The arrays have several columns per block, because
     * an int in the memory has several pixels, see {@link #addToRanges}.
     */
    private void findRanges(byte[] before, int beforeStart, int beforeStride, byte[] after, int afterStart, int afterStride, int blocks, int fullBlocks, int rows) {
        this.startRanges(this.lowest, this.highest, blocks);
        int blockColumns = this.getColumn(1);
        int fullColumns = this.getColumn(fullBlocks);
        for (int row = 0; row < rows; row++) {
            this.addToRanges(after, afterStart + (row * afterStride), before, beforeStart + (row * beforeStride), fullColumns, this.lowest, this.highest, 0);
            int edgeRow = (row + 1) * EDGE_STRIDE;
            if (fullBlocks < blocks) this.addToRanges(this.edgeAfter, edgeRow, this.edgeBefore, edgeRow, blockColumns, this.lowest, this.highest, fullColumns);
        }
    }

    /**
     * Does the same for the differences to the row above, but only from the first changed block to the last one. In calm videos, most of the picture doesn't need them.
     */
    private void findRangesAbove(byte[] after, int afterStart, int afterStride, int blocks, int fullBlocks, int firstBlock, int endBlock, int rows, boolean first) {
        this.startRanges(this.lowestAbove, this.highestAbove, blocks);
        int blockColumns = this.getColumn(1);
        int fullColumns = this.getColumn(fullBlocks);
        int start = this.getColumn(firstBlock);
        int count = this.getColumn(Math.min(endBlock, fullBlocks)) - start;
        for (int row = 0; row < rows; row++) {
            boolean nothingAbove = first && (row == 0);
            int position = afterStart + (row * afterStride) + (start * Integer.BYTES);
            if (count > 0) this.addToRanges(after, position, nothingAbove ? this.zeros : after, nothingAbove ? 0 : (position - afterStride), count, this.lowestAbove, this.highestAbove, start);
            int edgeRow = (row + 1) * EDGE_STRIDE;
            if (endBlock > fullBlocks) this.addToRanges(this.edgeAfter, edgeRow, nothingAbove ? this.zeros : this.edgeAfter, nothingAbove ? 0 : (edgeRow - EDGE_STRIDE), blockColumns, this.lowestAbove, this.highestAbove, fullColumns);
        }
    }

    /** The first column of a block in {@link #lowest} and the other arrays. */
    private int getColumn(int block) {
        return (block * (BLOCK_SIZE / Integer.BYTES)) << this.pixelShift;
    }

    private void startRanges(int[] lowest, int[] highest, int blocks) {
        int columns = this.getColumn(blocks);
        Arrays.fill(lowest, 0, columns, Integer.MAX_VALUE);
        Arrays.fill(highest, 0, columns, Integer.MIN_VALUE);
    }

    /**
     * Compares a row of pixels with another one. Every int of the row has its own column in the arrays, which get the lowest and the highest difference (pixel - reference) of its pixels.
     *
     * @param count How many ints the row has.
     * @param column The column of the first one.
     */
    abstract void addToRanges(byte @NotNull [] pixels, int position, byte @NotNull [] references, int referencePosition, int count, int @NotNull [] lowest, int @NotNull [] highest, int column);

    private boolean isUnchanged(int block) {
        return (this.getLowest(this.lowest, block) | this.getHighest(this.highest, block)) == 0;
    }

    private int getLowest(int[] columns, int block) {
        int index = this.getColumn(block);
        int lowest = Math.min(columns[index], columns[index + 1]);
        return (this.pixelShift == 0) ? lowest : Math.min(lowest, Math.min(columns[index + 2], columns[index + 3]));
    }

    private int getHighest(int[] columns, int block) {
        int index = this.getColumn(block);
        int highest = Math.max(columns[index], columns[index + 1]);
        return (this.pixelShift == 0) ? highest : Math.max(highest, Math.max(columns[index + 2], columns[index + 3]));
    }

    /**
     * Stores a single block that isn't the same as in the picture before. The parameters are the ones of {@link #write}, but the start is the one of the block.
     */
    private int writeBlock(int block, byte[] before, int beforeStart, int beforeStride, byte[] after, int afterStart, int afterStride, int rows, boolean first, byte[] target, int position) {
        int allRows = (1 << rows) - 1;
        int mask = allRows;
        // Everything that needs too many bits gets stored as it is
        this.header = this.getMaxBits() + 1;
        this.base = 0;
        this.blockBytes = 1 + (rows * (this.getMaxBits() + 1));
        if (before != null) {
            mask = this.findChangedRows(before, beforeStart, beforeStride, after, afterStart, afterStride, rows);
            this.tryRange(this.getLowest(this.lowest, block), this.getHighest(this.highest, block), (mask != allRows) ? PARTIAL : 0, Integer.bitCount(mask), (mask != allRows) ? 2 : 1);
        }
        this.tryRange(this.getLowest(this.lowestAbove, block), this.getHighest(this.highestAbove, block), FROM_ABOVE, rows, 1);
        int header = this.header;
        target[position++] = (byte) header;
        if ((header & PARTIAL) != 0) target[position++] = (byte) mask;
        else mask = allRows;
        if ((header & HAS_BASE) != 0) position = this.writeBase(this.base, target, position);
        int bits = header & BITS_MASK;
        byte[] references = before;
        int referenceStart = beforeStart;
        int referenceStride = beforeStride;
        if ((header & FROM_ABOVE) != 0) {
            references = after;
            referenceStart = afterStart - afterStride;
            referenceStride = afterStride;
            if (first) {
                this.writeRows(this.zeros, 0, 0, after, afterStart, afterStride, 1, bits, this.base, target, position);
                position += bits;
                mask &= ~1;
            }
        } else if (bits > this.getMaxBits()) {
            references = this.zeros;
            referenceStart = 0;
            referenceStride = 0;
        }
        this.writeRows(references, referenceStart, referenceStride, after, afterStart, afterStride, mask, bits, this.base, target, position);
        return position + (Integer.bitCount(mask) * bits);
    }

    /**
     * Returns a mask with a bit for every row that isn't the same.
     */
    abstract int findChangedRows(byte @NotNull [] before, int beforeStart, int beforeStride, byte @NotNull [] after, int afterStart, int afterStride, int rows);

    abstract int writeBase(int base, byte @NotNull [] target, int position);

    /**
     * Stores (pixel - reference - base) for 8 pixels in every row. Can write up to {@link #SLACK} bytes too much.
     *
     * @param mask A bit for every row that gets stored.
     * @param bits How many bits every value gets. All of them are small enough and not negative.
     */
    abstract void writeRows(byte @NotNull [] references, int referenceStart, int referenceStride, byte @NotNull [] pixels, int start, int stride, int mask, int bits, int base, byte @NotNull [] target, int position);

    /** The highest number of bits that a difference can have. Blocks that need more contain the pixels themselves, with one more bit. */
    abstract int getMaxBits();

    abstract int getBaseBytes();

    abstract boolean isValidBase(int base);

    /**
     * Uses a kind of differences if it needs fewer bytes than everything before.
     *
     * @param flags The flags for the header.
     * @param rows How many rows get stored.
     * @param overhead How many bytes the block needs in front of its rows, without the base.
     */
    private void tryRange(int lowest, int highest, int flags, int rows, int overhead) {
        int bits = countBits(lowest, highest);
        if ((bits <= this.getMaxBits()) && ((overhead + (rows * bits)) < this.blockBytes)) {
            this.header = flags | bits;
            this.base = -((1 << bits) >> 1);
            this.blockBytes = overhead + (rows * bits);
        }
        bits = Integer.SIZE - Integer.numberOfLeadingZeros(highest - lowest);
        int bytes = overhead + this.getBaseBytes() + (rows * bits);
        if ((bits > this.getMaxBits()) || (bytes >= this.blockBytes) || !this.isValidBase(lowest)) return;
        this.header = flags | HAS_BASE | bits;
        this.base = lowest;
        this.blockBytes = bytes;
    }

    /**
     * How many bits differences need without a base: 0 bits for 0, one bit for -1 and 0, two bits for -2 to 1, and so on.
     */
    private static int countBits(int lowest, int highest) {
        if ((lowest | highest) == 0) return 0;
        return Integer.SIZE + 1 - Integer.numberOfLeadingZeros(Math.max(~lowest, Math.max(highest, 0)));
    }

    /**
     * Reads a row of blocks. The parameters have to be the same as for {@link #write}.
     *
     * @param pixels Has to have the pixels of the picture before in the row of blocks, and already the new ones in the row of pixels above it.
     * @return Index of the first byte after the data.
     */
    final int read(byte @NotNull [] source, int position, byte @NotNull [] pixels, int start, int stride, int width, int rows, boolean first) {
        int blocks = countBlocks(width);
        int blockBytes = BLOCK_SIZE << this.pixelShift;
        for (int block = 0; block < blocks; block += BLOCKS_PER_LONG) {
            long changed = (long) LONGS.get(source, position);
            position += Long.BYTES;
            for (; changed != 0L; changed &= changed - 1L) {
                position = this.readBlock(source, position, pixels, start + ((block + Long.numberOfTrailingZeros(changed)) * blockBytes), stride, rows, first);
            }
        }
        return position;
    }

    abstract int readBlock(byte @NotNull [] source, int position, byte @NotNull [] pixels, int start, int stride, int rows, boolean first);

}
