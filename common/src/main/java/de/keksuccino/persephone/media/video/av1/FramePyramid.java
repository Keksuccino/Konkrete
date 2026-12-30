package de.keksuccino.persephone.media.video.av1;

import de.keksuccino.persephone.media.video.av1.header.FrameHeader;
import org.jetbrains.annotations.NotNull;

/**
 * Finds the frames that can lose their loop filters without anybody noticing it, see {@link de.keksuccino.persephone.media.video.decoder.Degradation#SKIP_FILTERS}.<br><br>
 *
 * Encoders normally build pyramids: first comes a frame that is many pictures ahead, then the one in the middle, then the ones in the middle of both halves and so on. The top layers have to stay exact, because the next
 * pyramid needs them. The lower layers are most of the frames, but their errors end with the pyramid.<br><br>
 *
 * <b>Other videos must not lose any filters.</b> In live streams, every frame uses the one before it. The errors of all frames would add up there until the next key frame, which can be minutes away. So a frame only counts as a
 * part of the lower layers if a frame of the top layers came shortly before it. Files without order hints don't tell the distances, so all of their frames stay exact too.
 */
final class FramePyramid {

    /** Frames whose closest reference is at least this many pictures away belong to the top layers. */
    private static final int MIN_TOP_DISTANCE = 5;
    /** The largest pyramids of common encoders have 32 pictures. Some have a few hidden frames more. */
    private static final int MAX_FRAMES = 40;

    /** How many of the next frames can still belong to the current pyramid. */
    private int framesLeft;

    /**
     * Has to get called for every new frame, in decoding order.
     *
     * @return If the frame is in one of the lower layers. Always false for frames without references.
     */
    boolean isInLowerLayers(@NotNull FrameHeader header) {
        if (header.frameIsIntra) {
            if (header.frameType == Av1Constants.KEY_FRAME) this.framesLeft = 0;
            return false;
        }
        int distance = Integer.MAX_VALUE;
        for (int reference = Av1Constants.LAST_FRAME; reference <= Av1Constants.ALTREF_FRAME; reference++) {
            distance = Math.min(distance, Math.abs(header.sequence.getRelativeDist(header.orderHints[reference], header.orderHint)));
        }
        if (distance >= MIN_TOP_DISTANCE) {
            this.framesLeft = MAX_FRAMES;
            return false;
        }
        if (this.framesLeft == 0) return false;
        this.framesLeft--;
        return true;
    }

}
