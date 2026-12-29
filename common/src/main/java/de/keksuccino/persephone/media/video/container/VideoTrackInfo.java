package de.keksuccino.persephone.media.video.container;

import de.keksuccino.persephone.media.video.VideoCodec;
import org.jetbrains.annotations.NotNull;

/**
 * What a file says about its video track. The video data itself can say something else, and it's what counts. The real size of a picture is in
 * {@link de.keksuccino.persephone.media.video.decoder.DecodedPicture}, and it can even change in the middle of a video.<br>
 * To find the same track again, always compare {@link #track()}. The objects of this class normally aren't equal for two demuxers, not even for the same file, because of the array in them.
 *
 * @param codecPrivate Setup data of the codec, empty if there is none. It always has the format that Matroska files use, no matter which container it comes from: an AV1CodecConfigurationRecord for AV1, a
 * list of features for VP9 and nothing for VP8. Don't change the array, because the decoders get created with it.
 * @param width Width of the video in pixels, 0 if the file has no usable value.
 * @param height Height of the video in pixels, 0 if the file has no usable value.
 * @param displayWidth Width the video should get shown with, in pixels. Differs from the width for videos without square pixels. 0 if the file has no usable value.
 * @param displayHeight Height the video should get shown with, in pixels. 0 if the file has no usable value, so check it before calculating an aspect ratio.
 * @param frameDurationNanos How long a frame is visible on average, 0 if the file doesn't have it. Only good as information: frames can have different durations, so for playing, only the timestamps
 * of the packets count.
 */
public record VideoTrackInfo(@NotNull TrackInfo track, @NotNull VideoCodec codec, byte @NotNull [] codecPrivate, int width, int height, int displayWidth, int displayHeight, long frameDurationNanos, @NotNull ColorInfo colorInfo) {

    /**
     * The average frame rate, calculated from {@link #frameDurationNanos()}. Returns 0 if the file doesn't have it.
     */
    public double framesPerSecond() {
        return (this.frameDurationNanos > 0L) ? (1_000_000_000.0D / this.frameDurationNanos) : 0.0D;
    }

}
