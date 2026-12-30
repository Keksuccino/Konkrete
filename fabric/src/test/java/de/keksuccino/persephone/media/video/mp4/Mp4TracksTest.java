package de.keksuccino.persephone.media.video.mp4;

import de.keksuccino.persephone.media.video.AudioCodec;
import de.keksuccino.persephone.media.video.VideoCodec;
import de.keksuccino.persephone.media.video.VideoFormatException;
import de.keksuccino.persephone.media.video.VideoFormatException.Problem;
import de.keksuccino.persephone.media.video.container.ArrayByteSource;
import de.keksuccino.persephone.media.video.container.AudioTrackInfo;
import de.keksuccino.persephone.media.video.container.ChromaPosition;
import de.keksuccino.persephone.media.video.container.ColorInfo;
import de.keksuccino.persephone.media.video.container.HdrMetadata;
import de.keksuccino.persephone.media.video.container.SubtitleTrackInfo;
import de.keksuccino.persephone.media.video.container.TrackFlag;
import de.keksuccino.persephone.media.video.container.TrackInfo;
import de.keksuccino.persephone.media.video.container.TrackType;
import de.keksuccino.persephone.media.video.container.VideoTrackInfo;
import de.keksuccino.persephone.media.video.mp4.Mp4Writer.Layout;
import de.keksuccino.persephone.media.video.vorbis.VorbisSample;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;

import static de.keksuccino.persephone.media.video.container.PacketAssertions.*;
import static de.keksuccino.persephone.media.video.mp4.Mp4Writer.*;
import static org.junit.jupiter.api.Assertions.*;

@Timeout(20)
class Mp4TracksTest {

    private static final int DISABLED = 0;
    private static final int ENABLED = 1;

    @Test
    void listsAllTracksWithWhatTheFileSaysAboutThem() throws IOException {
        byte[] chapters = box("tref", box("chap", ints(6)));
        Mp4Demuxer demuxer = open(
                track(1, "vide", videoEntry("av01")).info(ENABLED, "und", "GPAC ISO Video Handler").trackBoxes(chapters),
                track(2, "soun", opusEntry(2, 0)).info(ENABLED, "ger", "SoundHandler").trackBoxes(box("udta", box("name", text("Größe ♪")))),
                track(3, "soun", opusEntry(1, 0)).info(DISABLED, "eng", "Director's commentary").mediaBoxes(fullBox("elng", 0, 0, text("pt-BR\0"))).trackBoxes(box("udta", role("commentary"))),
                track(4, "soun", opusEntry(6, 0)).info(ENABLED, "und", "mp4-muxer-hdlr").trackBoxes(box("udta", role("description"))),
                track(5, "sbtl", box("tx3g", new byte[30])).info(ENABLED, "fre", "").trackBoxes(box("udta", role("forced-subtitle"), role("caption"))),
                track(6, "text", box("text", new byte[30])),
                track(7, "hint", box("rtp ", new byte[30])));

        List<TrackInfo> tracks = demuxer.getTracks();
        assertEquals(List.of(1L, 2L, 3L, 4L, 5L), tracks.stream().map(TrackInfo::number).toList());
        assertEquals(new TrackInfo(1, TrackType.VIDEO, "AV1", null, null, Set.of(TrackFlag.DEFAULT), null), tracks.get(0));
        assertEquals(new TrackInfo(2, TrackType.AUDIO, "Opus", "de", "Größe ♪", Set.of(TrackFlag.DEFAULT), null), tracks.get(1));
        assertEquals(new TrackInfo(3, TrackType.AUDIO, "Opus", "pt-BR", "Director's commentary", Set.of(TrackFlag.DISABLED, TrackFlag.COMMENTARY), null), tracks.get(2));
        // Surround sound is fine
        assertNull(tracks.get(3).problem());
        assertEquals(Set.of(TrackFlag.DEFAULT, TrackFlag.VISUAL_IMPAIRED), tracks.get(3).flags());
        // That's the name of the program
        assertNull(tracks.get(3).name());
        assertNull(tracks.get(4).problem());
        assertEquals("fr", tracks.get(4).language());
        assertEquals(Set.of(TrackFlag.DEFAULT, TrackFlag.FORCED, TrackFlag.HEARING_IMPAIRED), tracks.get(4).flags());
        assertEquals(tracks.subList(1, 4), demuxer.getAudioTracks().stream().map(AudioTrackInfo::track).toList());
        assertEquals(tracks.get(1), demuxer.getAudioTrack().track());
        assertEquals(tracks.subList(4, 5), demuxer.getSubtitleTracks().stream().map(SubtitleTrackInfo::track).toList());
    }

