package de.keksuccino.persephone.media.video.av1.header;

import de.keksuccino.persephone.media.video.decoder.VideoColors;
import org.jetbrains.annotations.NotNull;
import java.util.Arrays;

/**
 * The settings that all frames of an AV1 video share, like the largest size, the colors, and which tools of AV1 the frames may use (section 5.5 of the specification). A video
 * can switch to another one in the middle, but only at a key frame.<br>
 * Only code that works with {@link de.keksuccino.persephone.media.video.av1.Av1Decoder} directly needs this class, and gets the object from {@link SequenceHeaderParser}. For
 * everything else, there is {@link de.keksuccino.persephone.media.video.VideoDecoders}.<br>
 * The fields have the names of the syntax elements. Never change them, because all frame headers and decoders of the video share the object.
 */
public final class SequenceHeader {

    private static final int TC_SMPTE_2084 = 16;
    private static final int TC_HLG = 18;
    private static final int CSP_COLOCATED = 2;

    public int seqProfile;
    public boolean reducedStillPictureHeader;
    public boolean decoderModelInfoPresent;
    public boolean equalPictureInterval;
    public int bufferRemovalTimeLengthMinus1;
    public int framePresentationTimeLengthMinus1;
    public int operatingPointsCntMinus1;
    /** The layers of every operating point, see {@link ObuParser#next(int)}. The decoder always uses the first one. */
    public final int[] operatingPointIdc = new int[32];
    public final boolean[] decoderModelPresentForThisOp = new boolean[32];

    public int frameWidthBitsMinus1;
    public int frameHeightBitsMinus1;
    public int maxFrameWidthMinus1;
    public int maxFrameHeightMinus1;
    public boolean frameIdNumbersPresent;
    public int deltaFrameIdLengthMinus2;
    public int additionalFrameIdLengthMinus1;

    public boolean use128x128Superblock;
    public boolean enableFilterIntra;
    public boolean enableIntraEdgeFilter;
    public boolean enableInterintraCompound;
    public boolean enableMaskedCompound;
    public boolean enableWarpedMotion;
    public boolean enableDualFilter;
    public boolean enableOrderHint;
    public boolean enableJntComp;
    public boolean enableRefFrameMvs;
    /** 0, 1 or 2 (SELECT_SCREEN_CONTENT_TOOLS). */
    public int seqForceScreenContentTools;
    /** 0, 1 or 2 (SELECT_INTEGER_MV). */
    public int seqForceIntegerMv;
    public int orderHintBits;
    public boolean enableSuperres;
    public boolean enableCdef;
    public boolean enableRestoration;
    public boolean filmGrainParamsPresent;

    public int bitDepth;
    public boolean monoChrome;
    /** 1 for monochrome video, otherwise 3. */
    public int numPlanes;
    public int subsamplingX;
    public int subsamplingY;
    public int colorPrimaries;
    public int transferCharacteristics;
    public int matrixCoefficients;
    public boolean fullColorRange;
    public int chromaSamplePosition;
    public boolean separateUvDeltaQ;

    /** The bytes of the header without trailing bits, and with all bits of operating_parameters_info set to 0. */
    byte @NotNull [] content = new byte[0];

    /**
     * If another sequence header belongs to the same coded video sequence (section 7.5 of the specification), so the decoder can go on without a new key frame. Inside of a
     * sequence only the contents of operating_parameters_info may change, and they don't matter for decoding.
     */
    public boolean isSameSequence(@NotNull SequenceHeader other) {
        return (this == other) || Arrays.equals(this.content, other.content);
    }

    /**
     * idLen of the specification: the number of bits of a frame id. Only valid with {@link #frameIdNumbersPresent}.
     */
    public int getFrameIdLength() {
        return this.additionalFrameIdLengthMinus1 + this.deltaFrameIdLengthMinus2 + 3;
    }

    /**
     * What the video data tells about its colors. The matrix is {@link VideoColors#UNSPECIFIED} if it doesn't tell it, then {@link VideoColors#withMatrixFrom} can take it
     * from the video file.<br>
     * HDR video only gets marked here ({@link VideoColors#hdr()}). The decoder doesn't refuse it, but the pixels have wrong colors when they get shown like normal ones, so
     * the caller has to check it.
     */
    @NotNull
    public VideoColors getColors() {
        // HDR gets decoded like any other video, but showing the pixels as SDR gives wrong colors
        boolean hdr = (this.transferCharacteristics == TC_SMPTE_2084) || (this.transferCharacteristics == TC_HLG);
        return new VideoColors(this.matrixCoefficients, this.fullColorRange, this.monoChrome, this.chromaSamplePosition == CSP_COLOCATED, hdr);
    }

    /**
     * The distance between two order hints, negative if {@code a} comes before {@code b} (get_relative_dist of the specification). Always 0 without order hints. Never compare
     * order hints in another way, because they start at 0 again after the highest number.
     */
    public int getRelativeDist(int a, int b) {
        if (!this.enableOrderHint) return 0;
        int diff = a - b;
        int m = 1 << (this.orderHintBits - 1);
        return (diff & (m - 1)) - (diff & m);
    }

}
