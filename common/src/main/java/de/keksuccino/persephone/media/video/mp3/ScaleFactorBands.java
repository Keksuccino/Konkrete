package de.keksuccino.persephone.media.video.mp3;

import org.jetbrains.annotations.NotNull;

/**
 * The bands of one sample rate (tables 42 to 59). A band is a group of neighboring lines that share a scale factor. The tables also decide where the Huffman table changes, see {@link GranuleInfo}.
 */
final class ScaleFactorBands {

    /** The first line of every band of a long block, for all sample rates in the order of {@link FrameHeader#getSampleRateIndex(int)}. */
    private static final int[][] LONG_STARTS = {
            {0, 4, 8, 12, 16, 20, 24, 30, 36, 44, 52, 62, 74, 90, 110, 134, 162, 196, 238, 288, 342, 418},
            {0, 4, 8, 12, 16, 20, 24, 30, 36, 42, 50, 60, 72, 88, 106, 128, 156, 190, 230, 276, 330, 384},
            {0, 4, 8, 12, 16, 20, 24, 30, 36, 44, 54, 66, 82, 102, 126, 156, 194, 240, 296, 364, 448, 550},
            {0, 6, 12, 18, 24, 30, 36, 44, 54, 66, 80, 96, 116, 140, 168, 200, 238, 284, 336, 396, 464, 522},
            {0, 6, 12, 18, 24, 30, 36, 44, 54, 66, 80, 96, 114, 136, 162, 194, 232, 278, 332, 394, 464, 540},
            {0, 6, 12, 18, 24, 30, 36, 44, 54, 66, 80, 96, 116, 140, 168, 200, 238, 284, 336, 396, 464, 522},
            {0, 6, 12, 18, 24, 30, 36, 44, 54, 66, 80, 96, 116, 140, 168, 200, 238, 284, 336, 396, 464, 522},
            {0, 6, 12, 18, 24, 30, 36, 44, 54, 66, 80, 96, 116, 140, 168, 200, 238, 284, 336, 396, 464, 522},
            {0, 12, 24, 36, 48, 60, 72, 88, 108, 132, 160, 192, 232, 280, 336, 400, 476, 566, 568, 570, 572, 574}
    };
    /** The first line of every band of a short block. */
    private static final int[][] SHORT_STARTS = {
            {0, 4, 8, 12, 16, 22, 30, 40, 52, 66, 84, 106, 136},
            {0, 4, 8, 12, 16, 22, 28, 38, 50, 64, 80, 100, 126},
            {0, 4, 8, 12, 16, 22, 30, 42, 58, 78, 104, 138, 180},
            {0, 4, 8, 12, 18, 24, 32, 42, 56, 74, 100, 132, 174},
            {0, 4, 8, 12, 18, 26, 36, 48, 62, 80, 104, 136, 180},
            {0, 4, 8, 12, 18, 26, 36, 48, 62, 80, 104, 134, 174},
            {0, 4, 8, 12, 18, 26, 36, 48, 62, 80, 104, 134, 174},
            {0, 4, 8, 12, 18, 26, 36, 48, 62, 80, 104, 134, 174},
            {0, 8, 16, 24, 36, 52, 72, 96, 124, 160, 162, 164, 166}
    };
    private static final ScaleFactorBands[] ALL = createAll();

    /** For granules with one long block. */
    final BandLayout longBlock;
    /** For granules with three short blocks. */
    final BandLayout shortBlocks;
    /** For granules with short blocks, except for the lowest frequencies, which are a long block. */
    final BandLayout mixedBlocks;
    /**
     * How many subbands the long block of {@link #mixedBlocks} has: 4 for 8 kHz, otherwise 2 (section 4.2.4, mixed_block_flag). FFmpeg and mpg123 give another sound for mixed blocks with 8 kHz, but
     * Apple's decoder gives the same one.
     */
    final int mixedLongSubbands;

    private ScaleFactorBands(int @NotNull [] longStarts, int @NotNull [] shortStarts, int mixedLongBands) {
        this.longBlock = new BandLayout(longStarts, longStarts.length, shortStarts, shortStarts.length);
        this.shortBlocks = new BandLayout(longStarts, 0, shortStarts, 0);
        this.mixedBlocks = new BandLayout(longStarts, mixedLongBands, shortStarts, 3);
        this.mixedLongSubbands = longStarts[mixedLongBands] / HybridFilterbank.SUBBAND_LINES;
    }

    private static @NotNull ScaleFactorBands @NotNull [] createAll() {
        ScaleFactorBands[] all = new ScaleFactorBands[LONG_STARTS.length];
        for (int i = 0; i < all.length; i++) all[i] = new ScaleFactorBands(LONG_STARTS[i], SHORT_STARTS[i], (i < 3) ? 8 : 6);
        return all;
    }

    /**
     * Returns the bands for the sample rate of a frame.
     */
    @NotNull
    static ScaleFactorBands get(int header) {
        return ALL[FrameHeader.getSampleRateIndex(header)];
    }

}
