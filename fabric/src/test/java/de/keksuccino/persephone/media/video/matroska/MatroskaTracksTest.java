package de.keksuccino.persephone.media.video.matroska;

import de.keksuccino.persephone.media.subtitle.SubtitleFormat;
import de.keksuccino.persephone.media.video.VideoCodec;
import de.keksuccino.persephone.media.video.VideoFormatException;
import de.keksuccino.persephone.media.video.VideoFormatException.Problem;
import de.keksuccino.persephone.media.video.container.ArrayByteSource;
import de.keksuccino.persephone.media.video.container.Packet;
import de.keksuccino.persephone.media.video.container.SubtitleTrackInfo;
import de.keksuccino.persephone.media.video.container.TrackFlag;
import de.keksuccino.persephone.media.video.container.TrackInfo;
import de.keksuccino.persephone.media.video.container.TrackType;
import de.keksuccino.persephone.media.video.container.VideoTrackInfo;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.zip.Deflater;

import static de.keksuccino.persephone.media.video.container.PacketAssertions.*;
import static de.keksuccino.persephone.media.video.matroska.MatroskaWriter.*;
import static org.junit.jupiter.api.Assertions.*;

@Timeout(20)
class MatroskaTracksTest {

    private static final int HEADER_STRIPPING = 3;
    private static final int ZLIB = 0;
    private static final int FRAMES = 1;
    private static final int CODEC_PRIVATE = 2;

    @Test
    void listsAllTracksWithWhatTheFileSaysAboutThem() throws IOException {
        byte[] audio = element(ElementIds.AUDIO, number(ElementIds.CHANNELS, 6));
        MatroskaDemuxer demuxer = open(
                track(1, 1, "V_AV1", number(ElementIds.FLAG_DEFAULT, 0), text(ElementIds.LANGUAGE, "und")),
                track(2, 2, "A_OPUS", text(ElementIds.LANGUAGE, "ger"), element(ElementIds.NAME, "Größe ♪\n".getBytes(StandardCharsets.UTF_8))),
                track(3, 2, "A_VORBIS", text(ElementIds.LANGUAGE, "eng"), text(ElementIds.LANGUAGE_BCP_47, "pt-BR"), number(ElementIds.FLAG_COMMENTARY, 1), number(ElementIds.FLAG_ORIGINAL, 1)),
                track(4, 2, "A_OPUS", audio, number(ElementIds.FLAG_VISUAL_IMPAIRED, 1), number(ElementIds.FLAG_ENABLED, 0)),
                track(5, 17, "S_TEXT/ASS", element(ElementIds.CODEC_PRIVATE, data(9, 1)), number(ElementIds.FLAG_FORCED, 1)),
                track(6, 17, "S_VOBSUB", number(ElementIds.FLAG_HEARING_IMPAIRED, 1)),
                track(7, 18, "B_VOBBTN"));

        List<TrackInfo> tracks = demuxer.getTracks();
        assertEquals(List.of(1L, 2L, 3L, 4L, 5L, 6L), tracks.stream().map(TrackInfo::number).toList());
        assertEquals(new TrackInfo(1, TrackType.VIDEO, "AV1", null, null, Set.of(), null), tracks.get(0));
        assertEquals(new TrackInfo(2, TrackType.AUDIO, "Opus", "de", "Größe ♪", Set.of(TrackFlag.DEFAULT), null), tracks.get(1));
        assertEquals(new TrackInfo(3, TrackType.AUDIO, "Vorbis", "pt-BR", null, Set.of(TrackFlag.DEFAULT, TrackFlag.COMMENTARY, TrackFlag.ORIGINAL), null), tracks.get(2));
        // Surround sound is fine
        assertNull(tracks.get(3).problem());
        assertEquals(Set.of(TrackFlag.DEFAULT, TrackFlag.VISUAL_IMPAIRED, TrackFlag.DISABLED), tracks.get(3).flags());
        // Programs leave out the language if it's English
        assertEquals(new TrackInfo(5, TrackType.SUBTITLES, "ASS", "en", null, Set.of(TrackFlag.DEFAULT, TrackFlag.FORCED), null), tracks.get(4));
        assertEquals("VobSub", tracks.get(5).codecName());
        assertEquals(Problem.SUBTITLE_FORMAT, tracks.get(5).problem().getProblem());
        assertEquals(tracks.subList(1, 4), demuxer.getAudioTracks().stream().map(track -> track.track()).toList());
        List<SubtitleTrackInfo> subtitles = demuxer.getSubtitleTracks();
        assertEquals(1, subtitles.size());
        assertEquals(tracks.get(4), subtitles.get(0).track());
        assertEquals(SubtitleFormat.ASS, subtitles.get(0).format());
        assertArrayEquals(data(9, 1), subtitles.get(0).codecPrivate());
    }

