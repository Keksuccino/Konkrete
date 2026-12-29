package de.keksuccino.persephone.media.video.matroska;

import de.keksuccino.persephone.media.video.container.ArrayByteSource;
import de.keksuccino.persephone.media.video.container.Attachment;
import de.keksuccino.persephone.media.video.container.ByteSource;
import de.keksuccino.persephone.media.video.container.DownloadSource;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import static de.keksuccino.persephone.media.video.container.PacketAssertions.*;
import static de.keksuccino.persephone.media.video.matroska.MatroskaWriter.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Where programs put things in files, apart from the tracks and blocks.
 */
@Timeout(20)
class MatroskaLayoutTest {

    private static final long NANOS_PER_MILLI = 1_000_000;

    /**
     * The duration of a file that starts late can include the time before its start or not, so only a small difference doesn't matter.
     */
    @ParameterizedTest
    @CsvSource({"0, 90", "700, 90", "3600000, -1"})
    void videosStartAtZeroNoMatterWhatTheFileSays(int start, int headerDuration) throws IOException {
        byte[] first = cluster(start, simpleBlock(VIDEO, 0, true, data(5, 1)), simpleBlock(AUDIO, 20, true, data(5, 2)));
        byte[] second = cluster(start + 50, simpleBlock(VIDEO, 0, true, data(5, 3)), simpleBlock(VIDEO, 20, false, data(5, 4)));
        MatroskaDemuxer demuxer = open(info(90), tracks(), first, second);

        assertEquals(start * NANOS_PER_MILLI, demuxer.getStartOffsetNanos());
        assertPacket(demuxer.readPacket(), "VIDEO 0 0 0 key", data(5, 1));
        assertPacket(demuxer.readPacket(), "AUDIO 20 0 0 key", data(5, 2));
        assertEquals(50 * NANOS_PER_MILLI, demuxer.findKeyFrame(60 * NANOS_PER_MILLI));
        assertEquals(50 * NANOS_PER_MILLI, demuxer.seek(60 * NANOS_PER_MILLI));
        assertEquals((headerDuration < 0) ? -1 : headerDuration * NANOS_PER_MILLI, demuxer.getDurationNanos());
        assertEquals(90 * NANOS_PER_MILLI, demuxer.findDurationNanos());
    }

    /**
     * Editors write a second SeekHead if the space for the first one is too small. It can be the only one that knows where the tracks and cues are.
     */
    @Test
    void followsTheSecondSeekHead() throws IOException {
        byte[] cluster = cluster(0, simpleBlock(VIDEO, 0, true, data(50, 1)));
        int firstSize = seekHead(ElementIds.SEEK_HEAD, 0).length;
        long secondPosition = firstSize + cluster.length;
        long tracksPosition = secondPosition + seekHead(ElementIds.TRACKS, 0).length + 1000;
        byte[] gap = element(ElementIds.VOID, new byte[1000 - 6]);
        MatroskaDemuxer demuxer = open(seekHead(ElementIds.SEEK_HEAD, secondPosition), cluster, seekHead(ElementIds.TRACKS, tracksPosition), gap, tracks());

        assertPacket(demuxer.readPacket(), "VIDEO 0 0 0 key", data(50, 1));
        assertNull(demuxer.readPacket());
    }

