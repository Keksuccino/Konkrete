package de.keksuccino.persephone.media.video.container;

import de.keksuccino.persephone.media.video.VideoCodec;
import org.jetbrains.annotations.NotNull;

/**
 * The video track that gets played. The values come from the file and don't have to fit to the video data, so the headers of the video data are what counts.
 *
 * @param codecPrivate Setup data of the codec, empty if there is none. It always has the format that Matroska files use, no matter which container it comes from: an AV1CodecConfigurationRecord for AV1, a
 * list of features for VP9 and nothing for VP8.
 * @param width Width of the video in pixels, 0 if the file has no usable value.
 * @param height Height of the video in pixels, 0 if the file has no usable value.
 * @param displayWidth Width the video should get shown with, in pixels. Differs from the width for videos without square pixels.
 * @param displayHeight Height the video should get shown with, in pixels.
 * @param frameDurationNanos Duration of one frame, 0 if the file doesn't have it.
 */
public record VideoTrackInfo(long number, @NotNull VideoCodec codec, byte @NotNull [] codecPrivate, int width, int height, int displayWidth, int displayHeight, long frameDurationNanos, @NotNull ColorInfo colorInfo) {

    /**
     * Returns 0 if the file doesn't have the frame rate.
     */
    public double framesPerSecond() {
        return (this.frameDurationNanos > 0L) ? (1_000_000_000.0D / this.frameDurationNanos) : 0.0D;
    }

}
