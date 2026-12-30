package de.keksuccino.persephone.media.video.av1.frame;

import de.keksuccino.persephone.media.video.av1.entropy.CdfContext;
import de.keksuccino.persephone.media.video.av1.header.FrameHeader;
import de.keksuccino.persephone.media.video.decoder.frame.FramePool;
import de.keksuccino.persephone.media.video.decoder.frame.PixelFormat;
import de.keksuccino.persephone.media.video.decoder.frame.VideoFrame;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * An AV1 frame with everything later frames need from it when they use it as a reference.<br>
 * The {@link #header} is there from the start. Everything else in this class gets filled while the frame gets parsed, so later frames may only read it once {@link #parsed} is
 * true. Until then, the arrays still have the data of another frame, because frames get pooled.
 */
@ApiStatus.Internal
public final class Av1Frame extends VideoFrame {

    /** The header of the frame. NULL while the frame is in the pool. */
    @Nullable
    public FrameHeader header;
    /** The CDFs that frames start with when they use this frame as their primary reference frame. */
    @NotNull
    public final CdfContext cdfs = new CdfContext();
    /**
     * The segmentation map: the segment id of every block (SavedSegmentIds), one byte per 4x4 luma pixels. A row has {@link FrameHeader#miCols} entries. Only valid with
     * {@link #hasSegmentIds}.
     */
    public byte @NotNull [] segmentIds = new byte[0];
    /** False if all segment ids of the frame are 0, {@link #segmentIds} has leftovers of another frame then. */
    public boolean hasSegmentIds;
    /**
     * The motion vectors of the frame with their reference frames (SavedMvs and SavedRefFrames), one int per 8x8 luma pixels. Only valid for frames that later frames may use
     * for their motion fields. Owned by {@link de.keksuccino.persephone.media.video.av1.parse.MotionField}, which describes the format.
     */
    public int @NotNull [] savedMvs = new int[0];
    /** SavedOrderHints: the order hints of the reference frames that this frame used. */
    public final int[] savedOrderHints = new int[8];

    public Av1Frame(@NotNull FramePool<?> pool, int alignedWidth, int alignedHeight, @NotNull PixelFormat format) {
        super(pool, alignedWidth, alignedHeight, format);
    }

    @Override
    protected void start() {
        super.start();
        this.hasSegmentIds = false;
    }

    @Override
    protected void end() {
        this.header = null;
    }

}