    /**
     * In QuickTime files, the languages are numbers. Written as letters with 5 bits each, they start with zeros, which are the character in front of "a".
     */
    @ParameterizedTest
    @CsvSource({"``b, de", "``s, zh-Hant", "`d`, cy", "`dj, jv", "``v, th", "```,", "`dk,", "`__,", "und,"})
    void readsTheLanguagesOfQuickTimeFiles(String code, String language) throws IOException {
        assertEquals(language, open(track(1, "vide", videoEntry("av01")).info(ENABLED, code, "")).getTracks().get(0).language());
    }

    private static byte[] role(String role) {
        return fullBox("kind", 0, 0, text("urn:mpeg:dash:role:2011\0" + role + "\0"));
    }

    @Test
    void theTypeOfATrackCanComeBehindItsCodec() throws IOException {
        byte[] file = file(Layout.HEADER_FIRST, track(1, "vide", videoEntry("av01")));
        String text = new String(file, StandardCharsets.ISO_8859_1);
        int handler = text.indexOf("hdlr") - 4;
        int information = text.indexOf("minf") - 4;
        int end = information + ByteBuffer.wrap(file).getInt(information);
        byte[] swapped = join(Arrays.copyOf(file, handler), Arrays.copyOfRange(file, information, end), Arrays.copyOfRange(file, handler, information), Arrays.copyOfRange(file, end, file.length));
        assertPacket(new Mp4Demuxer(new ArrayByteSource(swapped)).readPacket(), "VIDEO 0 20 0 key", packet(1));
    }

    @Test
    void readsOnlyTheSelectedTracks() throws IOException {
        byte[] file = file(Layout.HEADER_FIRST, track(1, "vide", videoEntry("av01")), track(2, "soun", opusEntry(2, 0)), track(3, "soun", opusEntry(2, 0)));
        Mp4Demuxer demuxer = new Mp4Demuxer(new ArrayByteSource(file));
        List<TrackInfo> tracks = demuxer.getTracks();
        assertPacket(demuxer.readPacket(), "VIDEO 0 20 0 key", packet(1));
        assertPacket(demuxer.readPacket(), "AUDIO 0 20 0 key", packet(2));
        assertNull(demuxer.readPacket());
        // Tracks of another demuxer for the same file work too
        demuxer.selectTracks(new Mp4Demuxer(new ArrayByteSource(file)).getTracks().get(2));
        assertPacket(demuxer.readPacket(), "AUDIO 0 20 0 key", packet(3));
        assertNull(demuxer.readPacket());
        demuxer.selectTracks(tracks.get(2), tracks.get(0));
        assertPacket(demuxer.readPacket(), "VIDEO 0 20 0 key", packet(1));
        assertPacket(demuxer.readPacket(), "AUDIO 0 20 0 key", packet(3));
        demuxer.selectTracks();
        assertNull(demuxer.readPacket());

        assertThrows(IllegalArgumentException.class, () -> demuxer.selectTracks(tracks.get(1), tracks.get(2)));
        assertThrows(IllegalArgumentException.class, () -> demuxer.selectTracks(new TrackInfo(9, TrackType.AUDIO, "Opus", null, null, Set.of(), null)));
    }

    @ParameterizedTest
    @CsvSource({"avc1, H.264", "hvc1, H.265", "ap4h, ProRes", "abcd, abcd"})
    void namesTheCodecOfVideosThatCannotGetPlayed(String type, String name) {
        assertProblem(Problem.VIDEO_CODEC, name, track(1, "vide", videoEntry(type)));
    }

