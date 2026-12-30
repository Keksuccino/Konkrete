package de.keksuccino.persephone.media.video.av1.header;

import de.keksuccino.persephone.media.video.av1.Av1Constants;
import de.keksuccino.persephone.media.video.decoder.grain.FilmGrainParams;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;

/**
 * The uncompressed header of an AV1 frame (section 5.9 of the specification) and everything that gets derived from it. The fields have the names of the syntax elements and
 * variables. The {@link de.keksuccino.persephone.media.video.av1.header package} explains the most important words. Arrays with one entry per reference frame use the
 * reference frame as index (LAST_FRAME = 1 to ALTREF_FRAME = 7).<br>
 * It doesn't change anymore after it got parsed. Reference frames keep their header, because later frames read a lot of values from it.<br>
 * If {@link #showExistingFrame} is true, nearly all fields are empty.
 */
@ApiStatus.Internal
public final class FrameHeader {

    @NotNull
    public final SequenceHeader sequence;

    public int temporalId;
    public int spatialId;

    /**
     * If the header has no new frame, and only shows the one in the slot {@link #frameToShowMapIdx} again. Then only that field, {@link #filmGrain} and the ids of the layers
     * are set. Everything else is in the header of the frame in the slot, and {@link #frameType} is 0 here, which looks like KEY_FRAME.
     */
    public boolean showExistingFrame;
    /** The reference slot (0 to 7) of the frame that gets shown. Only valid with {@link #showExistingFrame}. */
    public int frameToShowMapIdx;
    public int frameType;
    public boolean frameIsIntra;
    public boolean showFrame;
    /** If a later header may show this frame with {@link #showExistingFrame}. */
    public boolean showableFrame;
    public boolean errorResilientMode;
    public boolean disableCdfUpdate;
    public boolean allowScreenContentTools;
    public boolean forceIntegerMv;
    public int currentFrameId;
    public boolean frameSizeOverrideFlag;
    /**
     * The position of the frame in display order. It only has {@link SequenceHeader#orderHintBits} bits and starts at 0 again after the highest number, so only compare it
     * with {@link SequenceHeader#getRelativeDist(int, int)}.
     */
    public int orderHint;
    /**
     * The reference frame whose CDFs, segments, deblocking deltas and global motion this frame starts with. PRIMARY_REF_NONE (7) if it starts with the default values. <b>It's
     * an index into {@link #refFrameIdx} (0 to 6)</b>, so the number of the reference frame is one higher.
     */
    public int primaryRefFrame;
    /** Which reference slots get replaced with this frame: bit i is set for slot i. With 0, no later frame can use it. */
    public int refreshFrameFlags;
    /** If blocks can copy an already decoded part of the same frame (intra block copy). Such frames never get deblocking, CDEF or loop restoration. */
    public boolean allowIntrabc;
    /** ref_frame_idx: the reference slot (0 to 7) of every reference frame. The index is the reference frame minus LAST_FRAME (0 to 6). */
    public final int[] refFrameIdx = new int[7];
    public boolean allowHighPrecisionMv;
    /** If blocks can have another motion mode than SIMPLE. */
    public boolean isMotionModeSwitchable;
    /** If blocks can also predict their motion vectors from the ones of the reference frames, see {@link de.keksuccino.persephone.media.video.av1.parse.MotionField}. */
    public boolean useRefFrameMvs;
    /** OrderHints: the order hint of every reference frame. */
    public final int[] orderHints = new int[8];
    /** If a reference frame gets shown after this frame. Its motion vectors point into the opposite direction of the ones to earlier frames then. */
    public final boolean[] refFrameSignBias = new boolean[8];
    /** If later frames get the CDFs that this frame started with. Otherwise, they get the adapted ones of the tile {@link #contextUpdateTileId}. */
    public boolean disableFrameEndUpdateCdf;
    public boolean allowWarpedMotion;
    public boolean reducedTxSet;
    /** If blocks can use two reference frames. */
    public boolean referenceSelect;
    public boolean skipModePresent;
    /** The two reference frames that all blocks with skip mode use, in ascending order. Only valid with {@link #skipModePresent}. */
    public final int[] skipModeFrame = new int[2];
    /** interpolation_filter, SWITCHABLE if every block has its own filter. */
    public int interpolationFilter;
    public int txMode;

