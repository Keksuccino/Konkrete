package de.keksuccino.persephone.media.video.vp9.header;

import de.keksuccino.persephone.media.video.VideoFormatException;
import de.keksuccino.persephone.media.video.decoder.BitReader;
import de.keksuccino.persephone.media.video.vp9.Vp9Constants;
import org.jetbrains.annotations.NotNull;
import java.util.Arrays;

/**
 * Reads the settings of the loop filter (loop_filter_params, section 6.2.8 of the specification), and calculates how strong the filter is for every kind of block.<br><br>
 *
 * A frame has one level for the filter, and deltas that get added to it for some blocks. They depend on the reference frame, and for inter blocks also on the mode. The deltas stay the same for later
 * frames until one of them changes them, so every parser needs its own object.
 */
final class LoopFilterParams {

    private static final int MAX_LOOP_FILTER = 63;

    /** loop_filter_ref_deltas: what gets added to the level, with the reference frame as index (INTRA_FRAME for intra blocks). */
    private final byte[] refDeltas = new byte[4];
    /** loop_filter_mode_deltas: what also gets added for inter blocks, first for ZEROMV and then for all other modes. */
    private final byte[] modeDeltas = new byte[2];
    private boolean deltaEnabled;

    LoopFilterParams() {
        this.reset();
    }

    /**
     * Sets the deltas back to their defaults (the part of setup_past_independence for the loop filter): a bit more for intra blocks, and a bit less for GOLDEN_FRAME and ALTREF_FRAME. Has to get
     * called before {@link #parse} for every independent frame.
     */
    void reset() {
        this.refDeltas[Vp9Constants.INTRA_FRAME] = 1;
        this.refDeltas[Vp9Constants.LAST_FRAME] = 0;
        this.refDeltas[Vp9Constants.GOLDEN_FRAME] = -1;
        this.refDeltas[Vp9Constants.ALTREF_FRAME] = -1;
        Arrays.fill(this.modeDeltas, (byte) 0);
    }

    /**
     * Reads the level and the sharpness into the header, and the deltas into this object. {@link #setLevels} has to follow.
     */
    void parse(@NotNull BitReader bits, @NotNull FrameHeader header) throws VideoFormatException {
        header.loopFilterLevel = bits.readBits(6);
        header.loopFilterSharpness = bits.readBits(3);
        this.deltaEnabled = bits.readFlag();
        if (!this.deltaEnabled) return;
        boolean update = bits.readFlag();
        if (!update) return;
        readDeltas(bits, this.refDeltas);
        readDeltas(bits, this.modeDeltas);
    }

    private static void readDeltas(BitReader bits, byte[] deltas) throws VideoFormatException {
        for (int i = 0; i < deltas.length; i++) {
            boolean update = bits.readFlag();
            if (update) deltas[i] = (byte) FrameHeaderParser.readSigned(bits, 6);
        }
    }

    /**
     * Calculates the levels of all kinds of blocks for {@link FrameHeader#loopFilterLevels} (section 8.8.1 of the specification). The segmentation params have to be parsed already, because segments
     * can have their own level.
     */
    void setLevels(@NotNull FrameHeader header) {
        if (header.loopFilterLevel == 0) return;
        // The deltas count twice for high levels. That depends on the level of the frame, also for segments with their own level
        int shift = header.loopFilterLevel >> 5;
        for (int segment = 0; segment < Vp9Constants.MAX_SEGMENTS; segment++) {
            int level = header.loopFilterLevel;
            if (header.isFeatureActive(segment, Vp9Constants.SEG_LVL_ALT_L)) {
                int data = header.getFeatureData(segment, Vp9Constants.SEG_LVL_ALT_L);
                level = clamp(header.segmentationAbsOrDeltaUpdate ? data : (level + data));
            }
            for (int refFrame = 0; refFrame < 4; refFrame++) {
                for (int mode = 0; mode < 2; mode++) {
                    int delta = !this.deltaEnabled ? 0 : (this.refDeltas[refFrame] + ((refFrame == Vp9Constants.INTRA_FRAME) ? 0 : this.modeDeltas[mode]));
                    header.loopFilterLevels[(segment * 8) + (refFrame * 2) + mode] = (byte) clamp(level + (delta << shift));
                }
            }
        }
    }

    private static int clamp(int level) {
        return Math.max(0, Math.min(MAX_LOOP_FILTER, level));
    }

}
