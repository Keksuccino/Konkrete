package de.keksuccino.persephone.media.video.vp9;

import org.jetbrains.annotations.ApiStatus;

/**
 * Sizes of blocks that several parts of the decoder need, with the block size as index.
 */
@ApiStatus.Internal
public final class Vp9Tables {

    /** Width and height in units of 8 luma pixels, at least 1 (num_8x8_blocks_wide_lookup and num_8x8_blocks_high_lookup). */
    public static final byte[] BLOCK_WIDTH_8 = {1, 1, 1, 1, 1, 2, 2, 2, 4, 4, 4, 8, 8};
    public static final byte[] BLOCK_HEIGHT_8 = {1, 1, 1, 1, 2, 1, 2, 4, 2, 4, 8, 4, 8};
    /** Width and height in units of 4 luma pixels (num_4x4_blocks_wide_lookup and num_4x4_blocks_high_lookup). */
    public static final byte[] BLOCK_WIDTH_4 = {1, 1, 2, 2, 2, 4, 4, 4, 8, 8, 8, 16, 16};
    public static final byte[] BLOCK_HEIGHT_4 = {1, 2, 1, 2, 4, 2, 4, 8, 4, 8, 16, 8, 16};

    /** Base 2 logarithm of {@link #BLOCK_WIDTH_4} and {@link #BLOCK_HEIGHT_4} (b_width_log2_lookup and b_height_log2_lookup). */
    public static final byte[] BLOCK_WIDTH_4_LOG2 = {0, 0, 1, 1, 1, 2, 2, 2, 3, 3, 3, 4, 4};
    public static final byte[] BLOCK_HEIGHT_4_LOG2 = {0, 1, 0, 1, 2, 1, 2, 3, 2, 3, 4, 3, 4};
    /** The largest transform size (max_txsize_lookup). */
    public static final byte[] MAX_TX_SIZE = {0, 0, 0, 1, 1, 1, 2, 2, 2, 3, 3, 3, 3};
    /** The largest transform size of the chroma planes (uv_txsize_lookup for 4:2:0). */
    public static final byte[] MAX_CHROMA_TX_SIZE = {0, 0, 0, 0, 0, 0, 1, 1, 1, 2, 2, 2, 3};

    private Vp9Tables() {
    }

}