    // Size
    /** Width of the coded frame, before super resolution. */
    public int frameWidth;
    public int frameHeight;
    /** Width of the finished frame, after super resolution. */
    public int upscaledWidth;
    /** If super resolution changes the width of the frame. */
    public boolean useSuperres;
    /**
     * How much smaller super resolution makes the coded frame, 9 to 16: {@link #frameWidth} is {@link #upscaledWidth} * 8 / superresDenom, rounded. Only valid with
     * {@link #useSuperres}, because very small frames can have such a value too, although their width stays the same.
     */
    public int superresDenom;
    /** Width in units of 4 luma pixels, always even. */
    public int miCols;
    /** Height in units of 4 luma pixels, always even. */
    public int miRows;

    // Tiles
    public int tileCols;
    public int tileRows;
    public int tileColsLog2;
    public int tileRowsLog2;
    /** MiColStarts, with miCols after the last tile column. */
    public final int[] miColStarts = new int[65];
    /** MiRowStarts, with miRows after the last tile row. */
    public final int[] miRowStarts = new int[65];
    /** The tile whose CDFs get saved for later frames. Tiles are counted row by row. */
    public int contextUpdateTileId;
    /** How many bytes the size in front of every tile has, 1 to 4. Not set for frames with a single tile. */
    public int tileSizeBytes;

    // Quantization
    /** The quantizer index of the frame, 0 (best quality) to 255. Segments and blocks can have another one, see {@link #getQIndex(int, int)}. */
    public int baseQIdx;
    public int deltaQYDc;
    public int deltaQUDc;
    public int deltaQUAc;
    public int deltaQVDc;
    public int deltaQVAc;
    public boolean usingQmatrix;
    public int qmY;
    public int qmU;
    public int qmV;
    public boolean deltaQPresent;
    /** How many bits the changes of the quantizer index in the blocks get shifted left, 0 to 3. Only used with {@link #deltaQPresent}. */
    public int deltaQRes;
    public boolean deltaLfPresent;
    /** How many bits the changes of the deblocking level in the blocks get shifted left, 0 to 3. Only used with {@link #deltaLfPresent}. */
    public int deltaLfRes;
    /** If blocks can change the deblocking level separately for vertical luma edges, horizontal luma edges, U and V, instead of all at once. */
    public boolean deltaLfMulti;
    /** If the blocks of a segment are lossless (LosslessArray). The index is the segment. */
    public final boolean[] lossless = new boolean[8];
    /** The quantizer matrices of every segment (SegQMLevel[ plane ][ segment ]), 15 for none. Only valid with {@link #usingQmatrix}. */
    public final int[][] segQmLevel = new int[3][8];
    /** If all segments are lossless. Such frames have no deblocking and no CDEF. */
    public boolean codedLossless;
    /** If all segments are lossless and the frame has no super resolution. Such frames have no loop restoration either. */
    public boolean allLossless;

    // Segmentation
    public boolean segmentationEnabled;
    /** If the blocks have new segment ids. Otherwise, they keep the ones that the primary reference frame has at the same place. */
    public boolean segmentationUpdateMap;
    /** If blocks can have the same segment id as in the primary reference frame, instead of a new one. */
    public boolean segmentationTemporalUpdate;
    public boolean segmentationUpdateData;
    /** Which settings a segment changes: {@code [segment][feature]}, with the SEG_LVL constants of {@link Av1Constants} as features. {@link #featureData} has the values. */
    public final boolean[][] featureEnabled = new boolean[8][8];
    /**
     * The values of the settings that a segment changes: {@code [segment][feature]}, with the SEG_LVL constants of {@link Av1Constants} as features. Only the ones that are
     * set in {@link #featureEnabled} count.
     */
    public final int[][] featureData = new int[8][8];
    /** If the segment id of a block comes before its skip flag in the bitstream, instead of after it. */
    public boolean segIdPreSkip;
    /** The highest segment that changes any setting. Segment ids in the bitstream are never higher. */
    public int lastActiveSegId;

