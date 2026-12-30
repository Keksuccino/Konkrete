package de.keksuccino.persephone.media.video.decoder;

import de.keksuccino.persephone.media.video.VideoFormatException;
import de.keksuccino.persephone.media.video.VideoFormatException.Problem;
import org.jetbrains.annotations.ApiStatus;

/**
 * The largest pictures that the decoders accept. They need a lot of memory, and a few bytes of broken data are enough to ask for a huge picture.<br><br>
 *
 * The limit counts pixels, but the memory also depends on the format: a picture of the maximum size needs 13 MB with 8 bits and 4:2:0, 27 MB with 10 bits, and 53 MB with 10 or 12 bits and 4:4:4. A decoder keeps about 12 pictures,
 * so the last one only plays if the game has enough memory. If it runs out, the video fails with an error. A limit for the memory would also refuse such videos when there's enough of it.
 */
@ApiStatus.Internal
public final class VideoLimits {

    /** The picture size limit of AV1 level 5.0, enough for 4096x2176. */
    public static final int MAX_PIXELS = 8912896;
    private static final int MAX_SIDE = 8192;

    private VideoLimits() {
    }

    /**
     * Has to get called for every size that comes from the data of a video, before anything allocates memory for it.<br>
     * Every video starts with a key frame, so its size tells if the video is supported. The other frames only follow after one with a fine size, so for them it's much more likely that the header is broken, and that's no
     * reason to give up the whole video.
     *
     * @throws VideoFormatException If one side is longer than 8192 pixels, or if there are more than {@link #MAX_PIXELS} pixels. The problem is {@link Problem#RESOLUTION} for key frames, and
     *                              {@link Problem#BROKEN_DATA} for all others.
     */
    public static void checkSize(int width, int height, boolean keyFrame) throws VideoFormatException {
        if ((width <= MAX_SIDE) && (height <= MAX_SIDE) && ((width * height) <= MAX_PIXELS)) return;
        if (keyFrame) throw new VideoFormatException(Problem.RESOLUTION, width, height);
        throw new VideoFormatException(Problem.BROKEN_DATA, "Video frame is too large");
    }

}
