package de.keksuccino.persephone.media.video.vp9.header;

import de.keksuccino.persephone.media.video.decoder.VideoColors;
import de.keksuccino.persephone.media.video.decoder.frame.PixelFormat;
import de.keksuccino.persephone.media.video.vp9.Vp9Constants;
import org.jetbrains.annotations.NotNull;

/**
 * The uncompressed header of a VP9 frame (section 6.2 of the specification), with everything that it takes over from the frames before. The fields have the names of the syntax elements and variables
 * of the specification, the {@link de.keksuccino.persephone.media.video.vp9 main package} explains the terms. It doesn't change anymore after it got parsed.
 */
public final class FrameHeader {

    /** If the data only says to show the frame in slot {@link #frameToShowMapIdx} again. Nothing gets decoded then, and all other fields aren't set. */
    public boolean showExistingFrame;
    /** The reference slot to show, 0 to 7. Only for {@link #showExistingFrame}. */
    public int frameToShowMapIdx;
    public boolean keyFrame;
    /** False for hidden frames, which only are references for other frames, or get shown later with {@link #showExistingFrame}. */
    public boolean showFrame;
    /** If the frame can get parsed without the frames before it. It resets all saved probabilities, and never saves its own ones. */
    public boolean errorResilientMode;
    /** If it's a frame that only has intra blocks, but isn't a key frame. It's always hidden, and unlike a key frame, it doesn't have to replace all reference slots. */
    public boolean intraOnly;
    /** FrameIsIntra: key frames and intra-only frames. */
    public boolean frameIsIntra;
    /** The colors of the last key frame, because other frames don't have their own ones. */
    @NotNull
    public VideoColors colors = VideoColors.UNKNOWN;
    /** The bit depth and the size of the chroma planes. Frames that aren't intra have the one of their reference frames, which is the same for all of them. */
    @NotNull
    public PixelFormat format = PixelFormat.YUV_420_8;

    /**
     * The reference slots that the frame gets stored in after decoding, one bit per slot. All 8 bits are set for key frames. If it's 0, no other frame uses the pixels of this one, so the decoder can
     * leave it out when the computer is too slow.
     */
    public int refreshFrameFlags;
    /** The reference slots of LAST_FRAME, GOLDEN_FRAME and ALTREF_FRAME, at {@code reference frame - LAST_FRAME}. */
    public final int[] refFrameIdx = new int[Vp9Constants.REFS_PER_FRAME];
    /**
     * The direction in time of every reference frame, with the reference frame as index. Two of them with different values are on different sides of this frame, normally one from earlier and one from
     * later in the video. The value alone means nothing. Always false for error resilient frames.
     */
    public final boolean[] refFrameSignBias = new boolean[4];
    /** If motion vectors can have a precision of 1/8 pixels, otherwise it's 1/4. */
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

    /** If the frame saves its probabilities for later frames, at {@link #frameContextIdx}. */
    public boolean refreshFrameContext;
    /** If the frame saves the probabilities of its header, without adapting them to its content. Always true for error resilient frames. Has nothing to do with the threads of this decoder. */
    public boolean frameParallelDecodingMode;
    /**
     * The saved probabilities (frame context) that the frame starts with, 0 to 3. It also replaces them if {@link #refreshFrameContext} is set. Always 0 for {@link #isIndependent() independent}
     * frames, no matter what their header says.
     */
    public int frameContextIdx;
    /** The frame contexts that get their default values before the frame starts, one bit per context. */
    public int resetFrameContexts;

    // Loop filter
    /** How strong the loop filter is, 0 to 63. 0 means that the frame has none. */
    public int loopFilterLevel;
    /** 0 to 7. The filter changes fewer pixels with higher values, so the picture stays sharper. */
    public int loopFilterSharpness;
    /**
     * The level of every block (lvlSeg of section 8.8.1), at {@code segment id * 8 + reference frame * 2 + mode}. The mode is 0 for ZEROMV and for all intra blocks, and 1 for all other
     * modes. All of them are 0 if the frame has no loop filter.
     */
    public final byte[] loopFilterLevels = new byte[Vp9Constants.MAX_SEGMENTS * 8];

    // Quantization
    /** The quantizer index of the frame, 0 to 255. Low values are a good quality. {@link de.keksuccino.persephone.media.video.decoder.Quantizers} has the quantizers for it. */
    public int baseQIdx;
    /** Gets added to the quantizer index for DC coefficients of luma, -15 to 15. */
    public int deltaQYDc;
    /** Gets added to the quantizer index for DC coefficients of chroma, -15 to 15. */
    public int deltaQUvDc;
    /** Gets added to the quantizer index for AC coefficients of chroma, -15 to 15. */
    public int deltaQUvAc;
    /** Lossless: the frame only uses the Walsh-Hadamard transform. */
    public boolean lossless;

    // Segmentation
    /** If the blocks belong to segments with their own settings, see {@link #isFeatureActive}. All other segmentation fields are only valid then. */
    public boolean segmentationEnabled;
    /** If the frame has new segment ids for its blocks. Otherwise, it uses the ones of the last map, or 0 for all blocks if there is none. */
    public boolean segmentationUpdateMap;
    /** If every block has a bit that tells if it takes over its segment id from the last map. Only for frames with new segment ids. */
    public boolean segmentationTemporalUpdate;
    /** Probabilities for the segment ids, as unsigned bytes. Unlike all other ones, they can also be 0. */
    public final byte[] segmentationTreeProbs = new byte[7];
    /** Probabilities for the bit of {@link #segmentationTemporalUpdate}, in the same format as {@link #segmentationTreeProbs}. */
    public final byte[] segmentationPredProbs = new byte[3];
    /** If the quantizer index and the loop filter level of a segment replace the ones of the frame. Otherwise, they get added to them. */
    public boolean segmentationAbsOrDeltaUpdate;
    /** FeatureEnabled: one bit per feature for every segment. */
    public final byte[] featureEnabled = new byte[Vp9Constants.MAX_SEGMENTS];
    /** FeatureData, at {@code segment id * SEG_LVL_MAX + feature}. */
    public final short[] featureData = new short[Vp9Constants.MAX_SEGMENTS * Vp9Constants.SEG_LVL_MAX];

    // Tiles
    /** Base 2 logarithm of the number of tile columns. */
    public int tileColsLog2;
    /** Base 2 logarithm of the number of tile rows. */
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
     * If a segment has its own value for a setting (seg_feature_active of the specification). Always false for frames without segmentation.
     *
     * @param feature What the setting is for: {@link Vp9Constants#SEG_LVL_ALT_Q}, {@link Vp9Constants#SEG_LVL_ALT_L}, {@link Vp9Constants#SEG_LVL_REF_FRAME} or {@link Vp9Constants#SEG_LVL_SKIP}.
     */
    public boolean isFeatureActive(int segmentId, int feature) {
        return this.segmentationEnabled && ((this.featureEnabled[segmentId] >> feature) & 1) != 0;
    }

    /**
     * The value of a segment for a setting (FeatureData). Check {@link #isFeatureActive} first, because it's 0 if the segment has none, and that can also be a real value.
     *
     * @param feature See {@link #isFeatureActive}. {@link Vp9Constants#SEG_LVL_SKIP} has no value, so it's always 0 for that one.
     * @return A reference frame, or a quantizer index or loop filter level, which depend on {@link #segmentationAbsOrDeltaUpdate}.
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
