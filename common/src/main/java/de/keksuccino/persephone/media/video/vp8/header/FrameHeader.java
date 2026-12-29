package de.keksuccino.persephone.media.video.vp8.header;

import de.keksuccino.persephone.media.video.vp8.Vp8Constants;

/**
 * The header of a VP8 frame (section 9 of RFC 6386), including everything that it takes over from the frames before, except for the {@link EntropyProbabilities}. It doesn't change anymore after it
 * got parsed.
 */
public final class FrameHeader {

    public boolean keyFrame;
    /** Selects the filters for motion vectors: 0 for the ones with six coefficients and 1 to 3 for the bilinear ones. Higher versions aren't defined and count as 0. */
    public int version;
    public boolean showFrame;

    /** Size of the picture in luma pixels. */
    public int width;
    public int height;
    /** Size of the frame in macroblocks. */
    public int mbCols;
    public int mbRows;

    // Segments
    public boolean segmentationEnabled;
    /**
     * If the frame has new segment ids for all of its macroblocks. Otherwise, it uses the ones of the last frame that had some, or 0 for all macroblocks if there was none since the last key frame.
     * Always false without {@link #segmentationEnabled}, where all ids are 0.
     */
    public boolean updateSegmentMap;
    /** mb_segment_tree_probs. */
    public final byte[] segmentProbabilities = new byte[Vp8Constants.SEGMENTS - 1];

    // Loop filter
    public boolean simpleFilter;
    /** loop_filter_level, 0 if the frame doesn't get filtered at all. */
    public int filterLevel;
    public int sharpness;
    /**
     * The final filter level (0 to 63) for every combination of segment, reference frame and luma mode, at {@link #filterLevelIndex}. Everything in the header that changes the level is included
     * already. Only valid if {@link #filterLevel} isn't 0.
     */
    public final byte[] filterLevels = new byte[Vp8Constants.SEGMENTS * Vp8Constants.REFERENCE_FRAMES * 4];

    // Quantizers
    /** The quantizer index of every segment, 0 to 127. All of them are the same without segments. */
    public final int[] quantizerIndexes = new int[Vp8Constants.SEGMENTS];
    public int yDcDelta;
    public int y2DcDelta;
    public int y2AcDelta;
    public int uvDcDelta;
    public int uvAcDelta;

    // Token partitions, with their positions in the data of the frame
    public int partitions;
    public final int[] partitionOffsets = new int[Vp8Constants.MAX_TOKEN_PARTITIONS];
    public final int[] partitionSizes = new int[Vp8Constants.MAX_TOKEN_PARTITIONS];

    // Reference frames. They get replaced after decoding, first by the copies of older frames and then by the new frame
    /** copy_buffer_to_gf: the reference frame that the golden frame gets replaced with, {@link Vp8Constants#INTRA_FRAME} for none. */
    public int copyToGolden;
    /** copy_buffer_to_arf: the same for the altref frame. */
    public int copyToAltref;
    public boolean refreshLast;
    public boolean refreshGolden;
    public boolean refreshAltref;
    /** sign_bias: for every reference frame, if motion vectors have to be inverted before a macroblock with another value uses them as a prediction. */
    public final boolean[] signBias = new boolean[Vp8Constants.REFERENCE_FRAMES];

    // Probabilities that are only valid for this frame
    /** mb_no_coeff_skip: if macroblocks tell when they have no coefficients. */
    public boolean skipEnabled;
    public int skipProbability;
    public int intraProbability;
    public int lastProbability;
    public int goldenProbability;

    /**
     * If later frames can use this one as a reference.
     */
    public boolean isReference() {
        return this.refreshLast || this.refreshGolden || this.refreshAltref;
    }

    /**
     * Index for {@link #filterLevels}.
     *
     * @param yMode Luma mode of the macroblock, intra or inter.
     */
    public static int filterLevelIndex(int segment, int referenceFrame, int yMode) {
        int modeDelta = switch (yMode) {
            case Vp8Constants.B_PRED -> 0;
            case Vp8Constants.SPLIT_MV -> 3;
            case Vp8Constants.NEAREST_MV, Vp8Constants.NEAR_MV, Vp8Constants.NEW_MV -> 2;
            default -> 1;
        };
        return (((segment << 2) | referenceFrame) << 2) | modeDelta;
    }

}
