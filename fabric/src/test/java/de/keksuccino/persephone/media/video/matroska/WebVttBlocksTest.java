package de.keksuccino.persephone.media.video.matroska;

import de.keksuccino.persephone.media.subtitle.SubtitleFormat;
import de.keksuccino.persephone.media.subtitle.vtt.file.VttPacket;
import de.keksuccino.persephone.media.video.container.ArrayByteSource;
import de.keksuccino.persephone.media.video.container.Packet;
import de.keksuccino.persephone.media.video.container.SubtitleTrackInfo;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import static de.keksuccino.persephone.media.video.matroska.MatroskaWriter.*;
import static org.junit.jupiter.api.Assertions.*;

class WebVttBlocksTest {

    private static final int SUBTITLES = 3;
    private static final int SUBTITLE_TYPE = 17;
    /** The file doesn't start at 0, so the times of the packets are different from the ones in the file. */
    private static final int FILE_START = 5000;

    private static byte[] bytes(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }

    private static MatroskaDemuxer open(String codecId, byte[]... blocks) throws IOException {
        byte[] tracks = element(ElementIds.TRACKS, track(1, 1, "V_AV1"), track(SUBTITLES, SUBTITLE_TYPE, codecId, element(ElementIds.CODEC_PRIVATE, bytes("WEBVTT"))));
        return new MatroskaDemuxer(new ArrayByteSource(file(tracks, cluster(FILE_START, simpleBlock(1, 0, true, data(10, 1)), join(blocks)))));
    }

    /**
     * Starts one second after the video and has two seconds.
     */
    private static byte[] group(String text, byte[]... more) {
        return element(ElementIds.BLOCK_GROUP, element(ElementIds.BLOCK, block(SUBTITLES, 1000, 0, bytes(text))), join(more), number(ElementIds.BLOCK_DURATION, 2000));
    }

    private static byte[] addition(String text, byte[]... more) {
        return element(ElementIds.BLOCK_MORE, element(ElementIds.BLOCK_ADDITIONAL, bytes(text)), join(more));
    }

    private static String packet(String id, long clock, String settings, String text) {
        return new String(VttPacket.create(id, clock, 2000L, settings, bytes(text), 0, bytes(text).length), StandardCharsets.UTF_8);
    }

    private static List<String> read(MatroskaDemuxer demuxer) throws IOException {
        SubtitleTrackInfo track = demuxer.getSubtitleTracks().get(0);
        assertEquals(SubtitleFormat.WEBVTT, track.format());
        assertArrayEquals(bytes("WEBVTT"), track.codecPrivate());
        demuxer.selectTracks(track.track());
        List<String> packets = new ArrayList<>();
        for (Packet packet = demuxer.readPacket(); packet != null; packet = demuxer.readPacket()) {
            assertEquals(1_000_000_000L, packet.timestampNanos());
            assertEquals(2_000_000_000L, packet.durationNanos());
            packets.add(new String(packet.data(), packet.offset(), packet.size(), StandardCharsets.UTF_8));
        }
        demuxer.close();
        return packets;
    }

    @Test
    void readsTheOfficialWay() throws IOException {
        byte[] complete = group("Hello\nWorld", element(ElementIds.BLOCK_ADDITIONS, addition("line:0 align:left\nintro\nNOTE x")));
        byte[] onlyId = group("a", element(ElementIds.BLOCK_ADDITIONS, addition("\nintro")));
        byte[] nothing = group("b");
        // Only the number 1 belongs to the codec, and it's the default
        byte[] others = group("c", element(ElementIds.BLOCK_ADDITIONS, addition("x\nx", number(ElementIds.BLOCK_ADD_ID, 4)), addition("size:50%", number(ElementIds.BLOCK_ADD_ID, 1))));
        assertEquals(List.of(packet("intro", 0L, "line:0 align:left", "Hello\nWorld"), packet("intro", 0L, "", "a"), packet("", 0L, "", "b"), packet("", 0L, "size:50%", "c")), read(open("S_TEXT/WEBVTT", complete, onlyId, nothing, others)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"D_WEBVTT/SUBTITLES", "D_WEBVTT/CAPTIONS"})
    void readsTheOldWay(String codecId) throws IOException {
        byte[] complete = group("intro\nline:0 align:left\nHello\nWorld");
        assertEquals(List.of(packet("intro", FILE_START + 1000L, "line:0 align:left", "Hello\nWorld"), packet("", FILE_START + 1000L, "", "x"), packet("y", FILE_START + 1000L, "", "")), read(open(codecId, complete, group("\n\nx"), group("y"))));
    }

    @Test
    void otherKindsAreNoSubtitles() throws IOException {
        for (String codecId : new String[] {"D_WEBVTT/METADATA", "D_WEBVTT/DESCRIPTIONS"}) assertTrue(open(codecId, group("x")).getSubtitleTracks().isEmpty(), codecId);
    }

    @Test
    void brokenAdditionsOnlyLoseTheirSettings() throws IOException {
        byte[] empty = group("a", element(ElementIds.BLOCK_ADDITIONS));
        byte[] unknown = group("b", element(ElementIds.BLOCK_ADDITIONS, element(ElementIds.BLOCK_MORE), data(5, 1)));
        assertEquals(List.of(packet("", 0L, "", "a"), packet("", 0L, "", "b")), read(open("S_TEXT/WEBVTT", empty, unknown)));
    }

}
