package de.keksuccino.persephone.media.video.vp9;

import de.keksuccino.persephone.media.video.decoder.frame.PixelFormat;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;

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

    /** What {@link #getMaxChromaTxSizes} returns, at {@code 2 * chroma shift x + chroma shift y}. */
    private static final byte[][] MAX_CHROMA_TX_SIZES = {createMaxChromaTxSizes(0, 0), createMaxChromaTxSizes(0, 1), createMaxChromaTxSizes(1, 0), createMaxChromaTxSizes(1, 1)};

    private Vp9Tables() {
    }

    /**
     * The largest transform size of the chroma planes for every block size (max_txsize_lookup of the size that get_plane_block_size returns). It's -1 for block sizes that the pixel format doesn't
     * allow: chroma blocks can't be 4 times as high as wide, or the other way around. So 4:2:2 has no luma blocks of 8x16, 16x32 and 32x64 pixels, and 4:4:0 has none of 16x8, 32x16 and 64x32.
     *
     * @return Never change it, all threads share these arrays.
     */
    public static byte @NotNull [] getMaxChromaTxSizes(@NotNull PixelFormat format) {
        return MAX_CHROMA_TX_SIZES[(2 * format.chromaShiftX()) + format.chromaShiftY()];
    }

    private static byte[] createMaxChromaTxSizes(int shiftX, int shiftY) {
        byte[] sizes = new byte[Vp9Constants.BLOCK_64X64 + 1];
        // Smaller blocks always have transform blocks of 4x4 pixels
        for (int blockSize = Vp9Constants.BLOCK_8X8; blockSize < sizes.length; blockSize++) {
            int widthLog2 = BLOCK_WIDTH_4_LOG2[blockSize] - shiftX;
            int heightLog2 = BLOCK_HEIGHT_4_LOG2[blockSize] - shiftY;
            boolean allowed = Math.abs(widthLog2 - heightLog2) <= 1;
            sizes[blockSize] = (byte) (allowed ? Math.min(Math.min(widthLog2, heightLog2), Vp9Constants.TX_32X32) : -1);
        }
        return sizes;
    }

}
