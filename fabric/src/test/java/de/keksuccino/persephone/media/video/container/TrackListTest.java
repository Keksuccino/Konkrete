package de.keksuccino.persephone.media.video.container;

import de.keksuccino.persephone.media.video.AudioCodec;
import de.keksuccino.persephone.media.video.VideoCodec;
import de.keksuccino.persephone.media.video.VideoFormatException;
import de.keksuccino.persephone.media.video.VideoFormatException.Problem;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class TrackListTest {

    /**
     * Every letter is a flag of the track: D for default, X for disabled, C for commentary, H and V for hearing and visual impaired, O for original. A minus stands for a codec that isn't supported.
     *
     * @param expected Index of the track that gets played, or the one with the problem as negative number.
     */
    @ParameterizedTest
    @CsvSource({
            "D D, 1",
            "O D D, 2",
            "-D O, 2",
            "XD O, 2",
            "-D XO, 2",
            "CD O, 2",
            "CD -D, -2",
            "HD VD -X, -3",
            "CO VD, 2",
            "-C -, -2",
            "-DC, -1"
    })
    void playsTheTrackThatFitsBest(String tracks, int expected) throws VideoFormatException {
        List<AudioTrackInfo> playable = new ArrayList<>();
        List<TrackInfo> all = new ArrayList<>(List.of(info(10, TrackType.VIDEO, null)));
        for (String flags : tracks.split(" ")) {
            TrackInfo track = info(all.size(), TrackType.AUDIO, flags.startsWith("-") ? new VideoFormatException(Problem.AUDIO_CODEC, "AAC") : null, flags(flags));
            all.add(track);
            if (track.isPlayable()) playable.add(audio(track));
        }
        TrackList list = new TrackList(all, List.of(video(all.getFirst())), playable, List.of());
        if (expected > 0) {
            assertEquals(expected, list.getDefaultAudio().track().number());
            assertNull(list.getAudioProblem());
        } else {
            assertNull(list.getDefaultAudio());
            assertSame(all.get(-expected).problem(), list.getAudioProblem());
        }
        assertEquals((expected > 0) ? 2 : 1, list.getDefaultSelection().length);
    }

    private static TrackFlag[] flags(String letters) {
        return Arrays.stream(TrackFlag.values()).filter(flag -> letters.indexOf(switch (flag) {
            case DEFAULT -> 'D';
            case FORCED -> 'F';
            case ORIGINAL -> 'O';
            case COMMENTARY -> 'C';
            case HEARING_IMPAIRED -> 'H';
            case VISUAL_IMPAIRED -> 'V';
            case DISABLED -> 'X';
        }) >= 0).toArray(TrackFlag[]::new);
    }

    @Test
    void videosWithoutAnythingToSeeCannotGetPlayed() {
        VideoFormatException problem = new VideoFormatException(Problem.VIDEO_CODEC, "H.264");
        assertSame(problem, assertThrows(VideoFormatException.class, () -> new TrackList(List.of(info(1, TrackType.VIDEO, problem)), List.of(), List.of(), List.of())));
        TrackInfo audio = info(1, TrackType.AUDIO, null);
        assertEquals(Problem.NO_VIDEO_TRACK, assertThrows(VideoFormatException.class, () -> new TrackList(List.of(audio), List.of(), List.of(audio(audio)), List.of())).getProblem());
    }

    private static TrackInfo info(long number, TrackType type, VideoFormatException problem, TrackFlag... flags) {
        Set<TrackFlag> set = EnumSet.noneOf(TrackFlag.class);
        set.addAll(List.of(flags));
        return new TrackInfo(number, type, "", null, null, set, problem);
    }

    private static VideoTrackInfo video(TrackInfo track) {
        return new VideoTrackInfo(track, VideoCodec.AV1, new byte[0], 0, 0, 0, 0, 0L, ColorInfo.UNKNOWN);
    }

    private static AudioTrackInfo audio(TrackInfo track) {
        return new AudioTrackInfo(track, AudioCodec.OPUS, new byte[0], 48000.0D, 2, 0L, 0L);
    }

}
