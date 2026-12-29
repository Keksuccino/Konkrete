package de.keksuccino.persephone.media.video.player;

import de.keksuccino.persephone.media.video.VideoFormatException;
import de.keksuccino.persephone.media.video.container.TrackInfo;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.List;

/**
 * What a video file tells about itself before anything gets decoded.
 *
 * @param width Width the video should get shown with, 0 if unknown.
 * @param height Height the video should get shown with, 0 if unknown.
 * @param framesPerSecond 0 if unknown.
 * @param duration In microseconds, 0 if unknown.
 * @param startOffset The time in the file that the video starts at, in microseconds. Normally 0. Everything that gets read from the file has its times without it already. It's only needed for
 *                    subtitles from separate files, because they use the original times.
 * @param tracks All tracks of the file, also the ones that can't get played.
 * @param audioTrack The audio track that gets played if nobody chooses another one, NULL if there is no audio or none that can get played.
 * @param audioProblem Why the audio of the video can't get played, NULL if everything is fine or if there is no audio.
 */
record MediaInfo(int width, int height, double framesPerSecond, long duration, long startOffset, @NotNull List<TrackInfo> tracks, @Nullable TrackInfo audioTrack, @Nullable VideoFormatException audioProblem) {

    /**
     * If the file has this track and if it can get played.
     */
    boolean canPlay(@NotNull TrackInfo track) {
        return track.isPlayable() && this.tracks.contains(track);
    }

    @NotNull
    MediaInfo withSize(int width, int height) {
        return new MediaInfo(width, height, this.framesPerSecond, this.duration, this.startOffset, this.tracks, this.audioTrack, this.audioProblem);
    }

}
