package de.keksuccino.persephone.media.video.player;

import de.keksuccino.persephone.media.video.VideoFormatException;
import de.keksuccino.persephone.media.video.VideoFormatException.Problem;
import de.keksuccino.persephone.media.video.container.AudioFrames;
import de.keksuccino.persephone.media.video.container.AudioTrackInfo;
import de.keksuccino.persephone.media.video.container.DownloadSource;
import de.keksuccino.persephone.media.video.container.TrackInfo;
import de.keksuccino.persephone.media.video.matroska.MatroskaWriter;
import org.junit.jupiter.api.Test;
import java.io.IOException;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ContainerMediaTest {

    /**
     * How much of the files is there when the video gets opened: the header and a part of the first picture.
     */
    private static final int DOWNLOADED = 1000;

    /**
     * Only the first packet tells that the sound has another codec than what the header says.
     */
    @Test
    void theCodecOfTheAudioCanTurnOutToBeAnotherOneLater() throws IOException {
        DownloadSource source = new DownloadSource(MatroskaWriter.videoFileWithLateAudio("A_MPEG/L3", AudioFrames.mpeg(AudioFrames.MP2, 1)));
        source.downloaded = DOWNLOADED;
        ContainerMedia media = new ContainerMedia(() -> source);
        TrackInfo track = media.getInfo().audioTrack();
        assertNotNull(track);
        source.downloaded = (int) source.size();
        VideoFormatException problem = assertThrows(VideoFormatException.class, () -> media.openAudioReader(track));
        assertEquals(Problem.AUDIO_CODEC, problem.getProblem());
        assertArrayEquals(new Object[]{"MP2"}, problem.getDetails());
        assertNotNull(media.openVideoReader().read());
    }

    @Test
    void theFirstPacketNormallyChangesNothing() throws IOException {
        DownloadSource source = new DownloadSource(MatroskaWriter.videoFileWithLateAudio("A_MPEG/L3", AudioFrames.mpeg(AudioFrames.MP3_STEREO, 1)));
        source.downloaded = DOWNLOADED;
        ContainerMedia media = new ContainerMedia(() -> source);
        source.downloaded = (int) source.size();
        assertNotNull(media.openAudioReader(media.getInfo().audioTrack()).read());
    }

    @Test
    void theInfoHasTheDetailsOfAllTracks() throws IOException {
        DownloadSource source = new DownloadSource(MatroskaWriter.videoFileWithLateAudio("A_MPEG/L3", AudioFrames.mpeg(AudioFrames.MP3_STEREO, 1)));
        source.downloaded = (int) source.size();
        MediaInfo info = new ContainerMedia(() -> source).getInfo();
        assertEquals(info.tracks(), Stream.concat(Stream.of(info.videoDetails().track()), info.audioDetails().stream().map(AudioTrackInfo::track)).toList());
        assertEquals(info.audioTrack(), info.audioDetails().getFirst().track());
        assertEquals(List.of(), info.subtitleDetails());
        // Values that get corrected later must not lose the details
        assertSame(info.videoDetails(), info.withSize(64, 32).videoDetails());
    }

}
