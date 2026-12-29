package de.keksuccino.persephone.media.video.vp9;

import org.jetbrains.annotations.ApiStatus;

/**
 * Constants of the VP9 specification, with the names and values from there.
 */
@ApiStatus.Internal
public final class Vp9Constants {

    public static final int NUM_REF_FRAMES = 8;
    public static final int REFS_PER_FRAME = 3;
    public static final int FRAME_CONTEXTS = 4;
    public static final int MAX_TILE_COLS = 64;
    public static final int MAX_TILE_ROWS = 4;

    // Segmentation
    public static final int MAX_SEGMENTS = 8;
    public static final int SEG_LVL_ALT_Q = 0;
    public static final int SEG_LVL_ALT_L = 1;
    public static final int SEG_LVL_REF_FRAME = 2;
    public static final int SEG_LVL_SKIP = 3;
    public static final int SEG_LVL_MAX = 4;

    // Reference frames
    public static final int INTRA_FRAME = 0;
    public static final int LAST_FRAME = 1;
    public static final int GOLDEN_FRAME = 2;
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
    public static final int DCT_DCT = 0;
    public static final int ADST_DCT = 1;
    public static final int DCT_ADST = 2;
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
    public static final int NEARESTMV = 13;
    public static final int NEARMV = 14;
    public static final int ZEROMV = 15;
    public static final int NEWMV = 16;

    // tx_mode. The first ones are the largest transform size
    public static final int ONLY_4X4 = 0;
    public static final int ALLOW_32X32 = 3;
    public static final int TX_MODE_SELECT = 4;

    /** interp_filter of a frame if every block has its own filter. The values of the filters are in {@link de.keksuccino.persephone.media.video.vpx.SubpelFilters}. */
    public static final int SWITCHABLE = 4;

    // reference_mode
    public static final int SINGLE_REFERENCE = 0;
    public static final int COMPOUND_REFERENCE = 1;
    public static final int REFERENCE_MODE_SELECT = 2;

    // Partitions of a block
    public static final int PARTITION_NONE = 0;
    public static final int PARTITION_HORZ = 1;
    public static final int PARTITION_VERT = 2;
    public static final int PARTITION_SPLIT = 3;

    private Vp9Constants() {
    }

}
