package de.keksuccino.persephone.media.video.vp8.frame;

import de.keksuccino.persephone.media.video.decoder.frame.FramePool;
import de.keksuccino.persephone.media.video.decoder.frame.PixelFormat;
import de.keksuccino.persephone.media.video.decoder.frame.VideoFrame;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;

/**
 * A VP8 frame with its segment map, which later frames can use instead of an own one.
 */
@ApiStatus.Internal
public final class Vp8Frame extends VideoFrame {

    /** segment_id of all macroblocks, row by row. Has leftovers of another frame if this one didn't update the map. */
    public byte @NotNull [] segmentIds = new byte[0];

    public Vp8Frame(@NotNull FramePool<?> pool, int alignedWidth, int alignedHeight, @NotNull PixelFormat format) {
        super(pool, alignedWidth, alignedHeight, format);
    }

    /**
     * Has to get called before the frame gets its own segment map.
     */
    public void prepareSegmentIds(int macroblocks) {
        if (this.segmentIds.length < macroblocks) this.segmentIds = new byte[macroblocks];
    }

}
