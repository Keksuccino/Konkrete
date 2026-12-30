package de.keksuccino.persephone.media.video.vp9.parse;

import de.keksuccino.persephone.media.video.vp9.Vp9Constants;
import de.keksuccino.persephone.media.video.vp9.Vp9Tables;
import org.jetbrains.annotations.NotNull;
import java.util.Arrays;

/**
 * What the syntax of a block needs to know about the blocks directly above and on the left, mostly to calculate contexts. There is one entry per 8 luma pixels: for the row above as wide as the frame,
 * for the column on the left as high as a superblock. Most of it is packed into one int per entry, so a block only has to read and write a single value per position.<br>
 * Entries without an available block have default values that give the contexts of unavailable neighbors, so most contexts don't have to check AvailU and AvailL (if there is a block above and on the
 * left).<br><br>
 *
 * The contexts are only right if these calls happen in this order:
 * <ol>
 *     <li>{@link #startTileColumn} at the start of a tile column.</li>
 *     <li>{@link #startSuperblockRow()} at the start of every superblock row.</li>
 *     <li>{@link #startBlock} for every block, before anything of it gets read.</li>
 *     <li>{@link #finishBlock} after the block, when all of its fields have their final values.</li>
 * </ol>
 */
final class BlockContexts {

    /** 3 bits: base 2 logarithm of the width (above) or height (left) in units of 4 pixels. */
    private static final int SIZE_MASK = 7;
    /** 1 bit: skip. */
    static final int SKIP_SHIFT = 3;
    /** 2 bits: tx_size. */
    private static final int TX_SIZE_SHIFT = 4;
    /** 4 bits: ref_frame[ 0 ] | ref_frame[ 1 ] &lt;&lt; 2 like in {@link MotionVectorMap}, or {@link #NO_BLOCK}. See {@link ReferenceContexts}. */
    private static final int REFS_SHIFT = 6;
    private static final int REFS_MASK = 15;
    /** 2 bits: interp_filter, 3 for intra blocks. */
    private static final int FILTER_SHIFT = 10;
    /** 4 bits: mode_2_counter, for the context of inter_mode. */
    private static final int MODE_COUNTER_SHIFT = 12;
    private static final int MODE_COUNTER_MASK = 15;
    /** 1 bit: seg_id_predicted. */
    static final int SEG_ID_PREDICTED_SHIFT = 16;
    /** 1 bit: if it's an inter block smaller than 8x8, so {@link #aboveMvs} or {@link #leftMvs} are set. */
    private static final int SMALL_INTER = 1 << 17;

    /** Value for the reference frames if there is no block. A real block can't have a second reference frame without a first one. */
    static final int NO_BLOCK = 1 << 2;
    /** No partition is larger than 64 pixels, the other values are the ones of an intra block without skip. The counter of the mode is 0, because unavailable blocks don't count. */
    private static final int UNAVAILABLE = 4 | (NO_BLOCK << REFS_SHIFT) | (3 << FILTER_SHIFT);
    /** mode_2_counter for intra modes and for the inter modes, starting with NEARESTMV. */
    private static final int INTRA_COUNTER = 9;
    private static final int[] INTER_COUNTERS = {0, 0, 3, 1};

    /** The entries of the blocks above and on the left of the current block. */
    int above;
    int left;

    private int[] aboveInfo = new int[0];
    private final int[] leftInfo = new int[8];
    /**
     * The motion vectors of the blocks above and on the left, in the format of {@link MotionVectorMap}. Only for blocks smaller than 8x8, because their parts have different ones.
     * {@link MotionVectorMap} already has part 3 (bottom right), so this is the other part that touches the current block: part 2 (bottom left) of a block above, and part 1 (top right) of a block on
     * the left.
     */
    private long[] aboveMvs = new long[0];
    private final long[] leftMvs = new long[8];
    /** The intra modes directly above and on the left, one entry per 4 luma pixels. Only for intra frames. */
    byte[] aboveModes = new byte[0];
    final byte[] leftModes = new byte[16];
    /**
     * AboveNonzeroContext and LeftNonzeroContext: which 4x4 blocks above and on the left have coefficients. {@link ResidualParser} explains the bits. The first one has a long for every superblock
     * column of the frame, the second one only belongs to the current superblock.
     */
    long[] aboveNonzero = new long[0];
    long leftNonzero;

