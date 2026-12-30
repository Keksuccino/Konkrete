package de.keksuccino.persephone.media.video.vp9.header;

import de.keksuccino.persephone.media.video.VideoFormatException;
import de.keksuccino.persephone.media.video.VideoFormatException.Problem;
import de.keksuccino.persephone.media.video.container.ChromaPosition;
import de.keksuccino.persephone.media.video.container.HdrMetadata;
import de.keksuccino.persephone.media.video.decoder.BitReader;
import de.keksuccino.persephone.media.video.decoder.MissingReferenceException;
import de.keksuccino.persephone.media.video.decoder.VideoColors;
import de.keksuccino.persephone.media.video.decoder.VideoLimits;
import de.keksuccino.persephone.media.video.decoder.frame.PixelFormat;
import de.keksuccino.persephone.media.video.vp9.Vp9Constants;
import de.keksuccino.persephone.media.video.vp9.frame.Vp9Frame;
import de.keksuccino.persephone.media.video.vpx.SubpelFilters;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Parses uncompressed headers (section 6.2 of the specification) and remembers the parts of them that later frames take over. Every decoder needs its own parser.
 */
public final class FrameHeaderParser {

    private static final int FRAME_MARKER = 2;
    private static final int SYNC_CODE = 0x498342;
    private static final int ALL_SLOTS = 0xFF;
    private static final int ALL_FRAME_CONTEXTS = 0xF;
    private static final int CS_RGB = 7;
    /** The matrix coefficients of ITU-T H.273 for every color_space. */
    private static final int[] MATRIX_COEFFICIENTS = {VideoColors.UNSPECIFIED, 5, 1, 6, 7, 9, VideoColors.UNSPECIFIED, VideoColors.IDENTITY};
    /** The filters for the values in the header (literal_to_type). */
    private static final int[] INTERP_FILTERS = {SubpelFilters.SMOOTH, SubpelFilters.REGULAR, SubpelFilters.SHARP, SubpelFilters.BILINEAR};
    private static final int MIN_TILE_WIDTH_B64 = 4;
    private static final int MAX_TILE_WIDTH_B64 = 64;

    private final LoopFilterParams loopFilter = new LoopFilterParams();
    private final SegmentationParams segmentation = new SegmentationParams();
    @NotNull
    private VideoColors colors = VideoColors.UNKNOWN;

    /**
     * Parses the header of a frame. Every frame of the video has to go through the same parser once, in the order of the data, because the parser remembers what later frames take over.<br><br>
     *
     * If {@link FrameHeader#showExistingFrame} is set in the result, only {@link FrameHeader#frameToShowMapIdx} is valid too. That slot can be empty, the parser doesn't check it.
     *
     * @param size The size of the whole frame, not only of the header.
     * @param slots The frames in the 8 reference slots, NULL for empty slots.
     * @throws MissingReferenceException If a reference frame of the frame is missing. The caller has to empty the slots that the frame would have replaced. The rest of the header didn't get read, so
     * the parser misses settings for the frames after it, until one of them is independent ({@link FrameHeader#isIndependent()}). Nobody notices that in here, so the caller also has to call
     * {@link de.keksuccino.persephone.media.video.vp9.frame.FrameHistory#clear()}, which refuses these frames.
     * @throws VideoFormatException If the header is broken, or if the frame is too large.
     */
    @NotNull
    public FrameHeader parse(byte @NotNull [] data, int offset, int size, @Nullable Vp9Frame @NotNull [] slots) throws VideoFormatException {
        BitReader bits = new BitReader("VP9", data, offset, size);
        FrameHeader header = new FrameHeader();
        if (bits.readBits(2) != FRAME_MARKER) throw broken("VP9 frame has no valid marker");
        int profile = bits.readBits(1) | (bits.readBits(1) << 1);
        if ((profile == 3) && bits.readFlag()) throw broken("Unknown VP9 profile");
        header.showExistingFrame = bits.readFlag();
        if (header.showExistingFrame) {
            header.frameToShowMapIdx = bits.readBits(3);
            return header;
        }
        this.parseNewFrame(bits, header, profile, slots);
        bits.alignToByte();
        header.compressedHeaderOffset = bits.getByteOffset();
        if (header.compressedHeaderSize == 0) throw broken("VP9 frame has no compressed header");
        if (header.compressedHeaderSize > (offset + size - header.compressedHeaderOffset)) throw broken("VP9 frame ends in its compressed header");
        return header;
    }

