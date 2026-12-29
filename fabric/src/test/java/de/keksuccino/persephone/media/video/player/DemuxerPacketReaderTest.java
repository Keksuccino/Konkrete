package de.keksuccino.persephone.media.video.player;

import de.keksuccino.persephone.media.video.VideoCodec;
import de.keksuccino.persephone.media.video.container.ArrayByteSource;
import de.keksuccino.persephone.media.video.container.TrackType;
import de.keksuccino.persephone.media.video.matroska.MatroskaDemuxer;
import de.keksuccino.persephone.media.video.matroska.MatroskaWriter;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Hidden frames must not end the picture before them.
 */
class DemuxerPacketReaderTest {

    private static final byte VP8_SHOWN = 0x11;
    private static final byte VP8_HIDDEN = 0x01;
    private static final byte VP9_SHOWN = (byte) 0x86;
    private static final byte VP9_HIDDEN = (byte) 0x84;
    private static final byte VP9_EXISTING = (byte) 0x88;

    @Test
    void hiddenPacketsGetTheTimeOfTheNextVisibleOne() throws IOException {
        byte[][] packets = {{VP8_SHOWN}, {VP8_HIDDEN}, {VP8_SHOWN}, {VP8_HIDDEN}, {VP8_HIDDEN}, {VP8_SHOWN}, {VP8_HIDDEN}};
        int[] times = {0, 1, 40, 41, 42, 80, 81};
        // Nothing needs the last one, and it would look like the last picture
        assertEquals(List.of(0L, 40L, 40L, 80L, 80L, 80L), readTimes(VideoCodec.VP8, packets, times));
    }

    @Test
    void onlyPacketsWithoutAnyVisibleFrameAreHidden() throws IOException {
        // The last byte of a packet with several frames has the marker of an index, so the hidden frame at its start doesn't matter
        byte[][] packets = {{VP9_SHOWN, 0}, {VP9_HIDDEN, 0}, {VP9_EXISTING, 0}, {VP9_HIDDEN, (byte) 0xC1}, {VP9_SHOWN, 0}};
        int[] times = {0, 1, 40, 80, 120};
        assertEquals(List.of(0L, 40L, 40L, 80L, 120L), readTimes(VideoCodec.VP9, packets, times));
        assertEquals(List.of(0L, 1L, 40L, 80L, 120L), readTimes(VideoCodec.AV1, packets, times));
    }

    @Test
    void seekingForgetsWaitingPackets() throws IOException {
        byte[][] packets = {{VP8_SHOWN, 0}, {VP8_HIDDEN, 1}, {VP8_SHOWN, 2}, {VP8_SHOWN, 3}};
        DemuxerPacketReader reader = open(VideoCodec.VP8, packets, new int[]{0, 1, 40, 80});
        reader.read();
        reader.read();
        reader.seek(0L);
        for (int i = 0; i < packets.length; i++) assertEquals(i, reader.read().data()[1]);
    }

    private static List<Long> readTimes(VideoCodec codec, byte[][] packets, int[] times) throws IOException {
        DemuxerPacketReader reader = open(codec, packets, times);
        List<Long> result = new ArrayList<>();
        for (MediaPacket packet = reader.read(); packet != null; packet = reader.read()) result.add(packet.timestamp() / 1000L);
        return result;
    }

    @NotNull
    private static DemuxerPacketReader open(VideoCodec codec, byte[][] packets, int[] times) throws IOException {
        byte[] file = MatroskaWriter.videoFile(codec, Arrays.asList(packets), i -> times[i], 40, i -> i == 0, 2);
        return new DemuxerPacketReader(new MatroskaDemuxer(new ArrayByteSource(file)), TrackType.VIDEO);
    }

}
