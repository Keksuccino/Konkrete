package de.keksuccino.persephone.media.video.vp9.filter;

import de.keksuccino.persephone.media.video.vp9.Vp9Constants;
import de.keksuccino.persephone.media.video.vp9.Vp9Tables;
import de.keksuccino.persephone.media.video.vp9.frame.DecodingFrame;
import org.jetbrains.annotations.NotNull;
import java.util.Arrays;

/**
 * What the loop filter has to know about the blocks of a frame. The reconstruction adds the blocks of a superblock, and the same task filters it after the reconstruction of the next one. No other
 * superblock row reads them.<br><br>
 *
 * All edges are on the left or the top side of units with 8 pixels of their plane, or in the middle of them. A "line" is a row of 8 neighbor units along the edges: a column of the superblock
 * for vertical edges, a row for horizontal ones. That way, both directions have the same format:
 * <ul>
 *     <li>Edges are masks with one bit per unit of a superblock, 8 bits per line. Chroma only uses the first 4 units of the first 4 lines. For both kinds of planes, there is one mask per
 *     transform size (4, 8, and 16 for all larger ones), and one for the edges in the middle of the units, which only blocks with 4x4 transforms have.</li>
 *     <li>The levels are one long per line with 8 bits per luma unit.</li>
 * </ul>
 * Every superblock has its own longs, so threads can work on different ones at the same time.
 */
public final class LoopFilterInfo {

    // The longs of one direction of a superblock
    static final int LUMA_EDGES = 0;
    static final int CHROMA_EDGES = 4;
    static final int LEVELS = 8;
    /** Index of the mask with the edges in the middle of the units, relative to LUMA_EDGES and CHROMA_EDGES. The masks before it have the transform size as index. */
    static final int MIDDLE = 3;
    private static final int DIRECTION_LONGS = 16;
    private static final int SUPERBLOCK_LONGS = 2 * DIRECTION_LONGS;

    static final long ONES = 0x0101010101010101L;
    /** The units with a transform edge, with the transform size as index. */
    private static final long[] TRANSFORM_LINES = {-1L, -1L, 0x00FF00FF00FF00FFL, 0x000000FF000000FFL};
    private static final int BLOCK_SIZES = Vp9Constants.BLOCK_64X64 + 1;
    /** The units of a block in the first corner of a superblock, at {@code vertical ? block size : BLOCK_SIZES + block size}. */
    private static final long[] LUMA_UNITS = new long[2 * BLOCK_SIZES];
    private static final long[] CHROMA_UNITS = new long[2 * BLOCK_SIZES];

    static {
        for (int blockSize = 0; blockSize < BLOCK_SIZES; blockSize++) {
            int width = Vp9Tables.BLOCK_WIDTH_8[blockSize];
            int height = Vp9Tables.BLOCK_HEIGHT_8[blockSize];
            LUMA_UNITS[blockSize] = getUnits(width, height);
            LUMA_UNITS[BLOCK_SIZES + blockSize] = getUnits(height, width);
            CHROMA_UNITS[blockSize] = getUnits((width + 1) >> 1, (height + 1) >> 1);
            CHROMA_UNITS[BLOCK_SIZES + blockSize] = getUnits((height + 1) >> 1, (width + 1) >> 1);
        }
    }

    /** The longs of all superblocks. */
    long @NotNull [] data = new long[0];
    private int superblockColumns;
    private boolean enabled;

    /** A mask with the first units of the first lines. Both numbers can be 0 to 8. */
    static long getUnits(int lines, int length) {
        // Shifting by 64 at once would do nothing
        return (((1L << length) - 1L) * ONES) & ~((-1L << (4 * lines)) << (4 * lines));
    }

    /**
     * Decides if the frame gets filtered, and makes room for its superblocks. Has to get called before the first block of a frame. The header and {@link DecodingFrame#skipLoopFilter} have to be set
     * before.
     */
    public void prepare(@NotNull DecodingFrame frame) {
        this.enabled = (frame.header.loopFilterLevel != 0) && !frame.skipLoopFilter;
        if (!this.enabled) return;
        this.superblockColumns = frame.header.sb64Cols;
        int length = frame.header.sb64Rows * this.superblockColumns * SUPERBLOCK_LONGS;
        if (this.data.length < length) this.data = new long[length];
    }