    /**
     * Files with other timestamp scales have more exact times. Everything has to use the same scale.
     */
    @ParameterizedTest
    @ValueSource(ints = {1000, 20_833, 100_000_000})
    void understandsAllTimestampScales(int scale) throws IOException {
        byte[] info = element(ElementIds.INFO, number(ElementIds.TIMESTAMP_SCALE, scale), decimal(ElementIds.DURATION, 5000));
        byte[] group = blockGroup(VIDEO, 40, 3, data(5, 2));
        MatroskaDemuxer demuxer = open(info, tracks(), cluster(0, simpleBlock(VIDEO, 0, true, data(5, 1))), cluster(1000, group));

        demuxer.readPacket();
        assertEquals(1040L * scale, demuxer.readPacket().timestampNanos());
        assertEquals(1040L * scale, demuxer.seek(1041L * scale));
        assertEquals(3L * scale, demuxer.readPacket().durationNanos());
        assertEquals(0, demuxer.seek(1040L * scale - 1));
        assertEquals(5000L * scale, demuxer.getDurationNanos());
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void readsTheFilesInsideOfTheFile(boolean atTheEnd) throws IOException {
        byte[] font = data(3000, 1);
        byte[] cover = data(40, 2);
        byte[] attachments = element(ElementIds.ATTACHMENTS, attachment("Größe.ttf", "font/ttf", font), element(ElementIds.ATTACHED_FILE, text(ElementIds.FILE_NAME, "nothing")), attachment("cover.jpg", "image/jpeg", cover));
        byte[] cluster = cluster(0, simpleBlock(VIDEO, 0, true, data(5000, 1)));
        int seekHeadSize = seekHead(ElementIds.ATTACHMENTS, 0).length;
        byte[] file = atTheEnd ? file(seekHead(ElementIds.ATTACHMENTS, seekHeadSize + tracks().length + cluster.length), tracks(), cluster, attachments) : file(tracks(), attachments, cluster);
        DownloadSource source = new DownloadSource(file);
        source.downloaded = file.length - 100;
        MatroskaDemuxer demuxer = new MatroskaDemuxer(source);

        // Never waits for a download
        assertEquals(atTheEnd ? 0 : 2, demuxer.getAttachments().size());
        source.downloaded = file.length;
        List<Attachment> files = demuxer.getAttachments();
        assertEquals(List.of("Größe.ttf", "cover.jpg"), files.stream().map(Attachment::name).toList());
        assertEquals(List.of("font/ttf", "image/jpeg"), files.stream().map(Attachment::mimeType).toList());
        assertEquals(List.of(3000L, 40L), files.stream().map(Attachment::size).toList());
        assertArrayEquals(font, demuxer.readAttachment(files.get(0)));
        assertArrayEquals(cover, demuxer.readAttachment(files.get(1)));
        assertNull(demuxer.readAttachment(new Attachment("", "", file.length, 1)));
        assertPacket(demuxer.readPacket(), "VIDEO 0 0 0 key", data(5000, 1));
        assertEquals(0, open(tracks(), cluster).getAttachments().size());
    }

    private static byte[] attachment(String name, String mimeType, byte[] data) {
        return element(ElementIds.ATTACHED_FILE, element(ElementIds.FILE_NAME, name.getBytes(StandardCharsets.UTF_8)), text(ElementIds.FILE_MEDIA_TYPE, mimeType), element(ElementIds.FILE_DATA, data));
    }

    /**
     * 30 GB, with clusters that contain almost nothing but padding. Only the parts with content exist in memory.
     */
    @Test
    void filesCanBeLargerThanFourGigabytes() throws IOException {
        long clusterSize = 3_000_000_000L;
        int clusters = 10;
        TreeMap<Long, byte[]> parts = new TreeMap<>();
        // The positions in the cues are relative to the start of the segment
        long firstCluster = tracks().length + 1000;
        byte[][] cuePoints = new byte[clusters][];
        for (int i = 0; i < clusters; i++) cuePoints[i] = cue(i * 1000L, VIDEO, firstCluster + i * clusterSize);
        byte[] cues = element(ElementIds.CUES, cuePoints);
        byte[] start = join(header("matroska"), unknownSizeElement(ElementIds.SEGMENT, tracks(), cues, element(ElementIds.VOID, new byte[1000 - 6 - cues.length])));
        parts.put(0L, start);
        for (int i = 0; i < clusters; i++) {
            byte[] block = simpleBlock(VIDEO, 0, true, data(100, i));
            byte[] time = number(ElementIds.TIMESTAMP, i * 1000L);
            byte[] padding = largeElement(ElementIds.VOID, clusterSize - 12 - time.length - 9 - block.length);
            long position = start.length + i * clusterSize;
            parts.put(position, join(largeElement(ElementIds.CLUSTER, clusterSize - 12), time, padding));
            parts.put(position + clusterSize - block.length, block);
        }
        MatroskaDemuxer demuxer = new MatroskaDemuxer(new SparseSource(parts, start.length + clusters * clusterSize));

        for (int i : new int[]{0, 9, 4, 7}) {
            assertEquals(i * 1000L * NANOS_PER_MILLI, demuxer.seek((i * 1000L + 500) * NANOS_PER_MILLI));
            assertPacket(demuxer.readPacket(), "VIDEO " + i * 1000 + " 0 0 key", data(100, i));
        }
        demuxer.seek(0);
        assertEquals(clusters, readAll(demuxer).size());
    }

    /**
     * Only the ID and the size.
     */
    private static byte[] largeElement(int id, long size) {
        byte[] empty = element(id);
        return join(Arrays.copyOf(empty, empty.length - 1), ByteBuffer.allocate(8).putLong(size | 1L << 56).array());
    }

    private static MatroskaDemuxer open(byte[]... segment) throws IOException {
        return new MatroskaDemuxer(new ArrayByteSource(file(segment)));
    }

    /**
     * Zeros with some other parts in between.
     */
    private record SparseSource(TreeMap<Long, byte[]> parts, long size) implements ByteSource {

        @Override
        public int read(long position, byte @NotNull [] target, int offset, int length) {
            if (position >= this.size) return -1;
            int count = (int) Math.min(length, this.size - position);
            Arrays.fill(target, offset, offset + count, (byte) 0);
            for (Map.Entry<Long, byte[]> part : this.parts.headMap(position + count, false).descendingMap().entrySet()) {
                byte[] data = part.getValue();
                long start = Math.max(position, part.getKey());
                long end = Math.min(position + count, part.getKey() + data.length);
                if (start < end) System.arraycopy(data, (int) (start - part.getKey()), target, offset + (int) (start - position), (int) (end - start));
                if (part.getKey() + data.length <= position) break;
            }
            return count;
        }

        @Override
        public void close() {
        }

    }

}
