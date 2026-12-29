package de.keksuccino.persephone.media.video.container;

import de.keksuccino.persephone.media.video.VideoFormatException;
import de.keksuccino.persephone.media.video.VideoFormatException.Problem;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.List;

/**
 * The tracks of a file that get played.
 *
 * @param audio NULL if the file has no audio track that can get played.
 * @param audioProblem Why the audio of the file can't get played, NULL if there is audio that works or no audio at all.
 */
@ApiStatus.Internal
public record TrackSelection<T extends TrackSelection.Candidate>(@NotNull T video, @Nullable T audio, @Nullable VideoFormatException audioProblem) {

    /**
     * @param tracks All tracks in the order of the file.
     * @throws VideoFormatException If there is no video track that can get played.
     */
    @NotNull
    public static <T extends Candidate> TrackSelection<T> of(@NotNull List<T> tracks) throws VideoFormatException {
        T video = select(tracks, TrackType.VIDEO);
        if (video == null) throw new VideoFormatException(Problem.NO_VIDEO_TRACK);
        VideoFormatException videoProblem = video.getProblem();
        if (videoProblem != null) throw videoProblem;
        T audio = select(tracks, TrackType.AUDIO);
        VideoFormatException audioProblem = (audio != null) ? audio.getProblem() : null;
        return new TrackSelection<>(video, (audioProblem != null) ? null : audio, audioProblem);
    }

    /**
     * Returns the best track of a type. That it can get played matters the most, then its priority, then the order in the file.
     */
    @Nullable
    private static <T extends Candidate> T select(List<T> tracks, TrackType type) {
        T best = null;
        for (T track : tracks) {
            if ((track.getType() == type) && ((best == null) || isBetter(track, best))) best = track;
        }
        return best;
    }

    private static boolean isBetter(Candidate track, Candidate best) {
        boolean playable = track.getProblem() == null;
        return (playable == (best.getProblem() == null)) ? (track.getPriority() > best.getPriority()) : playable;
    }

    /**
     * A track of the file, before it's clear which ones get played.
     */
    public interface Candidate {

        /**
         * Returns NULL for subtitles and everything else.
         */
        @Nullable
        TrackType getType();

        /**
         * Why the track can't get played, NULL if it can.
         */
        @Nullable
        VideoFormatException getProblem();

        /**
         * Higher is better. Depends on what the file says about which track should get played.
         */
        int getPriority();

    }

}
