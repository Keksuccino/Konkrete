package de.keksuccino.persephone.media.video.vp9;

import org.jetbrains.annotations.ApiStatus;

/**
 * Constants of the VP9 specification, with the names and values from there. The {@link de.keksuccino.persephone.media.video.vp9 doc of the package} explains the most important terms.
 */
@ApiStatus.Internal
public final class Vp9Constants {

    /** Number of reference slots. */
    public static final int NUM_REF_FRAMES = 8;
    /** How many of the slots a single frame can use as reference frames. */
    public static final int REFS_PER_FRAME = 3;
    /** How many saved sets of probabilities there are for later frames. */
    public static final int FRAME_CONTEXTS = 4;
    public static final int MAX_TILE_COLS = 64;
    public static final int MAX_TILE_ROWS = 4;

    // Segmentation
    public static final int MAX_SEGMENTS = 8;
    /** Segment feature: the segment has its own quantizer index. */
    public static final int SEG_LVL_ALT_Q = 0;
    /** Segment feature: the segment has its own loop filter level. */
    public static final int SEG_LVL_ALT_L = 1;
    /** Segment feature: all blocks of the segment use the same reference frame. With {@link #INTRA_FRAME} as value, all of them are intra blocks. */
    public static final int SEG_LVL_REF_FRAME = 2;
    /** Segment feature: the blocks of the segment have no coefficients, and the inter blocks always use {@link #ZEROMV}. */
    public static final int SEG_LVL_SKIP = 3;
    /** Number of segment features. */
    public static final int SEG_LVL_MAX = 4;

    // Reference frames
    /** Not a real reference frame: the value for intra blocks, and for the second reference frame of blocks that only have one. */
    public static final int INTRA_FRAME = 0;
    /** The first reference frame of a frame. The header tells which reference slot it is, so it doesn't have to be the last frame. */
    public static final int LAST_FRAME = 1;
    /** The second reference frame of a frame. Like for {@link #LAST_FRAME}, the header tells which reference slot it is. */
    public static final int GOLDEN_FRAME = 2;
    /** The third reference frame of a frame. Like for {@link #LAST_FRAME}, the header tells which reference slot it is. */
    public static final int ALTREF_FRAME = 3;

    // Block sizes
    public static final int BLOCK_4X4 = 0;
    public static final int BLOCK_4X8 = 1;
    public static final int BLOCK_8X4 = 2;
    public static final int BLOCK_8X8 = 3;
    public static final int BLOCK_8X16 = 4;
    public static final int BLOCK_16X8 = 5;
    public static final int BLOCK_16X16 = 6;
    public static final int BLOCK_16X32 = 7;
    public static final int BLOCK_32X16 = 8;
    public static final int BLOCK_32X32 = 9;
    public static final int BLOCK_32X64 = 10;
    public static final int BLOCK_64X32 = 11;
    public static final int BLOCK_64X64 = 12;

    // Transform sizes, also log2 of the size minus 2
    public static final int TX_4X4 = 0;
    public static final int TX_8X8 = 1;
    public static final int TX_16X16 = 2;
    public static final int TX_32X32 = 3;

    // Transform types: the column transform and the row transform
    /** DCT for the columns and the rows. */
    public static final int DCT_DCT = 0;
    /** ADST for the columns and DCT for the rows. */
    public static final int ADST_DCT = 1;
    /** DCT for the columns and ADST for the rows. */
    public static final int DCT_ADST = 2;
    /** ADST for the columns and the rows. */
    public static final int ADST_ADST = 3;

    // Intra modes
    public static final int DC_PRED = 0;
    public static final int V_PRED = 1;
    public static final int H_PRED = 2;
    public static final int D45_PRED = 3;
    public static final int D135_PRED = 4;
    public static final int D117_PRED = 5;
    public static final int D153_PRED = 6;
    public static final int D207_PRED = 7;
    public static final int D63_PRED = 8;
    public static final int TM_PRED = 9;

    // Inter modes
    /** Inter mode: the block uses the most likely motion vector, which the decoder finds in the blocks around it and in the last frame. */
    public static final int NEARESTMV = 13;
    /** Inter mode: the block uses the second most likely motion vector, see {@link #NEARESTMV}. */
    public static final int NEARMV = 14;
    /** Inter mode: the motion vector is 0, so nothing moves. */
    public static final int ZEROMV = 15;
    /** Inter mode: the data has the difference between the motion vector and the most likely one. */
    public static final int NEWMV = 16;

    // tx_mode. The first ones are the largest transform size
    /**
     * tx_mode of a frame: all transform blocks have 4x4 pixels. The values from here to {@link #ALLOW_32X32} are the largest transform size that the frame uses, with the same numbers as
     * {@link #TX_4X4} to {@link #TX_32X32}.
     */
    public static final int ONLY_4X4 = 0;
    /** tx_mode of a frame: every block uses the largest transform size that fits into it. */
    public static final int ALLOW_32X32 = 3;
    /** tx_mode of a frame: the blocks have their own transform size in the data. */
    public static final int TX_MODE_SELECT = 4;

    /** interp_filter of a frame if every block has its own filter. The values of the filters are in {@link de.keksuccino.persephone.media.video.vpx.SubpelFilters}. */
    public static final int SWITCHABLE = 4;

    // reference_mode
    /** reference_mode of a frame: every inter block uses one reference frame. */
    public static final int SINGLE_REFERENCE = 0;
    /** reference_mode of a frame: every inter block uses the average of two reference frames. */
    public static final int COMPOUND_REFERENCE = 1;
    /** reference_mode of a frame: every inter block has its own choice between one and two reference frames. */
    public static final int REFERENCE_MODE_SELECT = 2;

    // Partitions of a block
    /** The square is a single block. */
    public static final int PARTITION_NONE = 0;
    /** The square consists of an upper and a lower block. */
    public static final int PARTITION_HORZ = 1;
    /** The square consists of a left and a right block. */
    public static final int PARTITION_VERT = 2;
    /** The square consists of four smaller squares, which can be split again, down to 4x4 pixels. */
    public static final int PARTITION_SPLIT = 3;

    private Vp9Constants() {
    }

}