    /**
     * If the frame gets filtered at all.
     */
    public boolean isEnabled() {
        return this.enabled;
    }

    /**
     * Deletes the edges and levels that an older frame left in a superblock. Has to get called before its first block, because {@link #addBlock} only adds edges. Must not get called if the filter
     * isn't {@link #isEnabled() enabled}, because there is no room for the superblock then.
     *
     * @param row Superblock row in the frame.
     */
    public void startSuperblock(int row, int column) {
        int start = this.getStart(row, column, true);
        Arrays.fill(this.data, start, start + SUPERBLOCK_LONGS, 0L);
    }

    /**
     * Adds a block. Only gets called if the filter is enabled. Blocks can reach over the edges of the frame.
     *
     * @param miRow Position in units of 8 luma pixels.
     * @param level Level of the filter, 0 to 63.
     * @param skippedInter If it's an inter block without coefficients, so there are no transform blocks whose edges need a filter.
     */
    public void addBlock(int miRow, int miCol, int blockSize, int txSize, int chromaTxSize, int level, boolean skippedInter) {
        // The level of an edge is the one of the block behind it, so the other blocks don't matter
        if (level == 0) return;
        int row = miRow & 7;
        int column = miCol & 7;
        int start = this.getStart(miRow >> 3, miCol >> 3, true);
        this.addEdges(start, blockSize, column, row, txSize, chromaTxSize, level, skippedInter);
        this.addEdges(start + DIRECTION_LONGS, BLOCK_SIZES + blockSize, row, column, txSize, chromaTxSize, level, skippedInter);
    }

    /**
     * Adds the edges of a block in one direction.
     *
     * @param units Index in the tables with the units of blocks.
     * @param line The first line of the block in the superblock.
     * @param unit The first unit of the block in the line.
     */
    private void addEdges(int start, int units, int line, int unit, int txSize, int chromaTxSize, int level, boolean skippedInter) {
        long[] data = this.data;
        long luma = LUMA_UNITS[units];
        addEdges(data, start + LUMA_EDGES, luma, (8 * line) + unit, txSize, skippedInter);
        // A chroma unit belongs to 4 luma units, and the block with the first one of them decides about it
        if (((line | unit) & 1) == 0) addEdges(data, start + CHROMA_EDGES, CHROMA_UNITS[units], (4 * line) + (unit >> 1), chromaTxSize, skippedInter);
        // The mask of the first line, with 8 bits instead of 1 per unit
        long levels = (spreadBits((int) luma & 0xFF) & (level * ONES)) << (8 * unit);
        for (int i = start + LEVELS + line; luma != 0L; i++, luma >>>= 8) {
            data[i] |= levels;
        }
    }

    private static void addEdges(long[] data, int masks, long units, int shift, int txSize, boolean skippedInter) {
        long edges = units & (skippedInter ? 0xFFL : TRANSFORM_LINES[txSize]);
        data[masks + Math.min(txSize, Vp9Constants.TX_16X16)] |= edges << shift;
        if ((txSize == Vp9Constants.TX_4X4) && !skippedInter) data[masks + MIDDLE] |= units << shift;
    }

    /** Turns 8 bits into 8 bytes that are 0xFF for every bit that is set. */
    static long spreadBits(int bits) {
        // One bit in every byte, which then gets spread to all of its bits
        long units = (((bits * ONES) & 0x8040201008040201L) + (127L * ONES)) & (128L * ONES);
        return (units << 1) - (units >>> 7);
    }

    /** Index of the first long of a superblock for the vertical or the horizontal edges. */
    int getStart(int row, int column, boolean vertical) {
        return (((row * this.superblockColumns) + column) * SUPERBLOCK_LONGS) + (vertical ? 0 : DIRECTION_LONGS);
    }

}