    private boolean isIntraFrame;

    /**
     * Forgets all blocks above and makes room for the frame (clear_above_context). It only has to happen once per tile column, because the tiles below each other depend on each other.
     */
    void startTileColumn(int miCols, boolean isIntraFrame) {
        this.isIntraFrame = isIntraFrame;
        // A whole superblock more, so blocks can look over the edge of the frame
        int length = (miCols + 15) & ~7;
        if (this.aboveInfo.length < length) {
            this.aboveInfo = new int[length];
            this.aboveMvs = new long[length];
            this.aboveModes = new byte[length * 2];
            this.aboveNonzero = new long[length >> 3];
        }
        Arrays.fill(this.aboveInfo, UNAVAILABLE);
        Arrays.fill(this.aboveModes, (byte) Vp9Constants.DC_PRED);
        Arrays.fill(this.aboveNonzero, 0L);
    }

    /**
     * Forgets all blocks on the left (clear_left_context), because every superblock row starts at the left edge of the tile.
     */
    void startSuperblockRow() {
        Arrays.fill(this.leftInfo, UNAVAILABLE);
        Arrays.fill(this.leftModes, (byte) Vp9Constants.DC_PRED);
        this.leftNonzero = 0L;
    }

    /**
     * Loads the neighbors of a block. The methods for contexts without a position belong to the block of the last call.
     */
    void startBlock(int miRow, int miCol) {
        this.above = this.aboveInfo[miCol];
        this.left = this.leftInfo[miRow & 7];
    }

    /**
     * Stores everything of the current block for the blocks below and on the right. Positions outside of the frame keep the default values.
     */
    void finishBlock(@NotNull Block block, int segIdPredicted) {
        int info = ((block.skip ? 1 : 0) << SKIP_SHIFT) | (block.txSize << TX_SIZE_SHIFT) | (segIdPredicted << SEG_ID_PREDICTED_SHIFT);
        if (block.isInter) {
            info |= ((block.refFrame0 | (block.refFrame1 << 2)) << REFS_SHIFT) | (block.interpFilter << FILTER_SHIFT) | (INTER_COUNTERS[block.interMode - Vp9Constants.NEARESTMV] << MODE_COUNTER_SHIFT);
            if (block.isSmall()) {
                info |= SMALL_INTER;
                this.aboveMvs[block.miCol] = pack(block.mvs, 2);
                this.leftMvs[block.miRow & 7] = pack(block.mvs, 1);
            }
        } else {
            info |= (3 << FILTER_SHIFT) | (INTRA_COUNTER << MODE_COUNTER_SHIFT);
        }
        fill(this.aboveInfo, block.miCol, block.visibleWidth8, info | Vp9Tables.BLOCK_WIDTH_4_LOG2[block.size]);
        fill(this.leftInfo, block.miRow & 7, block.visibleHeight8, info | Vp9Tables.BLOCK_HEIGHT_4_LOG2[block.size]);
        if (this.isIntraFrame && !block.isSmall()) {
            Arrays.fill(this.aboveModes, block.miCol * 2, (block.miCol + block.visibleWidth8) * 2, (byte) (block.intraModes & 15));
            Arrays.fill(this.leftModes, (block.miRow & 7) * 2, ((block.miRow & 7) + block.visibleHeight8) * 2, (byte) (block.intraModes & 15));
        }
    }

    private static void fill(int[] entries, int start, int count, int value) {
        for (int i = start; i < (start + count); i++) {
            entries[i] = value;
        }
    }

    private static long pack(int[] mvs, int part) {
        return ((long) mvs[(part * 2) + 1] << 32) | (mvs[part * 2] & 0xFFFFFFFFL);
    }

