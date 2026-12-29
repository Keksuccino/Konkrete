package de.keksuccino.persephone.media.video.matroska;

import de.keksuccino.persephone.media.video.VideoFormatException;
import de.keksuccino.persephone.media.video.container.ArrayByteSource;
import de.keksuccino.persephone.media.video.container.ByteSource;
import de.keksuccino.persephone.media.video.container.DownloadSource;
import de.keksuccino.persephone.media.video.container.Packet;
import de.keksuccino.persephone.media.video.container.SparseSource;
import de.keksuccino.persephone.media.video.container.TrackType;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import static de.keksuccino.persephone.media.video.container.PacketAssertions.*;
import static de.keksuccino.persephone.media.video.matroska.MatroskaWriter.*;
import static org.junit.jupiter.api.Assertions.*;

@Timeout(20)
class MatroskaSubtitlesTest {

    private static final long NANOS_PER_MILLI = 1_000_000;
    private static final int CLUSTERS = 60;
    private static final int CLUSTER_MILLIS = 1000;
    private static final int TEXT_TRACK = 3;
    private static final int PGS_TRACK = 4;
    private static final int VIDEO_SIZE = 50_000;

    /** Starts and durations in milliseconds. Some of the subtitles overlap, start together or are visible for a long time. */
    private static final int[][] TEXTS = {{200, 500}, {200, 1500}, {3000, 1000}, {4000, 30_000}, {4100, 100}, {20_500, 2000}, {21_000, 200}, {21_000, 300}, {40_300, 900}, {58_000, 1000}};
    /** Starts and states of the display sets. The state is 0 for a set that needs the ones before it. */
    private static final int[][] IMAGES = {{500, 0x80}, {900, 0}, {1500, 0}, {5000, 0x80}, {5100, 0}, {5200, 0}, {30_000, 0}, {30_500, 0x40}, {30_600, 0}, {50_000, 0x80}, {51_000, 0}};

    @ParameterizedTest
    @EnumSource(names = {"BLOCKS", "BLOCKS_WITHOUT_DURATIONS"})
    void readsSubtitlesWithoutTheVideo(Cues cues) throws IOException {
        AtomicLong bytes = new AtomicLong();
        ArrayByteSource data = new ArrayByteSource(video(cues));
        MatroskaDemuxer demuxer = new MatroskaDemuxer(new ByteSource() {

            @Override
            public int read(long position, byte @NotNull [] target, int offset, int length) throws IOException {
                bytes.addAndGet(length);
                return data.read(position, target, offset, length);
            }

            @Override
            public long size() {
                return data.size();
            }

            @Override
            public void close() {
            }

        });
        demuxer.selectTracks(demuxer.getSubtitleTracks().get(0).track());
        List<String> expected = new ArrayList<>();
        for (int i = 0; i < TEXTS.length; i++) expected.add(describe(text(i)));
        bytes.set(0);
        assertEquals(expected, readAll(demuxer));
        assertTrue(bytes.get() < 20_000, bytes + " bytes");
        assertNull(demuxer.readPacket());
    }

    @ParameterizedTest
    @EnumSource
    void seeksToTheTextsThatAreStillVisible(Cues cues) throws IOException {
        MatroskaDemuxer demuxer = new MatroskaDemuxer(new ArrayByteSource(video(cues)));
        demuxer.selectTracks(demuxer.getSubtitleTracks().get(0).track());
        for (int time : new int[]{0, 200, 700, 1699, 1700, 3999, 4000, 10_000, 21_250, 22_600, 35_000, 58_999, 59_000, 100_000}) {
            assertEquals(time * NANOS_PER_MILLI, demuxer.seek(time * NANOS_PER_MILLI));
            List<String> expected = new ArrayList<>();
            for (int i = 0; i < TEXTS.length; i++) {
                // If the cues don't tell the durations, nobody knows about subtitles that started a long time ago
                boolean known = cues != Cues.BLOCKS_WITHOUT_DURATIONS || TEXTS[i][0] > time - 14_000;
                if (known && TEXTS[i][0] + TEXTS[i][1] > time) expected.add(describe(text(i)));
            }
            assertEquals(expected, readAll(demuxer), "seek to " + time);
        }
    }

    @ParameterizedTest
    @EnumSource
    void seeksToTheImageThatHasEverythingForTheVisibleOne(Cues cues) throws IOException {
        MatroskaDemuxer demuxer = new MatroskaDemuxer(new ArrayByteSource(video(cues)));
        demuxer.selectTracks(demuxer.getSubtitleTracks().get(1).track());
        for (int time : new int[]{0, 600, 1000, 4999, 5000, 5150, 9000, 30_100, 30_550, 30_700, 50_500, 60_000}) {
            demuxer.seek(time * NANOS_PER_MILLI);
            List<String> all = new ArrayList<>();
            int first = 0;
            for (int i = 0; i < IMAGES.length; i++) {
                all.add(describe(image(i)));
                if (IMAGES[i][0] <= time && IMAGES[i][1] != 0) first = i;
            }
            List<String> packets = readAll(demuxer);
            assertEquals(all.subList(all.size() - packets.size(), all.size()), packets, "seek to " + time);
            int start = all.size() - packets.size();
            if (cues.complete) {
                assertEquals(first, start, "seek to " + time);
            } else {
                assertTrue(start <= first || IMAGES[start][0] > time - 16_000, "seek to " + time + " starts with " + start);
            }
        }
    }