    @Test
    void namesTheCodecInsideOfElementaryStreams() throws IOException {
        assertProblem(Problem.VIDEO_CODEC, "MPEG-4", track(1, "vide", videoEntry("mp4v", elementaryStream(0x20, data(5, 1)))));
        assertProblem(Problem.ENCRYPTED, null, track(1, "vide", videoEntry("encv")));
        for (List<Object> codec : List.<List<Object>>of(List.of(0x40, "AAC"), List.of(0xA6, "E-AC-3"))) {
            Mp4Demuxer demuxer = open(track(1, "vide", videoEntry("av01")), track(2, "soun", audioEntry("mp4a", 2, 44100, elementaryStream((int) codec.get(0), data(2, 1)))));
            assertNull(demuxer.getAudioTrack());
            assertEquals(Problem.AUDIO_CODEC, demuxer.getAudioProblem().getProblem());
            assertArrayEquals(new Object[]{codec.get(1)}, demuxer.getAudioProblem().getDetails());
            // The video still plays
            assertPacket(demuxer.readPacket(), "VIDEO 0 20 0 key", packet(1));
            assertNull(demuxer.readPacket());
        }
    }

    @Test
    void prefersTracksThatCanGetPlayed() throws IOException {
        Mp4Demuxer demuxer = open(track(1, "vide", videoEntry("avc1")), track(2, "vide", videoEntry("av01")).info(DISABLED, "und", ""), track(3, "vide", videoEntry("vp09")), track(4, "vide", videoEntry("av01")).trackBoxes(box("tref", box("thmb", ints(3)))));
        assertEquals(3, demuxer.getVideoTrack().track().number());
        // Preview pictures aren't a video
        assertEquals(3, demuxer.getTracks().size());
    }

    @Test
    void readsTheSetupOfAllVideoCodecs() throws IOException {
        VideoTrackInfo av1 = open(track(1, "vide", videoEntry("av01", box("av1C", data(12, 1)), fullColors(9, 16, 9, 0x80)))).getVideoTrack();
        assertEquals(List.of(VideoCodec.AV1, WIDTH, HEIGHT, 20_000_000L), List.of(av1.codec(), av1.width(), av1.height(), av1.frameDurationNanos()));
        assertArrayEquals(data(12, 1), av1.codecPrivate());
        assertEquals(new ColorInfo(9, 16, 9, 2, 0, ChromaPosition.UNSPECIFIED, HdrMetadata.UNKNOWN), av1.colorInfo());

        // Profile 2, level 3.1, 10 bits, 4:2:0, full range
        byte[] vpxBox = fullBox("vpcC", 1, 0, new byte[]{2, 31, (byte) 0xA3, 9, 18, 9}, shorts(0));
        VideoTrackInfo vp9 = open(track(1, "vide", videoEntry("vp09", vpxBox))).getVideoTrack();
        assertEquals(VideoCodec.VP9, vp9.codec());
        assertArrayEquals(HexFormat.of().parseHex("01010202011f03010a040101"), vp9.codecPrivate());
        assertEquals(new ColorInfo(9, 18, 9, 2, 10, ChromaPosition.UNSPECIFIED, HdrMetadata.UNKNOWN), vp9.colorInfo());
        // The colors of the container count more, no matter which box comes first
        for (byte[][] boxes : new byte[][][]{{vpxBox, fullColors(1, 1, 1, 0)}, {fullColors(1, 1, 1, 0), vpxBox}}) {
            ColorInfo colors = open(track(1, "vide", videoEntry("vp09", boxes))).getVideoTrack().colorInfo();
            assertEquals(List.of(1, 1, 1, 1), List.of(colors.primaries(), colors.transferCharacteristics(), colors.matrixCoefficients(), colors.range()));
        }

        VideoTrackInfo vp8 = open(track(1, "vide", videoEntry("vp08", box("colr", text("nclc"), shorts(6, 1, 6))))).getVideoTrack();
        assertEquals(VideoCodec.VP8, vp8.codec());
        assertEquals(new ColorInfo(6, 1, 6, 0, 0, ChromaPosition.UNSPECIFIED, HdrMetadata.UNKNOWN), vp8.colorInfo());
        assertEquals(0, vp8.codecPrivate().length);
    }

