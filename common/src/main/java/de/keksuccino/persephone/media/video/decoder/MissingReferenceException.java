package de.keksuccino.persephone.media.video.decoder;

import de.keksuccino.persephone.media.video.VideoFormatException;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;

/**
 * Thrown when a frame needs a reference slot that is empty, or anything else from an earlier frame that the decoder doesn't have. That's normal after starting in the middle of a video, because the
 * first frames can refer to frames from before the start. Such a frame can't get decoded, and the reference slots it would have replaced have to become empty.
 */
@ApiStatus.Internal
@SuppressWarnings("serial")
public final class MissingReferenceException extends VideoFormatException {

    private final int refreshFrameFlags;

    /**
     * @param codecName For the message.
     */
    public MissingReferenceException(@NotNull String codecName, int refreshFrameFlags) {
        super(Problem.BROKEN_DATA, codecName + " reference frame is missing");
        this.refreshFrameFlags = refreshFrameFlags;
    }

    /**
     * refresh_frame_flags of the frame: bit i is set if the frame would have replaced reference slot i. 0 if the frame only wanted to show the frame of an empty slot.
     */
    public int getRefreshFrameFlags() {
        return this.refreshFrameFlags;
    }

}