    @Test
    void readsOnlyTheSelectedTracks() throws IOException {
        byte[] file = file(element(ElementIds.TRACKS, track(1, 1, "V_AV1"), track(2, 2, "A_OPUS"), track(3, 2, "A_OPUS"), track(4, 1, "V_VP9")),
                cluster(0, simpleBlock(1, 0, true, data(5, 1)), simpleBlock(2, 0, true, data(5, 2)), simpleBlock(3, 0, true, data(5, 3)), simpleBlock(4, 0, true, data(5, 4))));
        MatroskaDemuxer demuxer = new MatroskaDemuxer(new ArrayByteSource(file));
        List<TrackInfo> tracks = demuxer.getTracks();
        List<String> video = readAll(demuxer).subList(0, 1);
        // Tracks of another demuxer for the same file work too
        demuxer.selectTracks(new MatroskaDemuxer(new ArrayByteSource(file)).getTracks().get(2));
        List<String> audio = readAll(demuxer);
        assertEquals(1, audio.size());
        demuxer.selectTracks(tracks.get(0), tracks.get(2));
        assertEquals(List.of(video.get(0), audio.get(0)), readAll(demuxer));
        demuxer.selectTracks();
        assertNull(demuxer.readPacket());

        assertThrows(IllegalArgumentException.class, () -> demuxer.selectTracks(tracks.get(1), tracks.get(2)));
        assertThrows(IllegalArgumentException.class, () -> demuxer.selectTracks(tracks.get(3)));
        assertThrows(IllegalArgumentException.class, () -> demuxer.selectTracks(new TrackInfo(9, TrackType.AUDIO, "Opus", null, null, Set.of(), null)));
    }

    @ParameterizedTest
    @CsvSource({"V_MPEG4/ISO/AVC, H.264", "V_MPEGH/ISO/HEVC, H.265", "V_SOMETHING, SOMETHING"})
    void namesTheCodecOfVideosThatCannotGetPlayed(String codecId, String name) {
        assertVideoCodecProblem(name, track(1, 1, codecId));
    }

    @ParameterizedTest
    @CsvSource({"A_DTS, DTS", "A_AAC/MPEG4/LC, AAC", "A_MPEG/L2, MP2", "A_TRUEHD, TrueHD"})
    void playsVideosWithoutTheirSoundIfItsCodecIsNotSupported(String codecId, String name) throws IOException {
        MatroskaDemuxer demuxer = new MatroskaDemuxer(new ArrayByteSource(file(element(ElementIds.TRACKS, track(VIDEO, 1, "V_AV1"), track(AUDIO, 2, codecId)), cluster(0, simpleBlock(AUDIO, 0, true, data(5, 1)), simpleBlock(VIDEO, 0, true, data(5, 2))))));

        assertNull(demuxer.getAudioTrack());
        assertEquals(Problem.AUDIO_CODEC, demuxer.getAudioProblem().getProblem());
        assertArrayEquals(new Object[]{name}, demuxer.getAudioProblem().getDetails());
        assertPacket(demuxer.readPacket(), "VIDEO 0 0 0 key", data(5, 2));
        assertNull(demuxer.readPacket());
    }