    // Loop filter
    /**
     * How strong the deblocking filter is, 0 to 63. Index 0 is for vertical luma edges, 1 for horizontal luma edges, 2 for U and 3 for V. If both luma values are 0, nothing
     * gets deblocked.
     */
    public final int[] loopFilterLevel = new int[4];
    public int loopFilterSharpness;
    public boolean loopFilterDeltaEnabled;
    /**
     * How the first reference frame of a block changes its deblocking level. The index is the reference frame, with INTRA_FRAME (0) for intra blocks. Only used with
     * {@link #loopFilterDeltaEnabled}.
     */
    public final int[] loopFilterRefDeltas = new int[8];
    /**
     * How the mode of an inter block changes its deblocking level. Index 0 is for the global motion modes, 1 for all other inter modes. Only used with
     * {@link #loopFilterDeltaEnabled}.
     */
    public final int[] loopFilterModeDeltas = new int[2];

    // CDEF
    /**
     * How far CDEF goes, 3 to 6. It only smooths small differences between pixels, the larger ones count as edges and stay. With higher values, larger differences get
     * smoothed too. It's the value for luma, chroma uses 1 less.
     */
    public int cdefDamping;
    /** How many bits the index of a CDEF strength has in the bitstream. The arrays with the strengths have {@code 1 << cdefBits} valid entries. */
    public int cdefBits;
    public final int[] cdefYPriStrength = new int[8];
    /** The secondary strengths of CDEF for luma: 0, 1, 2 or 4. The bitstream has a 3 for the 4, that's translated already. */
    public final int[] cdefYSecStrength = new int[8];
    public final int[] cdefUvPriStrength = new int[8];
    /** The secondary strengths of CDEF for chroma: 0, 1, 2 or 4. The bitstream has a 3 for the 4, that's translated already. */
    public final int[] cdefUvSecStrength = new int[8];

    // Loop restoration
    /** If any plane uses loop restoration. */
    public boolean usesLr;
    /**
     * The loop restoration of every plane, as one of the RESTORE constants of {@link Av1Constants}. These aren't the numbers of lr_type in the bitstream. With
     * RESTORE_SWITCHABLE, every unit has its own type.
     */
    public final int[] frameRestorationType = new int[3];
    /** The width and height of the loop restoration units of every plane, in pixels of the plane. 0 without {@link #usesLr}. */
    public final int[] loopRestorationSize = new int[3];

    // Global motion
    /** What kind of global motion there is for every reference frame: IDENTITY (none), TRANSLATION, ROTZOOM or AFFINE. */
    public final int[] gmType = new int[8];
    /**
     * The global motion for every reference frame, as 6 values with 16 fractional bits. For ROTZOOM and AFFINE, the luma pixel {@code (x, y)} comes from this position of the
     * reference frame:
     * <pre>
     * x' = [2] * x + [3] * y + [0]
     * y' = [4] * x + [5] * y + [1]
     * </pre>
     * <b>For TRANSLATION, the first two are the other way round:</b> [0] is the vertical and [1] the horizontal part of the motion vector.
     */
    public final int[][] gmParams = new int[8][6];

    @NotNull
    public FilmGrainParams filmGrain = new FilmGrainParams();

    public FrameHeader(@NotNull SequenceHeader sequence) {
        this.sequence = sequence;
    }

    /**
     * If a segment changes a setting (seg_feature_active_idx of the specification). The value is in {@link #featureData}.
     *
     * @param segmentId 0 to 7.
     * @param feature One of the SEG_LVL constants of {@link Av1Constants}.
     */
    public boolean isSegFeatureActive(int segmentId, int feature) {
        return this.segmentationEnabled && this.featureEnabled[segmentId][feature];
    }

    /**
     * How strongly the blocks of a segment are compressed (get_qindex of the specification): {@code currentQIndex} plus the change of the segment, if it has one.
     *
     * @param segmentId 0 to 7.
     * @param currentQIndex CurrentQIndex of the block, or the base quantizer index to ignore the changes that blocks can make.
     * @return The quantizer index, 0 (best quality) to 255.
     */
    public int getQIndex(int segmentId, int currentQIndex) {
        if (this.isSegFeatureActive(segmentId, Av1Constants.SEG_LVL_ALT_Q)) return Math.max(0, Math.min(255, currentQIndex + this.featureData[segmentId][Av1Constants.SEG_LVL_ALT_Q]));
        return currentQIndex;
    }

}