    /**
     * There are two kinds of boxes for the brightness of HDR videos, and they can come before or behind the colors.
     */
    @Test
    void readsTheBrightnessOfHdrVideos() throws IOException {
        byte[] colorPositions = data(16, 1);
        byte[][] boxes = {box("mdcv", colorPositions, ints(10_000_000, 50)), fullColors(9, 16, 9, 0), box("clli", shorts(800, 200))};
        byte[][] vpxBoxes = {fullBox("SmDm", 0, 0, colorPositions, ints(1000 * 256, 100)), fullColors(9, 16, 9, 0), fullBox("CoLL", 0, 0, shorts(800, 200))};
        for (byte[][] content : new byte[][][]{boxes, vpxBoxes}) {
            ColorInfo colors = open(track(1, "vide", videoEntry("av01", content))).getVideoTrack().colorInfo();
            assertEquals(new ColorInfo(9, 16, 9, 1, 0, ChromaPosition.UNSPECIFIED, new HdrMetadata(1000.0F, 800.0F)), colors);
        }
    }

    /**
     * Some programs write a wrong duration into the header of the track.
     */
    @ParameterizedTest
    @ValueSource(ints = {0, -1, 1, 1_000_000})
    void theFrameRateOnlyDependsOnTheFrames(int duration) throws IOException {
        Mp4Track track = track(1, "vide", videoEntry("av01"));
        for (int i = 0; i < 9; i++) track.add(packet(1), 40);
        byte[] file = file(Layout.HEADER_FIRST, track);
        // Behind the type, the version, two dates and the time scale
        ByteBuffer.wrap(file).putInt(new String(file, StandardCharsets.ISO_8859_1).indexOf("mdhd") + 20, duration);
        assertEquals(38_000_000, new Mp4Demuxer(new ArrayByteSource(file)).getVideoTrack().frameDurationNanos());
    }

    private static byte[] fullColors(int primaries, int transferCharacteristics, int matrixCoefficients, int range) {
        return box("colr", text("nclx"), shorts(primaries, transferCharacteristics, matrixCoefficients), new byte[]{(byte) range});
    }

    @ParameterizedTest
    @CsvSource({
            // Shape of the pixels, size in the track header, display width
            "0, 0, 0, 0, 64", "4, 3, 0, 0, 85", "1, 1, 0, 0, 64", "0, 0, 128, 36, 128", "0, 0, 32, 36, 32", "0, 0, 0, 36, 64", "0, 5, 64, 36, 64",
            // The track header normally already contains the shape of the pixels
            "4, 3, 85, 36, 85", "1000000, 1, 0, 0, 65536"})
    void findsTheSizeForShowingTheVideo(int pixelWidth, int pixelHeight, int shownWidth, int shownHeight, int displayWidth) throws IOException {
        VideoTrackInfo track = open(track(1, "vide", videoEntry("av01", box("pasp", ints(pixelWidth, pixelHeight)))).shownSize(shownWidth, shownHeight)).getVideoTrack();
        assertEquals(List.of(displayWidth, HEIGHT), List.of(track.displayWidth(), track.displayHeight()));
    }

    @Test
    void turnsTheSetupOfOpusIntoItsHeader() throws IOException {
        byte[] setup = join(new byte[]{0, 2}, shorts(312), ints(44100), shorts(-256), new byte[1]);
        AudioTrackInfo track = open(track(1, "vide", videoEntry("av01")), track(2, "soun", audioEntry("Opus", 2, OPUS_RATE, box("dOps", setup)))).getAudioTrack();
        assertEquals(AudioCodec.OPUS, track.codec());
        // Version, channels, pre-skip, sample rate, gain and the kind of the channel mapping, with the lowest byte first
        assertArrayEquals(join(text("OpusHead"), HexFormat.of().parseHex("0102380144ac000000ff00")), track.codecPrivate());
        assertEquals(List.of(2, 6_500_000L, 80_000_000L), List.of(track.channels(), track.codecDelayNanos(), track.seekPreRollNanos()));
    }