    @ParameterizedTest
    @CsvSource({"VP80, VP8", "VP90, VP9", "av01, AV1"})
    void playsVideoThatCameFromAviFiles(String fourCc, VideoCodec codec) throws IOException {
        VideoTrackInfo track = open(videoForWindows(fourCc)).getVideoTrack();
        assertEquals(codec, track.codec());
        // The decoders don't know what is in there
        assertEquals(0, track.codecPrivate().length);
    }

    @Test
    void namesTheCodecOfVideoFromAviFiles() {
        assertVideoCodecProblem("MPEG-4", videoForWindows("XVID"));
        assertVideoCodecProblem("CVID", videoForWindows("cvid"));
    }

    private static byte[] videoForWindows(String fourCc) {
        byte[] header = ByteBuffer.allocate(58).position(16).put(fourCc.getBytes(StandardCharsets.US_ASCII)).array();
        return track(1, 1, CodecIds.VIDEO_FOR_WINDOWS, element(ElementIds.CODEC_PRIVATE, header));
    }

    private static void assertVideoCodecProblem(String name, byte[] track) {
        VideoFormatException exception = assertThrows(VideoFormatException.class, () -> open(track));
        assertEquals(Problem.VIDEO_CODEC, exception.getProblem());
        assertArrayEquals(new Object[]{name}, exception.getDetails());
    }

    /**
     * Cropping isn't supported, so the size has to be the one of the whole picture, with the pixels in the shape that the file wants.
     */
    @ParameterizedTest
    @CsvSource({
            // Width and height, crop at the sides and at the top and bottom, display size and unit of the file, display size of the whole picture
            "1920, 1080, 0, 0, 0, 0, 0, 1920, 1080",
            "1440, 1080, 0, 0, 1920, 1080, 0, 1920, 1080",
            "1440, 1080, 0, 0, 1920, 0, 0, 1920, 1080",
            "1440, 1080, 0, 0, 16, 9, 3, 1920, 1080",
            "1440, 1080, 0, 0, 32, 18, 1, 1920, 1080",
            "1440, 1080, 0, 0, 1920, 1080, 4, 1440, 1080",
            "1920, 1080, 0, 140, 0, 0, 0, 1920, 1080",
            "1920, 1080, 0, 140, 1920, 800, 0, 1920, 1080",
            "1440, 1080, 0, 140, 1920, 800, 0, 1920, 1080",
            "1440, 1080, 0, 140, 12, 5, 3, 1920, 1080",
            "1920, 1080, 960, 0, 0, 0, 0, 1920, 1080",
            "0, 0, 10, 10, 0, 0, 0, 0, 0"
    })
    void showsTheWholePictureInTheRightShape(int width, int height, int cropLeftAndRight, int cropTopAndBottom, int displayWidth, int displayHeight, int unit, int expectedWidth, int expectedHeight) throws IOException {
        byte[] video = element(ElementIds.VIDEO, number(ElementIds.PIXEL_WIDTH, width), number(ElementIds.PIXEL_HEIGHT, height), number(ElementIds.PIXEL_CROP_LEFT, cropLeftAndRight), number(ElementIds.PIXEL_CROP_RIGHT, cropLeftAndRight),
                number(ElementIds.PIXEL_CROP_TOP, cropTopAndBottom), number(ElementIds.PIXEL_CROP_BOTTOM, cropTopAndBottom), number(ElementIds.DISPLAY_WIDTH, displayWidth), number(ElementIds.DISPLAY_HEIGHT, displayHeight), number(ElementIds.DISPLAY_UNIT, unit));
        VideoTrackInfo track = open(track(1, 1, "V_AV1", video)).getVideoTrack();
        assertEquals(List.of(width, height, expectedWidth, expectedHeight), List.of(track.width(), track.height(), track.displayWidth(), track.displayHeight()));
    }

