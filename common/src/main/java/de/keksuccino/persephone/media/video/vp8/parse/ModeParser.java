package de.keksuccino.persephone.media.video.vp8.parse;

import de.keksuccino.persephone.media.video.vp8.Vp8Constants;
import de.keksuccino.persephone.media.video.vp8.Vp8Tables;
import de.keksuccino.persephone.media.video.vp8.header.EntropyProbabilities;
import de.keksuccino.persephone.media.video.vp8.header.FrameHeader;
import de.keksuccino.persephone.media.video.vpx.BoolDecoder;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Arrays;

/**
 * Parses the headers of macroblocks in the first partition (section 19.3 of RFC 6386): segment ids, prediction modes and motion vectors. One object per thread. The fields have the values of the
 * macroblock that got parsed last.
 */
public final class ModeParser {

    /** The modes of the subblocks around a macroblock without B_PRED, for the contexts of its neighbors, with the luma mode as index: 4 times 4 bits (section 11.3). */
    private static final int[] IMPLIED_SUBBLOCK_MODES = {Vp8Constants.B_DC_PRED * 0x1111, Vp8Constants.B_VE_PRED * 0x1111, Vp8Constants.B_HE_PRED * 0x1111, Vp8Constants.B_TM_PRED * 0x1111};

    private final MvParser mvParser = new MvParser();

    private FrameHeader header;
    private BoolDecoder decoder;
    private byte[] yModeProbabilities;
    private byte[] uvModeProbabilities;
    /** The map that the segment ids get read from or written to, NULL if all of them are 0. */
    private byte[] segmentIds;
    private int mbRow;

    // Modes of the neighbor subblocks, only for key frames
    /** The modes of the lowest subblocks of the macroblocks above, 4 times 4 bits with the left one in the lowest bits. */
    private int[] aboveModes = new int[1];
    /** The modes of the subblocks on the left in the same format, with the top one in the lowest bits. */
    private int leftModes;

    // The current macroblock
    int segmentId;
    /** mb_skip_coeff: if there are no coefficients. */
    boolean skip;
    /** The reference frame, INTRA_FRAME for intra macroblocks. */
    int reference;
    int yMode;
    int uvMode;
    /** The modes of all subblocks for B_PRED, 4 bits per mode, starting with the lowest ones. */
    long subblockModes;

    /**
     * Has to get called before the first macroblock of a frame.
     *
     * @param decoder The decoder of the first partition, right behind the frame header.
     * @param segmentIds The segment map of the frame if it updates the map, otherwise the one it takes over. NULL if all segment ids are 0.
     */
    public void startFrame(@NotNull FrameHeader header, @NotNull BoolDecoder decoder, @NotNull EntropyProbabilities probabilities, byte @Nullable [] segmentIds) {
        this.header = header;
        this.decoder = decoder;
        this.yModeProbabilities = header.keyFrame ? Vp8Tables.KEY_FRAME_Y_MODE_PROBABILITIES : probabilities.yModes;
        this.uvModeProbabilities = header.keyFrame ? Vp8Tables.KEY_FRAME_UV_MODE_PROBABILITIES : probabilities.uvModes;
        this.segmentIds = segmentIds;
        if (this.aboveModes.length < header.mbCols) this.aboveModes = new int[header.mbCols];
        Arrays.fill(this.aboveModes, IMPLIED_SUBBLOCK_MODES[Vp8Constants.DC_PRED]);
        if (!header.keyFrame) this.mvParser.startFrame(header, decoder, probabilities.motionVectors);
    }

    /**
     * Forgets the frame, so a thread without work doesn't keep its memory alive.
     */
    public void clearFrame() {
        this.header = null;
        this.decoder = null;
        this.yModeProbabilities = null;
        this.uvModeProbabilities = null;
        this.segmentIds = null;
        this.mvParser.clearFrame();
    }

    /**
     * Has to get called before the first macroblock of a row.
     */
    void startRow(int mbRow) {
        this.mbRow = mbRow;
        this.leftModes = IMPLIED_SUBBLOCK_MODES[Vp8Constants.DC_PRED];
        if (!this.header.keyFrame) this.mvParser.startRow(mbRow);
    }

