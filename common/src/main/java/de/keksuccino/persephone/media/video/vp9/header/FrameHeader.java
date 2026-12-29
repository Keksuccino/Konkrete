package de.keksuccino.persephone.media.video.vp9.header;

import de.keksuccino.persephone.media.video.decoder.VideoColors;
import de.keksuccino.persephone.media.video.vp9.Vp9Constants;
import org.jetbrains.annotations.NotNull;

/**
 * The uncompressed header of a VP9 frame (section 6.2 of the specification), with everything that it takes over from the frames before. The fields have the names of the syntax elements and
 * variables of the specification. It doesn't change anymore after it got parsed.
 */
public final class FrameHeader {

    public boolean showExistingFrame;
    public int frameToShowMapIdx;
    public boolean keyFrame;
    public boolean showFrame;
    public boolean errorResilientMode;
    public boolean intraOnly;
    /** FrameIsIntra: key frames and intra-only frames. */
    public boolean frameIsIntra;
    @NotNull
    public VideoColors colors = VideoColors.UNKNOWN;

    /** One bit per reference slot. */
    public int refreshFrameFlags;
    /** The reference slots of LAST_FRAME, GOLDEN_FRAME and ALTREF_FRAME, at {@code reference frame - LAST_FRAME}. */
    public final int[] refFrameIdx = new int[Vp9Constants.REFS_PER_FRAME];
    /** With the reference frame as index. */
    public final boolean[] refFrameSignBias = new boolean[4];
    public boolean allowHighPrecisionMv;
    /** 0 to 3, see {@link de.keksuccino.persephone.media.video.vpx.SubpelFilters}, or 4 if every block has its own filter (SWITCHABLE). */
    public int interpFilter;

    public int frameWidth;
    public int frameHeight;
    /** Size in units of 8 luma pixels, rounded up. */
    public int miCols;
    public int miRows;
    /** Size in units of 64 luma pixels, rounded up. */
    public int sb64Cols;
    public int sb64Rows;

    public boolean refreshFrameContext;
    public boolean frameParallelDecodingMode;
    /** The frame context that the frame starts with. Frames that reset the probabilities always use the first one, no matter what their header says. */
    public int frameContextIdx;
    /** The frame contexts that get their default values before the frame starts, one bit per context. */
    public int resetFrameContexts;

    // Loop filter
    public int loopFilterLevel;
    public int loopFilterSharpness;
    /**
     * The level of every block (lvlSeg of section 8.8.1), at {@code segment id * 8 + reference frame * 2 + mode}. The mode is 0 for ZEROMV and for all intra blocks, and 1 for all other
     * modes. All of them are 0 if the frame has no loop filter.
     */
    public final byte[] loopFilterLevels = new byte[Vp9Constants.MAX_SEGMENTS * 8];

    // Quantization
    public int baseQIdx;
    public int deltaQYDc;
    public int deltaQUvDc;
    public int deltaQUvAc;
    /** Lossless: the frame only uses the Walsh-Hadamard transform. */
    public boolean lossless;

    // Segmentation
    public boolean segmentationEnabled;
    public boolean segmentationUpdateMap;
    public boolean segmentationTemporalUpdate;
    /** Probabilities as unsigned bytes. Unlike all other ones, they can also be 0. */
    public final byte[] segmentationTreeProbs = new byte[7];
    public final byte[] segmentationPredProbs = new byte[3];
    public boolean segmentationAbsOrDeltaUpdate;
    /** FeatureEnabled: one bit per feature for every segment. */
    public final byte[] featureEnabled = new byte[Vp9Constants.MAX_SEGMENTS];
    /** FeatureData, at {@code segment id * SEG_LVL_MAX + feature}. */
    public final short[] featureData = new short[Vp9Constants.MAX_SEGMENTS * Vp9Constants.SEG_LVL_MAX];

    // Tiles
    public int tileColsLog2;
    public int tileRowsLog2;

    /** header_size_in_bytes: size of the compressed header. */
    public int compressedHeaderSize;
    /** Array index of the first byte after this header, where the compressed header starts. */
    public int compressedHeaderOffset;

    /**
     * If the frame doesn't take over anything from the frames before it, except for the pixels of its reference frames and the frame contexts that it doesn't reset (setup_past_independence).
     */
    public boolean isIndependent() {
        return this.frameIsIntra || this.errorResilientMode;
    }

    /**
     * If the frame saves the probabilities of its header instead of adapting them to its content, so they are known before the tiles get parsed.
     */
    public boolean hasFinalProbabilities() {
        return this.errorResilientMode || this.frameParallelDecodingMode;
    }

    /**
     * If the frame can use a reference frame with this size, which has to be between 1/16 and 2 times its own size in both directions (section 8.5.2.3 of the specification).
     */
    public boolean canUseReference(int width, int height) {
        return ((2 * this.frameWidth) >= width) && ((2 * this.frameHeight) >= height) && (this.frameWidth <= (16 * width)) && (this.frameHeight <= (16 * height));
    }

    /**
     * seg_feature_active of the specification.
     */
    public boolean isFeatureActive(int segmentId, int feature) {
        return this.segmentationEnabled && ((this.featureEnabled[segmentId] >> feature) & 1) != 0;
    }

    /**
     * FeatureData of a segment.
     */
    public int getFeatureData(int segmentId, int feature) {
        return this.featureData[(segmentId * Vp9Constants.SEG_LVL_MAX) + feature];
    }

    /**
     * get_qindex of the specification: the quantizer index of a segment, 0 to 255.
     */
    public int getQIndex(int segmentId) {
        if (!this.isFeatureActive(segmentId, Vp9Constants.SEG_LVL_ALT_Q)) return this.baseQIdx;
        int data = this.getFeatureData(segmentId, Vp9Constants.SEG_LVL_ALT_Q);
        return Math.max(0, Math.min(255, this.segmentationAbsOrDeltaUpdate ? data : (this.baseQIdx + data)));
    }

}
