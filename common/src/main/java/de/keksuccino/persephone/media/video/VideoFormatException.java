package de.keksuccino.persephone.media.video;

import org.jetbrains.annotations.NotNull;
import java.io.IOException;
import java.util.Arrays;

/**
 * Thrown when a video can't get played, because it's broken or uses something that isn't supported. {@link #getProblem()} tells what's wrong. The message of the exception is only
 * for the log.<br><br>
 *
 * {@link de.keksuccino.persephone.media.video.player.VideoPlayer#getErrorMessage()} already returns a localized text for the user. Other code can show the same texts: their
 * translation key is {@code persephone.video_player.error.} and the name of the {@link Problem} in lower case, like {@code persephone.video_player.error.video_codec}, and
 * {@link #getDetails()} has their arguments.<br><br>
 *
 * Not every problem means that the whole video is useless. The ones of {@link de.keksuccino.persephone.media.video.container.Demuxer#getAudioProblem()} and
 * {@link de.keksuccino.persephone.media.video.container.TrackInfo#problem()} only belong to one track, and the video still works without its audio and subtitle tracks. While a
 * video gets decoded, {@link Problem#BROKEN_DATA} only means that a part of it is broken.
 */
@SuppressWarnings("serial")
public class VideoFormatException extends IOException {

    @NotNull
    private final Problem problem;
    private final Object @NotNull [] details;

    public VideoFormatException(@NotNull Problem problem, @NotNull Object... details) {
        super(problem + ((details.length > 0) ? " " + Arrays.toString(details) : ""));
        this.problem = problem;
        this.details = details;
    }

    @NotNull
    public Problem getProblem() {
        return this.problem;
    }

    /**
     * What has to get inserted into the text for the user, for example the name of the codec. The doc of every {@link Problem} tells which values it has. The array is empty for
     * the ones without any. It's not a copy, so don't change it.
     */
    public Object @NotNull [] getDetails() {
        return this.details;
    }

    public enum Problem {

        /** The file is no video, or none of a supported type. */
        CONTAINER,
        /** The data of the file is broken. While decoding, that's only true for a part of it, and the rest can still work. Detail: what is broken (technical, not localized). */
        BROKEN_DATA,
        NO_VIDEO_TRACK,
        ENCRYPTED,
        /** Detail: name of the codec, like "H.264". */
        VIDEO_CODEC,
        /** The codec of the audio isn't supported. The video still works without sound. Detail: name of the codec, like "AAC". */
        AUDIO_CODEC,
        /** The audio has more than two channels. The video still works without sound. Detail: number of channels. */
        AUDIO_CHANNELS,
        /** Detail: name of the format, like "VobSub". */
        SUBTITLE_FORMAT,
        /** Detail: bits per color channel, 10 or 12. */
        BIT_DEPTH,
        /** Detail: name of the format, like "4:4:4". */
        CHROMA_FORMAT,
        /** HDR video (PQ or HLG). */
        HDR,
        /** The video is too large. Details: width and height. */
        RESOLUTION

    }

}