    /**
     * Parses all macroblocks of the frame. That's enough if only its segment map is needed.
     */
    public void parseAll() {
        for (int row = 0; row < this.header.mbRows; row++) {
            this.startRow(row);
            for (int mbCol = 0; mbCol < this.header.mbCols; mbCol++) this.parse(mbCol);
        }
    }

    /**
     * Motion vectors of the macroblock, only for inter macroblocks.
     */
    MvParser getMotionVectors() {
        return this.mvParser;
    }

    void parse(int mbCol) {
        FrameHeader header = this.header;
        BoolDecoder decoder = this.decoder;
        this.segmentId = 0;
        if (this.segmentIds != null) {
            int index = (this.mbRow * header.mbCols) + mbCol;
            if (header.updateSegmentMap) {
                byte[] probabilities = header.segmentProbabilities;
                int high = decoder.bit(probabilities[0] & 0xFF);
                this.segmentIds[index] = (byte) ((high << 1) | decoder.bit(probabilities[1 + high] & 0xFF));
            }
            this.segmentId = this.segmentIds[index];
        }
        this.skip = header.skipEnabled && decoder.flag(header.skipProbability);
        this.reference = Vp8Constants.INTRA_FRAME;
        if (header.keyFrame) {
            this.parseKeyFrameModes(decoder, mbCol);
            return;
        }
        if (decoder.flag(header.intraProbability)) {
            this.reference = !decoder.flag(header.lastProbability) ? Vp8Constants.LAST_FRAME : (Vp8Constants.GOLDEN_FRAME + decoder.bit(header.goldenProbability));
            this.yMode = this.mvParser.parse(mbCol, this.reference);
            return;
        }
        this.mvParser.addIntra(mbCol);
        this.yMode = decoder.tree(Vp8Tables.Y_MODE_TREE, this.yModeProbabilities, 0);
        if (this.yMode == Vp8Constants.B_PRED) {
            // Unlike in key frames, the neighbors don't matter
            long modes = 0L;
            for (int shift = 0; shift < 64; shift += 4) modes |= (long) decoder.tree(Vp8Tables.SUBBLOCK_MODE_TREE, Vp8Tables.SUBBLOCK_MODE_PROBABILITIES, 0) << shift;
            this.subblockModes = modes;
        }
        this.uvMode = decoder.tree(Vp8Tables.UV_MODE_TREE, this.uvModeProbabilities, 0);
    }

    private void parseKeyFrameModes(BoolDecoder decoder, int mbCol) {
        this.yMode = decoder.tree(Vp8Tables.KEY_FRAME_Y_MODE_TREE, this.yModeProbabilities, 0);
        if (this.yMode == Vp8Constants.B_PRED) {
            // Both have 4 bits per mode, and always the modes of the last subblocks that got parsed
            int above = this.aboveModes[mbCol];
            int left = this.leftModes;
            long modes = 0L;
            for (int shift = 0; shift < 64; shift += 4) {
                int aboveShift = shift & 15;
                int leftShift = (shift >> 4) << 2;
                int context = (((above >> aboveShift) & 15) * Vp8Constants.SUBBLOCK_MODES) + ((left >> leftShift) & 15);
                int mode = decoder.tree(Vp8Tables.SUBBLOCK_MODE_TREE, Vp8Tables.KEY_FRAME_SUBBLOCK_MODE_PROBABILITIES, context * (Vp8Constants.SUBBLOCK_MODES - 1));
                modes |= (long) mode << shift;
                above = (above & ~(15 << aboveShift)) | (mode << aboveShift);
                left = (left & ~(15 << leftShift)) | (mode << leftShift);
            }
            this.subblockModes = modes;
            this.aboveModes[mbCol] = above;
            this.leftModes = left;
        } else {
            int modes = IMPLIED_SUBBLOCK_MODES[this.yMode];
            this.aboveModes[mbCol] = modes;
            this.leftModes = modes;
        }
        this.uvMode = decoder.tree(Vp8Tables.UV_MODE_TREE, this.uvModeProbabilities, 0);
    }

}
