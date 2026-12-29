package de.keksuccino.persephone.media.video.decoder;

import de.keksuccino.persephone.media.video.VideoFormatException;
import org.jetbrains.annotations.ApiStatus;

/**
 * The largest pictures that the decoders accept. They need a lot of memory, and a few bytes of broken data are enough to ask for a huge picture.
 */
@ApiStatus.Internal
public final class VideoLimits {

    /** The picture size limit of AV1 level 5.0, enough for 4096x2176. */
    public static final int MAX_PIXELS = 8912896;
    private static final int MAX_SIDE = 8192;

    private VideoLimits() {
    }

    /**
     * Has to get called for every size that comes from the data of a video, before anything allocates memory for it.
     *
     * @throws VideoFormatException If one side is longer than 8192 pixels, or if there are more than {@link #MAX_PIXELS} pixels.
     */
    public static void checkSize(int width, int height) throws VideoFormatException {
        if ((width > MAX_SIDE) || (height > MAX_SIDE) || ((width * height) > MAX_PIXELS)) throw new VideoFormatException(VideoFormatException.Problem.RESOLUTION, width, height);
    }

}