    /**
     * The headers of Vorbis are stored in two ways, and QuickTime files have more fields and boxes around them.
     */
    @ParameterizedTest
    @ValueSource(strings = {"lacing", "sizes", "version 1", "version 2", "no outer descriptor"})
    void findsTheHeadersOfVorbis(String variant) throws IOException {
        byte[] expected = VorbisSample.codecPrivate();
        byte[] stream = elementaryStream(CodecSetup.VORBIS_OBJECT_TYPE, variant.equals("sizes") ? withSizes(expected) : expected);
        byte[] entry = audioEntry("mp4a", 2, OPUS_RATE, switch (variant) {
            case "version 1" -> join(new byte[16], box("wave", box("frma", text("mp4a")), stream, ints(8, 0)));
            case "version 2" -> join(new byte[36], stream);
            // The box is the version, the tag, 4 bytes for the size, and 3 bytes with a number and flags
            case "no outer descriptor" -> fullBox("esds", 0, 0, Arrays.copyOfRange(stream, 20, stream.length));
            default -> stream;
        });
        // The version comes behind the header of the box and the 8 bytes that all entries have
        if (variant.startsWith("version")) entry[17] = (byte) (variant.charAt(variant.length() - 1) - '0');
        AudioTrackInfo track = open(track(1, "vide", videoEntry("av01")), track(2, "soun", entry)).getAudioTrack();
        assertEquals(AudioCodec.VORBIS, track.codec());
        assertArrayEquals(expected, track.codecPrivate());
    }

    /**
     * The number of channels in the sample entry is allowed to be wrong.
     */
    @Test
    void readsTheChannelsOutOfTheHeadersOfVorbis() throws IOException {
        byte[] headers = VorbisSample.codecPrivate();
        AudioTrackInfo track = open(track(1, "vide", videoEntry("av01")), track(2, "soun", vorbisEntry(6, headers))).getAudioTrack();
        assertEquals(2, track.channels());
        // Behind the type, "vorbis" and the version
        headers[new String(headers, StandardCharsets.ISO_8859_1).indexOf("vorbis") + 10] = 6;
        assertEquals(6, open(track(1, "vide", videoEntry("av01")), track(2, "soun", vorbisEntry(2, headers))).getAudioTrack().channels());
    }

    private static byte[] vorbisEntry(int channels, byte[] headers) {
        return audioEntry("mp4a", channels, OPUS_RATE, elementaryStream(CodecSetup.VORBIS_OBJECT_TYPE, headers));
    }

    /**
     * Turns the sizes at the start into one in front of every header.
     */
    private static byte[] withSizes(byte[] lacedHeaders) {
        int position = 1;
        int[] sizes = new int[3];
        for (int i = 0; i < 2; i++) {
            while (lacedHeaders[position] == -1) {
                sizes[i] += 255;
                position++;
            }
            sizes[i] += lacedHeaders[position++] & 0xFF;
        }
        sizes[2] = lacedHeaders.length - position - sizes[0] - sizes[1];
        byte[] result = NOTHING;
        for (int size : sizes) {
            result = join(result, shorts(size), Arrays.copyOfRange(lacedHeaders, position, position + size));
            position += size;
        }
        return result;
    }

    private static void assertProblem(Problem problem, String detail, Mp4Track track) {
        VideoFormatException exception = assertThrows(VideoFormatException.class, () -> open(track));
        assertEquals(problem, exception.getProblem());
        if (detail != null) assertArrayEquals(new Object[]{detail}, exception.getDetails());
    }

    /**
     * A track with a single packet.
     */
    private static Mp4Track track(int number, String handler, byte[]... sampleEntries) {
        return new Mp4Track(number, handler, TIME_SCALE, sampleEntries).add(packet(number), 20);
    }

    private static byte[] packet(int track) {
        return opusPacket(25, track);
    }

    private static Mp4Demuxer open(Mp4Track... tracks) throws IOException {
        return new Mp4Demuxer(new ArrayByteSource(file(Layout.HEADER_FIRST, tracks)));
    }

}
