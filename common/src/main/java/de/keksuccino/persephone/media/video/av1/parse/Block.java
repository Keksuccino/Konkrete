package de.keksuccino.persephone.media.video.av1.parse;

/**
 * The block that a {@link TileParser} is currently reading. There is one object per parser that gets overwritten for every block, and all parts of the parser share it. The
 * names are the ones of the variables and syntax elements of the specification.<br><br>
 *
 * The fields get set step by step while the block gets read, so a parser can only use what comes before it. <b>Fields that a block doesn't need keep the value of an earlier
 * block:</b>
 * <ul>
 *     <li>Everything from {@link #mv0} to {@link #maskType} is only valid with {@link #isInter}.</li>
 *     <li>{@link #cflAlphaU} and {@link #cflAlphaV} are only valid if {@link #uvMode} is UV_CFL_PRED.</li>
 *     <li>{@link #filterIntraMode} is only valid with {@link #useFilterIntra}, and {@link #interTxSizes} with {@link #hasInterTxSizes}.</li>
 * </ul>
 */
final class Block {

    // Position and size
    /** Position in the frame, in units of 4 luma pixels. */
    public int miRow;
    public int miCol;
    /**
     * One of the BLOCK constants of {@link de.keksuccino.persephone.media.video.av1.Av1Constants}. {@link #width4} and {@link #height4} are the same size in units of 4 luma
     * pixels.
     */
    public int size;
    public int width4;
    public int height4;
    /**
     * If the block has chroma pixels. Where the chroma planes are smaller than the luma plane, blocks with a width or height of 4 share them with their neighbors, and only the last one of them has this
     * set.
     */
    public boolean hasChroma;
    /** The size of the chroma block, as one of the BLOCK constants. */
    public int chromaSize;
    /** 1 if the chroma block also belongs to the luma block on the left (X) or above (Y), otherwise 0. Only valid with {@link #hasChroma}. */
    public int sharedX;
    public int sharedY;
    /** If there is a block above (U) and on the left (L) in the same tile. The ones for chroma are only true if the block has chroma. */
    public boolean availU;
    public boolean availL;
    public boolean availUChroma;
    public boolean availLChroma;

    // Mode info of all blocks
    public int segmentId;
    public boolean lossless;
    /** If the block has no residual, so there are no transform blocks for it in the bitstream. */
    public boolean skip;
    /**
     * If the block has no residual and also no data about its prediction: it uses the two reference frames of
     * {@link de.keksuccino.persephone.media.video.av1.header.FrameHeader#skipModeFrame} and their predicted motion vectors.
     */
    public boolean skipMode;
    /** Also true for intra block copy. */
    public boolean isInter;
    public boolean useIntrabc;
    /** The quantizer index of the block: get_qindex( 0, segment_id ). */
    public int qIndex;
    /** An intra mode for intra blocks, an inter mode (NEARESTMV and above) for inter blocks, DC_PRED for intra block copy. */
    public int yMode;
    /** The size of all luma transform blocks (TxSize). With {@link #hasInterTxSizes}, it's only the size of the last one that got read. */
    public int txSize;
    /** The size of all chroma transform blocks. */
    public int chromaTxSize;
    /**
     * The size of the luma transform block at every place of the block (InterTxSizes): one entry per 4x4 luma pixels, relative to the block, 32 entries per row. Only valid
     * with {@link #hasInterTxSizes}, and only for the parts of the block that are inside of the frame. Everything else has old values.
     */
    public final byte[] interTxSizes = new byte[32 * 32];
    /**
     * If the luma transform blocks can have different sizes. {@link #interTxSizes} has them then, not {@link #txSize}. Never true for intra blocks and blocks without
     * residual.
     */
    public boolean hasInterTxSizes;

    // Intra blocks
    public int angleDeltaY;
    public int uvMode;
    public int angleDeltaUV;
    /**
     * How strongly the luma pixels influence the prediction of U and V (chroma from luma), -16 to 16. Only valid if {@link #uvMode} is UV_CFL_PRED, otherwise they have old
     * values.
     */
    public int cflAlphaU;
    public int cflAlphaV;
    public boolean useFilterIntra;
    public int filterIntraMode;
    /** The number of colors in the palettes for luma and chroma, 2 to 8, or 0 without a palette. */
    public int paletteSizeY;
    public int paletteSizeUV;

    // Inter blocks
    /** RefFrame[ 0 ] and RefFrame[ 1 ]. The second one is INTRA_FRAME for inter-intra blocks and NONE (-1) for all other blocks without a second reference frame. */
    public int refFrame0;
    public int refFrame1;
    /** Mv[ 0 ] and Mv[ 1 ], packed with {@link BlockCommands#packMv(int, int)}. Only valid for inter blocks and intra block copy, intra blocks have old values here. */
    public int mv0;
    public int mv1;
    public int interpFilterY;
    public int interpFilterX;
    public int motionMode;
    public int compoundType;
    public int compGroupIdx;
    public int compoundIdx;
    public boolean interintra;
    public int interintraMode;
    public int wedgeIndex;
    public int wedgeSign;
    public int maskType;

    /**
     * If the block gets predicted from two reference frames.
     */
    public boolean isCompound() {
        return this.refFrame1 > 0;
    }

}
