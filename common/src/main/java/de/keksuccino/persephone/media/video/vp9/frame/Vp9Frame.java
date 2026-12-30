package de.keksuccino.persephone.media.video.vp9.frame;

import de.keksuccino.persephone.media.video.decoder.VideoColors;
import de.keksuccino.persephone.media.video.decoder.frame.FramePool;
import de.keksuccino.persephone.media.video.decoder.frame.PixelFormat;
import de.keksuccino.persephone.media.video.decoder.frame.VideoFrame;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;

/**
 * A VP9 frame. Later frames can have another size and still use it as a reference.
 */
@ApiStatus.Internal
public final class Vp9Frame extends VideoFrame {

    /** Size of the picture in luma pixels. */
    public int width;
    public int height;
    @NotNull
    public VideoColors colors = VideoColors.UNKNOWN;

    public Vp9Frame(@NotNull FramePool<?> pool, int alignedWidth, int alignedHeight, @NotNull PixelFormat format) {
        super(pool, alignedWidth, alignedHeight, format);
    }

}