    @Test
    void addsBytesThatAreStrippedFromEveryFrame() throws IOException {
        byte[] tracks = element(ElementIds.TRACKS, track(1, 1, "V_AV1", compression(HEADER_STRIPPING, FRAMES, data(3, 7))), track(2, 2, "A_OPUS", compression(HEADER_STRIPPING, FRAMES, new byte[]{(byte) 0xF8})));
        byte[] cluster = cluster(0, simpleBlock(1, 0, true, data(50, 1)), lacedBlock(2, 0, List.of(data(10, 2), data(300, 3))));
        MatroskaDemuxer demuxer = new MatroskaDemuxer(new ArrayByteSource(file(tracks, cluster)));

        assertPacket(demuxer.readPacket(), "VIDEO 0 0 0 key", join(data(3, 7), data(50, 1)));
        // The length of an Opus packet is in its first byte, which is one of the stripped ones here
        assertPacket(demuxer.readPacket(), "AUDIO 0 20 0 key", join(new byte[]{(byte) 0xF8}, data(10, 2)));
        assertPacket(demuxer.readPacket(), "AUDIO 20 20 0 key", join(new byte[]{(byte) 0xF8}, data(300, 3)));
    }

    @Test
    void readsFramesThatAreCompressedWithZlib() throws IOException {
        byte[] codecPrivate = new byte[5000];
        byte[] tracks = element(ElementIds.TRACKS, track(1, 1, "V_VP8", compression(ZLIB, FRAMES | CODEC_PRIVATE, new byte[0]), element(ElementIds.CODEC_PRIVATE, deflate(codecPrivate))));
        byte[] keyFrame = new byte[100_000];
        keyFrame[0] = 0x10;
        byte[] hidden = {0x00, 1, 2};
        byte[] delta = {0x11, 3, 4};
        byte[] cutOff = Arrays.copyOf(deflate(data(500, 1)), 100);
        byte[] cluster = cluster(0, simpleBlock(1, 0, true, deflate(keyFrame)), simpleBlock(1, 10, false, data(30, 1)), simpleBlock(1, 20, false, cutOff), simpleBlock(1, 21, true, deflate(hidden)), simpleBlock(1, 40, false, deflate(delta)));
        MatroskaDemuxer demuxer = new MatroskaDemuxer(new ArrayByteSource(file(tracks, cluster)));

        assertArrayEquals(codecPrivate, demuxer.getVideoTrack().codecPrivate());
        // Broken data gets skipped
        assertPacket(demuxer.readPacket(), "VIDEO 0 0 0 key", keyFrame);
        assertPacket(demuxer.readPacket(), "VIDEO 21 0 0 key", hidden);
        assertPacket(demuxer.readPacket(), "VIDEO 40 0 0 -", delta);
        assertNull(demuxer.readPacket());
        // Seeking has to look into the frames to find out which ones are visible
        assertEquals(0, demuxer.seek(30_000_000));
        assertEquals(40_000_000, demuxer.seek(40_000_000));
        assertPacket(demuxer.readPacket(), "VIDEO 21 0 0 key", hidden);
    }

    @ParameterizedTest
    @CsvSource({"1, 1, V_AV1", "2, 1, V_AV1", "3, 1200, V_AV1", "3, 1200, V_MS/VFW/FOURCC"})
    void refusesUnknownCompression(int algorithm, int settingsSize, String codecId) {
        byte[] codecPrivate = element(ElementIds.CODEC_PRIVATE, new byte[40]);
        VideoFormatException exception = assertThrows(VideoFormatException.class, () -> open(track(1, 1, codecId, compression(algorithm, FRAMES | CODEC_PRIVATE, new byte[settingsSize]), codecPrivate)));
        assertEquals(Problem.BROKEN_DATA, exception.getProblem());
    }