    // Contexts of the current block

    /**
     * @param sizeLog2 Base 2 logarithm of the block size in units of 4 luma pixels, 1 to 4.
     */
    int partitionContext(int miRow, int miCol, int sizeLog2) {
        int above = ((this.aboveInfo[miCol] & SIZE_MASK) < sizeLog2) ? 1 : 0;
        int left = ((this.leftInfo[miRow & 7] & SIZE_MASK) < sizeLog2) ? 2 : 0;
        return ((sizeLog2 - 1) * 4) + left + above;
    }

    int skipContext() {
        return ((this.above >> SKIP_SHIFT) & 1) + ((this.left >> SKIP_SHIFT) & 1);
    }

    int segIdPredictedContext() {
        return ((this.above >> SEG_ID_PREDICTED_SHIFT) & 1) + ((this.left >> SEG_ID_PREDICTED_SHIFT) & 1);
    }

    int txSizeContext(int maxTxSize) {
        int above = txSizeOf(this.above, maxTxSize);
        int left = txSizeOf(this.left, maxTxSize);
        if (!isAvailable(this.left)) left = above;
        if (!isAvailable(this.above)) above = left;
        return ((above + left) > maxTxSize) ? 1 : 0;
    }

    private static int txSizeOf(int info, int maxTxSize) {
        return (!isAvailable(info) || (((info >> SKIP_SHIFT) & 1) != 0)) ? maxTxSize : ((info >> TX_SIZE_SHIFT) & 3);
    }

    private static boolean isAvailable(int info) {
        return ((info >> REFS_SHIFT) & REFS_MASK) != NO_BLOCK;
    }

    int interpFilterContext() {
        int above = (this.above >> FILTER_SHIFT) & 3;
        int left = (this.left >> FILTER_SHIFT) & 3;
        if (left == above) return left;
        return (left == 3) ? above : (above == 3) ? left : 3;
    }

    /**
     * The reference frames of both neighbors as index for the tables of {@link ReferenceContexts}.
     */
    int referenceIndex() {
        return ((this.above >> REFS_SHIFT) & REFS_MASK) | (((this.left >> REFS_SHIFT) & REFS_MASK) << 4);
    }

    // For the prediction of motion vectors. The first two candidates are always directly above or on the left

    /**
     * mode_2_counter of the block above, a number for its mode that the context of inter_mode needs. 0 if there is no block.
     */
    int aboveModeCounter(int miCol) {
        return (this.aboveInfo[miCol] >> MODE_COUNTER_SHIFT) & MODE_COUNTER_MASK;
    }

    /**
     * mode_2_counter of the block on the left, like {@link #aboveModeCounter}.
     *
     * @param miRow Has to be in the current superblock row. Can be below the frame, there is never a block then.
     */
    int leftModeCounter(int miRow) {
        return (this.leftInfo[miRow & 7] >> MODE_COUNTER_SHIFT) & MODE_COUNTER_MASK;
    }

    /**
     * If the block above is an inter block smaller than 8x8, so {@link #abovePart} has its motion vectors.
     */
    boolean hasAbovePart(int miCol) {
        return (this.aboveInfo[miCol] & SMALL_INTER) != 0;
    }

    /**
     * If the block on the left is an inter block smaller than 8x8, so {@link #leftPart} has its motion vectors.
     */
    boolean hasLeftPart(int miRow) {
        return (this.leftInfo[miRow & 7] & SMALL_INTER) != 0;
    }

    /**
     * The motion vectors at the bottom left of the block above. Only valid if {@link #hasAbovePart}, otherwise they belong to an older block.
     */
    long abovePart(int miCol) {
        return this.aboveMvs[miCol];
    }

    /**
     * The motion vectors at the top right of the block on the left. Only valid if {@link #hasLeftPart}, otherwise they belong to an older block.
     */
    long leftPart(int miRow) {
        return this.leftMvs[miRow & 7];
    }

}
