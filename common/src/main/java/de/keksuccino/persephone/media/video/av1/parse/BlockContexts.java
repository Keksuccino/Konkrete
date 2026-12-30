package de.keksuccino.persephone.media.video.av1.parse;

import de.keksuccino.persephone.media.video.av1.Av1Constants;
import de.keksuccino.persephone.media.video.av1.Av1Tables;
import de.keksuccino.persephone.media.video.av1.header.FrameHeader;
import org.jetbrains.annotations.NotNull;
import java.util.Arrays;

/**
 * What the syntax of a block needs to know about the blocks directly above and on the left, because they decide which probabilities its symbols have. There is one entry per 4
 * luma pixels: for the row above as wide as the frame, for the column on the left as high as a superblock. Most of it is packed into one int per entry, so a block only has to
 * read and write a single value per position.<br>
 * Entries without an available block have default values that give the contexts of unavailable neighbors, so most contexts don't have to check AvailU and AvailL.<br><br>
 *
 * The methods have to get called in this order:
 * <ol>
 *     <li>{@link #startTile} for every tile.</li>
 *     <li>{@link #startSuperblockRow()} for every superblock row, because there is nothing on the left side of the first block.</li>
 *     <li>{@link #startBlock(int, int)} for every block, before anything of it gets read.</li>
 *     <li>{@link #finishBlock(Block)} after everything of the block got read and written.</li>
 * </ol>
 */
final class BlockContexts {

    /** 5 bits: MiSize. */
    static final int SIZE_MASK = 31;
    /** 1 bit each: skip, skip_mode, is_inter, comp_group_idx and compound_idx. */
    static final int SKIP_SHIFT = 5;
    static final int SKIP_MODE_SHIFT = 6;
    static final int INTER_SHIFT = 7;
    static final int COMP_GROUP_IDX_SHIFT = 8;
    static final int COMPOUND_IDX_SHIFT = 9;
    /** 3 bits each: RefFrame[ 0 ] and RefFrame[ 1 ]. The second one is 0 for both INTRA_FRAME and NONE, because no context needs the difference. */
    static final int REF0_SHIFT = 10;
    static final int REF1_SHIFT = 13;
    /** 2 bits each: interp_filter[ 0 ] and interp_filter[ 1 ]. */
    static final int FILTER_Y_SHIFT = 16;
    static final int FILTER_X_SHIFT = 18;
    /** 5 bits: YMode. */
    static final int MODE_SHIFT = 20;

    // The largest size never looks like a partitioned neighbor. All other values are 0: not skip, INTRA_FRAME, DC_PRED.
    private static final int UNAVAILABLE = Av1Constants.BLOCK_128X128;
    // 64 pixels, see get_above_tx_width
    private static final byte UNAVAILABLE_TX = 16;

    /** The entries of the blocks above and on the left of the current block, set by {@link #startBlock(int, int)}. The SHIFT constants describe the bits. */
    int above;
    int left;

    int[] aboveInfo = new int[0];
    final int[] leftInfo = new int[32];
    /** Width (above) and height (left) of the nearest transform blocks, or of the whole block if it's an inter block with skip, in units of 4 pixels. Only filled for TX_MODE_SELECT. */
    byte[] aboveTx = new byte[0];
    final byte[] leftTx = new byte[32];
    // 1 if the chroma mode is one of the smooth modes, one entry per 4 chroma pixels. Blocks without chroma don't change it.
    private byte[] aboveSmoothChroma = new byte[0];
    private final byte[] leftSmoothChroma = new byte[32];

    private boolean selectTx;
    private int chromaShiftX;
    private int chromaShiftY;

    void startTile(@NotNull FrameHeader header, int miColStart, int miColEnd) {
        int length = header.miCols + 32;
        if (this.aboveInfo.length < length) {
            this.aboveInfo = new int[length];
            this.aboveTx = new byte[length];
            this.aboveSmoothChroma = new byte[length];
        }
        Arrays.fill(this.aboveInfo, miColStart, miColEnd, UNAVAILABLE);
        Arrays.fill(this.aboveTx, miColStart, miColEnd, UNAVAILABLE_TX);
        this.chromaShiftX = header.sequence.subsamplingX;
        this.chromaShiftY = header.sequence.subsamplingY;
        // Tiles always start and end at even positions
        Arrays.fill(this.aboveSmoothChroma, miColStart >> this.chromaShiftX, miColEnd >> this.chromaShiftX, (byte) 0);
        this.selectTx = header.txMode == Av1Constants.TX_MODE_SELECT;
    }