    /**
     * A few kilobytes can turn into gigabytes, if every single frame of a block is allowed to have the maximum size.
     */
    @Test
    void smallBlocksCannotFillTheMemory() throws IOException {
        byte[] frame = deflate(new byte[ContentEncoding.MAX_FRAME_SIZE - 100]);
        byte[] tracks = element(ElementIds.TRACKS, track(1, 1, "V_AV1", compression(ZLIB, FRAMES, new byte[0])));
        MatroskaDemuxer demuxer = new MatroskaDemuxer(new ArrayByteSource(file(tracks, cluster(0, lacedBlock(1, 0, Collections.nCopies(200, frame)), simpleBlock(1, 50, true, deflate(data(9, 1)))))));

        Packet packet = demuxer.readPacket();
        for (int i = 0; packet.timestampNanos() == 0; i++) {
            assertTrue(i < 3);
            packet = demuxer.readPacket();
        }
        assertPacket(packet, "VIDEO 50 0 0 key", data(9, 1));
    }

    /**
     * Some programs leave the fonts in the header of ASS subtitles, so it can be large.
     */
    @Test
    void readsLargeCodecDataUpToALimitForAllTracks() throws IOException {
        byte[] large = data(6_000_000, 1);
        byte[] packed = element(ElementIds.CODEC_PRIVATE, deflate(new byte[ContentEncoding.MAX_FRAME_SIZE - 100]));
        byte[][] tracks = new byte[12][];
        Arrays.setAll(tracks, i -> track(i + 3, 17, "S_TEXT/ASS", compression(ZLIB, CODEC_PRIVATE, new byte[0]), packed));
        List<SubtitleTrackInfo> subtitles = open(track(1, 1, "V_AV1"), track(2, 17, "S_TEXT/ASS", element(ElementIds.CODEC_PRIVATE, large)), join(tracks)).getSubtitleTracks();

        assertArrayEquals(large, subtitles.get(0).codecPrivate());
        assertEquals(13, subtitles.size());
        assertTrue(subtitles.stream().mapToLong(track -> track.codecPrivate().length).sum() < 100_000_000);
    }

    /**
     * The delay has to be in the file two times, but some programs only write the one in the header of the codec.
     */
    @ParameterizedTest
    @CsvSource({"0, 6500000", "10000000, 10000000"})
    void findsTheDelayOfOpusInItsHeader(long codecDelay, long expectedDelay) throws IOException {
        byte[] header = ByteBuffer.allocate(19).put("OpusHead".getBytes(StandardCharsets.US_ASCII)).put(new byte[]{1, 2, 0x38, 0x01}).array();
        byte[] tracks = element(ElementIds.TRACKS, track(1, 1, "V_AV1"), track(2, 2, "A_OPUS", element(ElementIds.CODEC_PRIVATE, header), (codecDelay > 0) ? number(ElementIds.CODEC_DELAY, codecDelay) : new byte[0]));
        MatroskaDemuxer demuxer = new MatroskaDemuxer(new ArrayByteSource(file(tracks, cluster(0, simpleBlock(2, 0, true, new byte[]{(byte) 0xF8, 1})))));

        assertEquals(expectedDelay, demuxer.getAudioTrack().codecDelayNanos());
        assertEquals(80_000_000, demuxer.getAudioTrack().seekPreRollNanos());
        assertEquals(-expectedDelay, demuxer.readPacket().timestampNanos());
    }

    private static MatroskaDemuxer open(byte[]... tracks) throws IOException {
        return new MatroskaDemuxer(new ArrayByteSource(file(element(ElementIds.TRACKS, tracks), cluster(0))));
    }

    private static byte[] deflate(byte[] data) {
        Deflater deflater = new Deflater();
        deflater.setInput(data);
        deflater.finish();
        byte[] result = new byte[data.length + 100];
        int size = deflater.deflate(result);
        deflater.end();
        return Arrays.copyOf(result, size);
    }

}