    /**
     * The cues are at the end, so they only help once everything is downloaded. Until then, the subtitles have to get searched in front of the time, and how far that goes depends on the size of the video.
     *
     * @param secondSize Bytes per second.
     * @param found If the search finds a sign that started 40 seconds before the time.
     */
    @ParameterizedTest
    @CsvSource({"200000, true", "500000, true", "3000000, false"})
    void findsSignsThatStayLong(int secondSize, boolean found) throws IOException {
        byte[] tracks = element(ElementIds.TRACKS, track(VIDEO, 1, "V_AV1"), track(TEXT_TRACK, SUBTITLES, "S_TEXT/UTF8"));
        byte[][] cues = new byte[120][];
        SparseSource source = new SparseSource();
        long firstCluster = seekHead(ElementIds.CUES, 0).length + tracks.length;
        long clusterSize = 0;
        for (int i = 0; i < cues.length; i++) {
            int duration = (i == 60) ? 50_000 : 1000;
            byte[] time = element(ElementIds.TIMESTAMP, new byte[]{(byte) (i * 1000 >> 16), (byte) (i * 1000 >> 8), (byte) (i * 1000)});
            byte[] content = join(time, element(ElementIds.BLOCK_GROUP, element(ElementIds.BLOCK, block(TEXT_TRACK, 0, 0, data(20, i))), element(ElementIds.BLOCK_DURATION, new byte[]{(byte) (duration >> 8), (byte) duration})), elementHead(ElementIds.SIMPLE_BLOCK, secondSize), block(VIDEO, 0, 0x80, new byte[0]));
            byte[] cluster = join(elementHead(ElementIds.CLUSTER, content.length - 4 + secondSize), content);
            clusterSize = cluster.length - 4 + secondSize;
            if (i == 0) source.add(join(header("matroska"), elementHead(ElementIds.SEGMENT, (1L << 56) - 1), seekHead(ElementIds.CUES, firstCluster + cues.length * clusterSize), tracks));
            source.add(cluster);
            source.addZeros(secondSize - 4);
            cues[i] = blockCue(i * 1000L, TEXT_TRACK, firstCluster + i * clusterSize, time.length, duration);
        }
        source.downloaded = source.size();
        source.add(element(ElementIds.CUES, cues));
        MatroskaDemuxer demuxer = new MatroskaDemuxer(source);
        demuxer.selectTracks(demuxer.getSubtitleTracks().get(0).track());

        demuxer.seek(100_500 * NANOS_PER_MILLI);
        assertTrue(source.bytesRead < 40_000_000, source.bytesRead + " bytes");
        List<Packet> packets = List.of(demuxer.readPacket(), demuxer.readPacket());
        assertPacket(packets.get(0), found ? "SUBTITLES 60000 50000 0 key" : "SUBTITLES 100000 1000 0 key", data(20, found ? 60 : 100));
        assertPacket(packets.get(1), found ? "SUBTITLES 100000 1000 0 key" : "SUBTITLES 101000 1000 0 key", data(20, found ? 100 : 101));

        source.downloaded = Long.MAX_VALUE;
        demuxer.seek(100_500 * NANOS_PER_MILLI);
        assertPacket(demuxer.readPacket(), "SUBTITLES 60000 50000 0 key", data(20, 60));
        assertPacket(demuxer.readPacket(), "SUBTITLES 100000 1000 0 key", data(20, 100));
    }

    @Test
    void subtitlesFollowTheKeyFrameIfTheVideoGetsReadToo() throws IOException {
        MatroskaDemuxer demuxer = new MatroskaDemuxer(new ArrayByteSource(video(Cues.BLOCKS)));
        demuxer.selectTracks(demuxer.getVideoTrack().track(), demuxer.getSubtitleTracks().get(0).track());
        // The key frame is at 21 s, and one text started 17 s before it
        assertEquals(21_000 * NANOS_PER_MILLI, demuxer.seek(21_999 * NANOS_PER_MILLI));
        List<String> packets = readAll(demuxer);
        assertEquals(CLUSTERS - 21, packets.stream().filter(packet -> packet.startsWith("VIDEO")).count());
        assertEquals(List.of(3, 5, 6, 7, 8, 9).stream().map(i -> describe(text(i))).toList(), packets.stream().filter(packet -> packet.startsWith("SUBTITLES")).toList());
    }