    void startSuperblockRow() {
        Arrays.fill(this.leftInfo, UNAVAILABLE);
        Arrays.fill(this.leftTx, UNAVAILABLE_TX);
        Arrays.fill(this.leftSmoothChroma, (byte) 0);
    }

    /**
     * Loads the entries of the neighbors into {@link #above} and {@link #left}.
     */
    void startBlock(int miRow, int miCol) {
        this.above = this.aboveInfo[miCol];
        this.left = this.leftInfo[miRow & 31];
    }

    /**
     * Stores a block for the blocks below and on the right of it. It overwrites what the neighbors of the block left, so it has to come after everything that still needs
     * them, like {@link CommandWriter#write}.<br>
     * If the block has {@link Block#hasInterTxSizes}, {@link TransformSizeParser} has stored the transform sizes already, so they stay as they are.
     */
    void finishBlock(@NotNull Block block) {
        int column = block.miCol;
        int row = block.miRow & 31;
        int width4 = block.width4;
        int height4 = block.height4;
        int info = pack(block);
        Runs.fill(this.aboveInfo, column, width4, info);
        Runs.fill(this.leftInfo, row, height4, info);
        if (this.selectTx && !block.hasInterTxSizes) {
            boolean wholeBlock = block.skip && block.isInter;
            Runs.fill(this.aboveTx, column, width4, wholeBlock ? width4 : (Av1Tables.TX_WIDTH[block.txSize] >> 2));
            Runs.fill(this.leftTx, row, height4, wholeBlock ? height4 : (Av1Tables.TX_HEIGHT[block.txSize] >> 2));
        }
        if (block.hasChroma) {
            int smooth = (!block.isInter && isSmooth(block.uvMode)) ? 1 : 0;
            Runs.fill(this.aboveSmoothChroma, column >> this.chromaShiftX, Av1Tables.BLOCK_WIDTH_4[block.chromaSize], smooth);
            Runs.fill(this.leftSmoothChroma, row >> this.chromaShiftY, Av1Tables.BLOCK_HEIGHT_4[block.chromaSize], smooth);
        }
    }

    private static int pack(Block block) {
        int info = block.size | (block.yMode << MODE_SHIFT);
        if (block.skip) info |= 1 << SKIP_SHIFT;
        if (block.isInter) {
            info |= (1 << INTER_SHIFT) | (block.refFrame0 << REF0_SHIFT) | (Math.max(block.refFrame1, 0) << REF1_SHIFT) | (block.interpFilterY << FILTER_Y_SHIFT) | (block.interpFilterX << FILTER_X_SHIFT);
            info |= (block.compGroupIdx << COMP_GROUP_IDX_SHIFT) | (block.compoundIdx << COMPOUND_IDX_SHIFT);
            if (block.skipMode) info |= 1 << SKIP_MODE_SHIFT;
        }
        return info;
    }

    static int refFrame0(int info) {
        return (info >>> REF0_SHIFT) & 7;
    }

    static int refFrame1(int info) {
        return (info >>> REF1_SHIFT) & 7;
    }

    private static boolean isSmooth(int mode) {
        return (mode >= Av1Constants.SMOOTH_PRED) && (mode <= Av1Constants.SMOOTH_H_PRED);
    }

    /**
     * If the luma pixels of the block above or on the left got predicted with a smooth intra mode (get_filter_type of the specification). The directional intra modes filter
     * the pixels around the block in another way then.
     */
    boolean hasSmoothNeighbor() {
        return isSmooth((this.above >>> MODE_SHIFT) & 31) || isSmooth((this.left >>> MODE_SHIFT) & 31);
    }

    /**
     * If the chroma pixels above or on the left got predicted with a smooth intra mode (get_filter_type of the specification for the chroma planes). The directional intra
     * modes filter the pixels around the block in another way then.<br>
     * The block that counts is always the last one that had chroma at the position. Only works before {@link #finishBlock(Block)}, which overwrites it.
     */
    boolean hasSmoothNeighborChroma(@NotNull Block block) {
        return (this.aboveSmoothChroma[block.miCol >> this.chromaShiftX] | this.leftSmoothChroma[(block.miRow & 31) >> this.chromaShiftY]) != 0;
    }

}