    private void parseNewFrame(BitReader bits, FrameHeader header, int profile, Vp9Frame[] slots) throws VideoFormatException {
        header.keyFrame = !bits.readFlag();
        header.showFrame = bits.readFlag();
        header.errorResilientMode = bits.readFlag();
        int resetFrameContext = 0;
        if (!header.keyFrame) {
            header.intraOnly = !header.showFrame && bits.readFlag();
            if (!header.errorResilientMode) resetFrameContext = bits.readBits(2);
        }
        header.frameIsIntra = header.keyFrame || header.intraOnly;
        if (header.frameIsIntra) {
            this.readIntraFrame(bits, header, profile);
        } else {
            readInterFrame(bits, header, profile, slots);
        }
        VideoLimits.checkSize(header.frameWidth, header.frameHeight, header.keyFrame);
        // Set after the header got read, so only the other frames can make other choices
        header.frameParallelDecodingMode = true;
        if (!header.errorResilientMode) {
            header.refreshFrameContext = bits.readFlag();
            header.frameParallelDecodingMode = bits.readFlag();
        }
        header.frameContextIdx = bits.readBits(2);
        if (header.isIndependent()) this.forgetPast(header, resetFrameContext);
        header.colors = this.colors;
        this.loopFilter.parse(bits, header);
        readQuantization(bits, header);
        this.segmentation.parse(bits, header);
        this.loopFilter.setLevels(header);
        readTileInfo(bits, header);
        header.compressedHeaderSize = bits.readBits(16);
    }

    private void readIntraFrame(BitReader bits, FrameHeader header, int profile) throws VideoFormatException {
        if (bits.readBits(24) != SYNC_CODE) throw broken("VP9 frame has no valid sync code");
        if (header.keyFrame) {
            this.colors = readColorConfig(bits, header, profile);
            header.refreshFrameFlags = ALL_SLOTS;
        } else {
            // Intra-only frames of profile 0 are always 8-bit 4:2:0. The specification gives them the colors of BT.601 too, but they belong to a video with the colors of its key frames
            if (profile != 0) readColorConfig(bits, header, profile);
            header.refreshFrameFlags = bits.readBits(8);
        }
        setFrameSize(header, bits.readBits(16) + 1, bits.readBits(16) + 1);
        skipRenderSize(bits);
    }

    /**
     * Reads the colors and the pixel format (color_config, together with the bit depth). The format gets stored in the header.
     */
    private static VideoColors readColorConfig(BitReader bits, FrameHeader header, int profile) throws VideoFormatException {
        int bitDepth = 8;
        if (profile >= 2) bitDepth = bits.readFlag() ? 12 : 10;
        int colorSpace = bits.readBits(3);
        boolean rgb = colorSpace == CS_RGB;
        boolean fullRange = rgb || bits.readFlag();
        // The profiles 0 and 2 only have 4:2:0, and the profiles 1 and 3 have everything else
        boolean subsamplingX = true;
        boolean subsamplingY = true;
        if ((profile & 1) != 0) {
            subsamplingX = !rgb && bits.readFlag();
            subsamplingY = !rgb && bits.readFlag();
            if (subsamplingX && subsamplingY) throw broken("VP9 frame with 4:2:0 pixels has the wrong profile");
            if (bits.readFlag()) throw broken("VP9 frame uses a reserved bit");
        } else if (rgb) {
            throw broken("VP9 frame with RGB colors has the wrong profile");
        }
        header.format = new PixelFormat(bitDepth, 3, subsamplingX ? 1 : 0, subsamplingY ? 1 : 0);
        return new VideoColors(VideoColors.UNSPECIFIED, VideoColors.UNSPECIFIED, MATRIX_COEFFICIENTS[colorSpace], fullRange, false, ChromaPosition.UNSPECIFIED, HdrMetadata.UNKNOWN);
    }

    /**
     * The only profile that a pixel format can have.
     */
    private static int getProfile(PixelFormat format) {
        boolean subsampled = (format.chromaShiftX() + format.chromaShiftY()) == 2;
        return ((format.bitDepth() > 8) ? 2 : 0) + (subsampled ? 0 : 1);
    }

    private static void readInterFrame(BitReader bits, FrameHeader header, int profile, Vp9Frame[] slots) throws VideoFormatException {
        header.refreshFrameFlags = bits.readBits(8);
        for (int i = 0; i < Vp9Constants.REFS_PER_FRAME; i++) {
            header.refFrameIdx[i] = bits.readBits(3);
            boolean signBias = bits.readFlag();
            // This looks strange, but resetting everything from the past also resets these values, although they are part of the same header. So error resilient frames never have a sign bias
            header.refFrameSignBias[Vp9Constants.LAST_FRAME + i] = signBias && !header.errorResilientMode;
        }
        for (int slot : header.refFrameIdx) {
            if (slots[slot] == null) throw new MissingReferenceException("VP9", header.refreshFrameFlags);
        }
        header.format = slots[header.refFrameIdx[0]].format;
        for (int slot : header.refFrameIdx) {
            if (!slots[slot].format.equals(header.format)) throw broken("VP9 reference frames have different pixel formats");
        }
        if (profile != getProfile(header.format)) throw broken("VP9 frame has another profile than its reference frames");
        readFrameSizeWithRefs(bits, header, slots);
        header.allowHighPrecisionMv = bits.readFlag();
        boolean switchable = bits.readFlag();
        header.interpFilter = switchable ? Vp9Constants.SWITCHABLE : INTERP_FILTERS[bits.readBits(2)];
    }

