package de.keksuccino.persephone.media.video.container;

import de.keksuccino.persephone.media.video.VideoFormatException;
import de.keksuccino.persephone.media.video.VideoFormatException.Problem;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.List;
import java.util.Objects;

/**
 * The tracks of a file, and which ones get played if nobody chooses others.
 */
@ApiStatus.Internal
public final class TrackList {

    private final List<TrackInfo> all;
    private final List<AudioTrackInfo> audio;
    private final List<SubtitleTrackInfo> subtitles;
    private final VideoTrackInfo defaultVideo;
    @Nullable
    private final AudioTrackInfo defaultAudio;
    @Nullable
    private final VideoFormatException audioProblem;

    /**
     * @param all All tracks in the order of the file, except for things like cover images.
     * @param video The video tracks without a problem.
     * @param audio The audio tracks without a problem.
     * @param subtitles The subtitle tracks without a problem.
     * @throws VideoFormatException If there is no video track that can get played.
     */
    public TrackList(@NotNull List<TrackInfo> all, @NotNull List<VideoTrackInfo> video, @NotNull List<AudioTrackInfo> audio, @NotNull List<SubtitleTrackInfo> subtitles) throws VideoFormatException {
        this.all = List.copyOf(all);
        this.audio = List.copyOf(audio);
        this.subtitles = List.copyOf(subtitles);
        TrackInfo bestVideo = select(all, TrackType.VIDEO);
        if (bestVideo == null) throw new VideoFormatException(Problem.NO_VIDEO_TRACK);
        if (bestVideo.problem() != null) throw bestVideo.problem();
        TrackInfo bestAudio = select(all, TrackType.AUDIO);
        this.audioProblem = (bestAudio != null) ? bestAudio.problem() : null;
        VideoTrackInfo defaultVideo = null;
        for (VideoTrackInfo track : video) {
            if (track.track().equals(bestVideo)) defaultVideo = track;
        }
        AudioTrackInfo defaultAudio = null;
        for (AudioTrackInfo track : audio) {
            if (track.track().equals(bestAudio)) defaultAudio = track;
        }
        this.defaultVideo = Objects.requireNonNull(defaultVideo);
        this.defaultAudio = defaultAudio;
    }

    /**
     * Returns the track of a type that should get played by default, or NULL if there is none. Out of several equal ones, the first one wins.
     */
    @Nullable
    private static TrackInfo select(List<TrackInfo> tracks, TrackType type) {
        TrackInfo best = null;
        for (TrackInfo track : tracks) {
            if ((track.type() == type) && ((best == null) || (getPriority(track) > getPriority(best)))) best = track;
        }
        return best;
    }

    /**
     * Tracks for special purposes only get played if there are no others, not even some that can't get played. It would be confusing to only hear a commentary, without any hint that the real sound
     * uses a codec that isn't supported.
     */
    private static int getPriority(TrackInfo track) {
        boolean special = track.has(TrackFlag.COMMENTARY) || track.has(TrackFlag.HEARING_IMPAIRED) || track.has(TrackFlag.VISUAL_IMPAIRED);
        return (special ? 0 : 8) + (track.isPlayable() ? 4 : 0) + (track.has(TrackFlag.DISABLED) ? 0 : 2) + (track.has(TrackFlag.DEFAULT) ? 1 : 0);
    }

    /**
     * See {@link Demuxer#getTracks()}.
     */
    @NotNull
    public List<TrackInfo> getAll() {
        return this.all;
    }

    @NotNull
    public List<AudioTrackInfo> getAudio() {
        return this.audio;
    }

    @NotNull
    public List<SubtitleTrackInfo> getSubtitles() {
        return this.subtitles;
    }

    @NotNull
    public VideoTrackInfo getDefaultVideo() {
        return this.defaultVideo;
    }

    /**
     * The audio track that gets played if nobody chooses another one, see {@link Demuxer#getAudioTrack()}. Returns NULL if the best one can't get played or if the file has no audio.
     * {@link #getAudio()} can still have others then, because tracks for special purposes never replace a normal one.
     */
    @Nullable
    public AudioTrackInfo getDefaultAudio() {
        return this.defaultAudio;
    }

    /**
     * Why there is no {@link #getDefaultAudio()} even though the file has audio. NULL if there is one, or if the file has no audio at all.
     */
    @Nullable
    public VideoFormatException getAudioProblem() {
        return this.audioProblem;
    }

    /**
     * The tracks that get read as long as nobody calls {@link Demuxer#selectTracks(TrackInfo...)}.
     */
    @NotNull
    public TrackInfo @NotNull [] getDefaultSelection() {
        TrackInfo video = this.defaultVideo.track();
        return (this.defaultAudio != null) ? new TrackInfo[]{video, this.defaultAudio.track()} : new TrackInfo[]{video};
    }

    /**
     * Checks the tracks for {@link Demuxer#selectTracks(TrackInfo...)}.
     *
     * @throws IllegalArgumentException If one of the tracks can't get read, or if there are several of one type.
     */
    public void checkSelection(@NotNull TrackInfo @NotNull ... tracks) {
        for (int i = 0; i < tracks.length; i++) {
            TrackInfo track = tracks[i];
            if (!this.all.contains(track) || !track.isPlayable()) throw new IllegalArgumentException("Track " + track.number() + " can't get played");
            if ((track.type() == TrackType.VIDEO) && !track.equals(this.defaultVideo.track())) throw new IllegalArgumentException("Only the default video track can get played");
            for (int j = 0; j < i; j++) {
                if (tracks[j].type() == track.type()) throw new IllegalArgumentException("Only one track of every type can get played");
            }
        }
    }

}