    /**
     * Other threads can abort a read that waits for the download, many times in a row. No subtitles may get lost or come twice because of that.
     */
    @ParameterizedTest
    @EnumSource
    void continuesAfterAbortedReads(Cues cues) throws IOException {
        byte[] file = video(cues);
        MatroskaDemuxer complete = new MatroskaDemuxer(new ArrayByteSource(file));
        for (int track = 0; track < 2; track++) {
            complete.selectTracks(complete.getSubtitleTracks().get(track).track());
            List<String> expected = readAll(complete);
            DownloadSource source = new DownloadSource(file);
            source.downloaded = 3 * VIDEO_SIZE;
            MatroskaDemuxer demuxer = new MatroskaDemuxer(source);
            demuxer.selectTracks(demuxer.getSubtitleTracks().get(track).track());
            List<String> packets = new ArrayList<>();
            while (true) {
                try {
                    Packet packet = demuxer.readPacket();
                    if (packet == null) break;
                    packets.add(describe(packet));
                } catch (VideoFormatException ex) {
                    throw ex;
                } catch (IOException ex) {
                    source.downloaded += 997;
                }
            }
            assertEquals(expected, packets);
        }
    }

    private static Packet text(int index) {
        return subtitles(TEXTS[index][0], TEXTS[index][1], data(20 + index, index));
    }

    private static Packet image(int index) {
        return subtitles(IMAGES[index][0], 0, imageData(index));
    }

    private static Packet subtitles(int time, int duration, byte[] data) {
        return new Packet(TrackType.SUBTITLES, time * NANOS_PER_MILLI, duration * NANOS_PER_MILLI, 0, true, data, 0, data.length);
    }

    private static byte[] imageData(int index) {
        byte[] data = data(40, index);
        data[0] = 0x16;
        data[10] = (byte) IMAGES[index][1];
        return data;
    }

    /**
     * One key frame and one cluster per second, with a text and an image track.
     */
    private static byte[] video(Cues cues) {
        byte[] tracks = element(ElementIds.TRACKS, track(VIDEO, 1, "V_AV1"), track(TEXT_TRACK, SUBTITLES, "S_TEXT/UTF8"), track(PGS_TRACK, SUBTITLES, "S_HDMV/PGS"));
        long position = seekHead(ElementIds.CUES, 0).length + tracks.length;
        List<byte[]> segment = new ArrayList<>(List.of(new byte[0], tracks));
        List<byte[]> cuePoints = new ArrayList<>();
        for (int i = 0; i < CLUSTERS; i++) {
            int clusterTime = i * CLUSTER_MILLIS;
            byte[] content = join(number(ElementIds.TIMESTAMP, clusterTime), simpleBlock(VIDEO, 0, true, data(VIDEO_SIZE, i)));
            cuePoints.add(cue(clusterTime, VIDEO, position));
            for (int k = 0; k < TEXTS.length; k++) {
                if (TEXTS[k][0] / CLUSTER_MILLIS != i) continue;
                cues.add(cuePoints, TEXTS[k][0], TEXT_TRACK, position, content.length, TEXTS[k][1]);
                content = join(content, blockGroup(TEXT_TRACK, TEXTS[k][0] - clusterTime, TEXTS[k][1], data(20 + k, k)));
            }
            for (int k = 0; k < IMAGES.length; k++) {
                if (IMAGES[k][0] / CLUSTER_MILLIS != i) continue;
                cues.add(cuePoints, IMAGES[k][0], PGS_TRACK, position, content.length, 0);
                content = join(content, simpleBlock(PGS_TRACK, IMAGES[k][0] - clusterTime, true, imageData(k)));
            }
            byte[] cluster = element(ElementIds.CLUSTER, content);
            segment.add(cluster);
            position += cluster.length;
        }
        segment.set(0, seekHead(ElementIds.CUES, position));
        segment.add(element(ElementIds.CUES, cuePoints.toArray(byte[][]::new)));
        return file(segment.toArray(byte[][]::new));
    }

    private enum Cues {

        BLOCKS(true),
        BLOCKS_WITHOUT_DURATIONS(false),
        ONLY_CLUSTERS(false),
        WRONG_POSITIONS(false),
        NONE(false);

        /** If the cues tell everything about the subtitles. */
        private final boolean complete;

        Cues(boolean complete) {
            this.complete = complete;
        }

        private void add(List<byte[]> cues, int time, int track, long cluster, int relativePosition, int duration) {
            switch (this) {
                // In the wrong order, like some programs do it for subtitles that start together
                case BLOCKS -> cues.add(0, blockCue(time, track, cluster, relativePosition, duration));
                case BLOCKS_WITHOUT_DURATIONS -> cues.add(blockCue(time, track, cluster, relativePosition, 0));
                case ONLY_CLUSTERS -> cues.add(cue(time, track, cluster));
                // The first ones are right
                case WRONG_POSITIONS -> cues.add(blockCue(time, track, cluster, relativePosition + ((time > 4000) ? 3 : 0), duration));
                case NONE -> {}
            }
        }

    }

}