    /**
     * Reads the size of a frame, which can also be the one of a reference frame (frame_size_with_refs).
     */
    private static void readFrameSizeWithRefs(BitReader bits, FrameHeader header, Vp9Frame[] slots) throws VideoFormatException {
        Vp9Frame sameSize = null;
        for (int i = 0; (i < Vp9Constants.REFS_PER_FRAME) && (sameSize == null); i++) {
            boolean foundRef = bits.readFlag();
            if (foundRef) sameSize = slots[header.refFrameIdx[i]];
        }
        if (sameSize != null) {
            setFrameSize(header, sameSize.width, sameSize.height);
        } else {
            setFrameSize(header, bits.readBits(16) + 1, bits.readBits(16) + 1);
        }
        skipRenderSize(bits);
        for (int slot : header.refFrameIdx) {
            if (header.canUseReference(slots[slot].width, slots[slot].height)) return;
        }
        // The others only matter if a block uses them
        throw broken("VP9 reference frames have invalid sizes");
    }

    private static void setFrameSize(FrameHeader header, int width, int height) {
        header.frameWidth = width;
        header.frameHeight = height;
        header.miCols = (width + 7) >> 3;
        header.miRows = (height + 7) >> 3;
        header.sb64Cols = (header.miCols + 7) >> 3;
        header.sb64Rows = (header.miRows + 7) >> 3;
    }

    /**
     * render_size is only a hint for the size on the screen, which the video file knows better.
     */
    private static void skipRenderSize(BitReader bits) throws VideoFormatException {
        boolean different = bits.readFlag();
        if (different) bits.readBits(32); // render_width_minus_1 and render_height_minus_1
    }

    /**
     * Resets everything that an independent frame doesn't take over from the frames before it (setup_past_independence and reset_frame_context): the loop filter deltas, the segment features, and some
     * of the saved probabilities. {@link de.keksuccino.persephone.media.video.vp9.frame.FrameHistory} does the last part, this only marks them in {@link FrameHeader#resetFrameContexts}. The frame
     * always starts with the first saved probabilities then.
     *
     * @param resetFrameContext Which saved probabilities the frame resets: 0 and 1 for none, 2 for the ones that its header selects, 3 for all. Key frames and error resilient frames always reset all
     * of them.
     */
    private void forgetPast(FrameHeader header, int resetFrameContext) {
        this.loopFilter.reset();
        this.segmentation.reset();
        if (header.keyFrame || header.errorResilientMode || (resetFrameContext == 3)) {
            header.resetFrameContexts = ALL_FRAME_CONTEXTS;
        } else if (resetFrameContext == 2) {
            header.resetFrameContexts = 1 << header.frameContextIdx;
        }
        header.frameContextIdx = 0;
    }

    private static void readQuantization(BitReader bits, FrameHeader header) throws VideoFormatException {
        header.baseQIdx = bits.readBits(8);
        header.deltaQYDc = readDeltaQ(bits);
        header.deltaQUvDc = readDeltaQ(bits);
        header.deltaQUvAc = readDeltaQ(bits);
        // The segments can have other quantizers, that doesn't matter here
        header.lossless = (header.baseQIdx == 0) && (header.deltaQYDc == 0) && (header.deltaQUvDc == 0) && (header.deltaQUvAc == 0);
    }

    private static int readDeltaQ(BitReader bits) throws VideoFormatException {
        boolean present = bits.readFlag();
        return present ? readSigned(bits, 4) : 0;
    }

    private static void readTileInfo(BitReader bits, FrameHeader header) throws VideoFormatException {
        // calc_min_log2_tile_cols and calc_max_log2_tile_cols
        int min = 0;
        while ((MAX_TILE_WIDTH_B64 << min) < header.sb64Cols) min++;
        int max = 1;
        while ((header.sb64Cols >> max) >= MIN_TILE_WIDTH_B64) max++;
        max--;
        header.tileColsLog2 = min;
        while ((header.tileColsLog2 < max) && bits.readFlag()) header.tileColsLog2++;
        header.tileRowsLog2 = bits.readBits(1);
        if (header.tileRowsLog2 != 0) header.tileRowsLog2 += bits.readBits(1);
    }

    /**
     * Reads a number whose sign comes behind it (su(1+n) of the specification).
     *
     * @param count Number of bits without the sign.
     */
    static int readSigned(@NotNull BitReader bits, int count) throws VideoFormatException {
        int value = bits.readBits(count);
        boolean negative = bits.readFlag();
        return negative ? -value : value;
    }

    private static VideoFormatException broken(String detail) {
        return new VideoFormatException(Problem.BROKEN_DATA, detail);
    }

}
