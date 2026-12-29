package de.keksuccino.persephone.media.video.vp8;

import org.jetbrains.annotations.ApiStatus;

/**
 * Constants of RFC 6386, the specification of VP8. The modes have the numbers that the trees in {@link Vp8Tables} use.
 */
@ApiStatus.Internal
public final class Vp8Constants {

    // Reference frames
    public static final int INTRA_FRAME = 0;
    public static final int LAST_FRAME = 1;
    public static final int GOLDEN_FRAME = 2;
    public static final int ALTREF_FRAME = 3;
    /** Number of reference frames, including {@link #INTRA_FRAME}. */
    public static final int REFERENCE_FRAMES = 4;

    // Prediction modes of intra macroblocks. The first four are also the ones of the chroma planes
    public static final int DC_PRED = 0;
    public static final int V_PRED = 1;
    public static final int H_PRED = 2;
    public static final int TM_PRED = 3;
    /** Every luma subblock has its own mode. */
    public static final int B_PRED = 4;

    // Prediction modes of inter macroblocks
    public static final int NEAREST_MV = 5;
    public static final int NEAR_MV = 6;
    public static final int ZERO_MV = 7;
    public static final int NEW_MV = 8;
    /** The parts of the macroblock have their own motion vectors. */
    public static final int SPLIT_MV = 9;

    // Prediction modes of intra subblocks
    public static final int B_DC_PRED = 0;
    public static final int B_TM_PRED = 1;
    public static final int B_VE_PRED = 2;
    public static final int B_HE_PRED = 3;
    public static final int B_LD_PRED = 4;
    public static final int B_RD_PRED = 5;
    public static final int B_VR_PRED = 6;
    public static final int B_VL_PRED = 7;
    public static final int B_HD_PRED = 8;
    public static final int B_HU_PRED = 9;
    public static final int SUBBLOCK_MODES = 10;

    // Motion vectors of the parts of a macroblock with SPLIT_MV
    public static final int LEFT_4X4 = 10;
    public static final int ABOVE_4X4 = 11;
    public static final int ZERO_4X4 = 12;
    public static final int NEW_4X4 = 13;

    // How SPLIT_MV splits a macroblock
    public static final int SPLIT_TOP_BOTTOM = 0;
    public static final int SPLIT_LEFT_RIGHT = 1;
    public static final int SPLIT_QUARTERS = 2;
    public static final int SPLIT_16 = 3;

    // Block types of the coefficients
    /** Luma blocks whose DC coefficient is in the {@link #Y2_BLOCK}. */
    public static final int Y_BLOCK_AFTER_Y2 = 0;
    /** The block with the DC coefficients of all luma blocks. */
    public static final int Y2_BLOCK = 1;
    public static final int UV_BLOCK = 2;
    /** Luma blocks with all of their coefficients. */
    public static final int Y_BLOCK = 3;

    public static final int SEGMENTS = 4;
    public static final int MAX_TOKEN_PARTITIONS = 8;

    private Vp8Constants() {
    }

}
