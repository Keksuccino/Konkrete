package de.keksuccino.persephone.media.video;

import de.keksuccino.persephone.media.video.av1.Av1Sample;
import de.keksuccino.persephone.media.video.container.ArrayByteSource;
import de.keksuccino.persephone.media.video.container.ByteSource;
import de.keksuccino.persephone.media.video.decoder.DecodedPicture;
import de.keksuccino.persephone.media.video.matroska.MatroskaWriter;
import de.keksuccino.persephone.media.video.mp4.Mp4Writer;
import de.keksuccino.persephone.media.video.vp8.RandomVp8Stream;
import de.keksuccino.persephone.media.video.vp8.Vp8Sample;
import de.keksuccino.persephone.media.video.vp9.RandomVp9Stream;
import de.keksuccino.persephone.media.video.vp9.Vp9Sample;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.function.IntPredicate;
import java.util.function.IntUnaryOperator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Timeout(60)
class VideoReaderTest {

    private static final int FRAME_MILLIS = 40;
    private static final long FRAME_NANOS = FRAME_MILLIS * 1_000_000L;
    private static final int SECOND_KEY_FRAME = 6;
    /** The second key frame of the VP8 and VP9 samples. */
    private static final int VPX_KEY_FRAME = 5;
    private static final int NO_COLOR_INFO = 2;
    /** Random videos that change their size: the one for VP8 at a key frame, the one for VP9 at frames that use the ones before them. */
    private static final long VP8_SIZES_SEED = 0L;
    private static final long VP9_SIZES_SEED = 484L;

    private final List<byte[]> packets = Av1Sample.SCREEN.packets();

    @Test
    void readsThePicturesInOrder() throws IOException {
        try (VideoReader reader = this.open()) {
            assertEquals(25.0D, reader.getVideoTrack().framesPerSecond());
            assertNull(reader.getAudioTrack());
            assertEquals(this.packets.size() * FRAME_NANOS, reader.getDurationNanos());
            List<String> pictures = readAll(reader);
            assertEquals(this.packets.size(), pictures.size());
            for (int i = 0; i < pictures.size(); i++) assertEquals(i * FRAME_NANOS, Long.parseLong(pictures.get(i).split(" ")[0]));
            assertNull(reader.readPicture());
        }
    }

    @Test
    void seekingGoesToThePictureThatIsVisibleAtTheTime() throws IOException {
        try (VideoReader reader = this.open()) {
            List<String> pictures = readAll(reader);
            for (int frame : new int[]{7, 0, 11, 6, 5, 3}) {
                for (long offset : new long[]{0L, 1L, FRAME_NANOS - 1L}) {
                    reader.seek((frame * FRAME_NANOS) + offset);
                    assertEquals(pictures.subList(frame, Math.min(frame + 2, pictures.size())), read(reader, 2));
                }
            }
            reader.seek(Long.MAX_VALUE);
            assertEquals(pictures.subList(pictures.size() - 1, pictures.size()), readAll(reader));
            reader.seek(-1L);
            assertEquals(pictures, readAll(reader));
        }
    }

    /**
     * Cutting an MP4 file without converting it keeps everything since the last key frame, and only tells players to start later.
     */
    @ParameterizedTest
    @EnumSource
    void cutVideosStartWithTheFirstVisiblePicture(VideoCodec codec) throws IOException {
        List<byte[]> packets = keyFrameSample(codec);
        IntPredicate keyFrames = i -> isKeyFrame(codec, packets.get(i), i);
        List<String> pictures;
        try (VideoReader reader = open(Mp4Writer.videoFile(codec, packets, i -> i * FRAME_MILLIS, FRAME_MILLIS, keyFrames))) {
            pictures = readAll(reader);
        }
        assertEquals(packets.size(), pictures.size());
        for (int start : new int[]{1, VPX_KEY_FRAME, SECOND_KEY_FRAME, SECOND_KEY_FRAME + 2}) {
            int length = packets.size() - start;
            // The second start is in the middle of a picture
            for (int offset : new int[]{0, 10}) {
                int startMillis = (start * FRAME_MILLIS) + offset;
                List<String> expected = pictures.subList(start, pictures.size()).stream().map(picture -> (Long.parseLong(picture.split(" ")[0]) - (startMillis * 1_000_000L)) + picture.substring(picture.indexOf(' '))).toList();
                try (VideoReader reader = open(Mp4Writer.cutVideoFile(codec, packets, i -> i * FRAME_MILLIS, FRAME_MILLIS, keyFrames, startMillis, (length * FRAME_MILLIS) - offset))) {
                    assertEquals((length * FRAME_NANOS) - (offset * 1_000_000L), reader.getDurationNanos());
                    assertEquals(expected, readAll(reader));
                    reader.seek(FRAME_NANOS - (offset * 1_000_000L));
                    assertEquals(expected.subList(1, length), readAll(reader));
                    reader.seek(-1000L);
                    assertEquals(expected, readAll(reader));
                }
            }
        }
    }

    /**
     * The videos have hidden frames, different sizes, and key frames at uneven distances.
     */
    @ParameterizedTest
    @EnumSource(names = {"VP8", "VP9"})
    void seekingWorksWithHiddenFramesAndDifferentSizes(VideoCodec codec) throws IOException {
        boolean vp8 = codec == VideoCodec.VP8;
        List<List<byte[]>> parts = vp8 ? List.of(Vp8Sample.INTER.packets(), Vp8Sample.KEY_FRAMES.packets(), RandomVp8Stream.create(VP8_SIZES_SEED)) : List.of(Vp9Sample.INTER.packets(), Vp9Sample.KEY_FRAMES.packets(), RandomVp9Stream.create(VP9_SIZES_SEED));
        List<byte[]> packets = parts.stream().flatMap(List::stream).toList();
        // Every third picture is longer, and hidden packets have the time of the picture behind them
        int[] times = new int[packets.size()];
        List<Integer> pictureTimes = new ArrayList<>();
        for (int i = 0; i < times.length; i++) {
            byte[] packet = packets.get(i);
            times[i] = (pictureTimes.size() * FRAME_MILLIS) + ((pictureTimes.size() / 3) * 10);
            if (!codec.isHidden(packet[0], packet[packet.length - 1])) pictureTimes.add(times[i]);
        }
        List<String> pictures = new ArrayList<>();
        for (List<byte[]> part : parts) {
            try (VideoReader reader = open(file(codec, part, i -> i * FRAME_MILLIS))) {
                for (String picture : readAll(reader)) pictures.add((pictureTimes.get(pictures.size()) * 1_000_000L) + picture.substring(picture.indexOf(' ')));
            }
        }
        assertEquals(pictureTimes.size(), pictures.size());
        assertTrue(pictures.stream().map(picture -> picture.split(" ")[1]).distinct().count() > 2);
        try (VideoReader reader = open(file(codec, packets, i -> times[i]))) {
            assertEquals(pictures, readAll(reader));
            for (int i = pictures.size() - 1; i >= 0; i--) {
                long time = pictureTimes.get(i) * 1_000_000L;
                for (long target : new long[]{time, time + FRAME_NANOS - 1L}) {
                    reader.seek(target);
                    assertEquals(pictures.subList(i, Math.min(i + 2, pictures.size())), read(reader, 2));
                }
            }
        }
    }

    /**
     * Encoders can hide a key frame, so the picture before it stays visible until the next frame. That one can also be missing at the end of a file.
     */
    @ParameterizedTest
    @EnumSource(names = {"VP8", "VP9"})
    void seekingToAHiddenKeyFrameReturnsThePictureBeforeIt(VideoCodec codec) throws IOException {
        List<byte[]> packets = keyFrameSample(codec);
        // The bit show_frame
        packets.get(VPX_KEY_FRAME)[0] &= (byte) ((codec == VideoCodec.VP8) ? ~0x10 : ~0x02);
        for (List<byte[]> video : List.of(packets, packets.subList(0, VPX_KEY_FRAME + 1))) {
            try (VideoReader reader = open(file(codec, video, i -> i * FRAME_MILLIS))) {
                List<String> pictures = readAll(reader);
                assertEquals(video.size() - 1, pictures.size());
                reader.seek(VPX_KEY_FRAME * FRAME_NANOS);
                assertEquals(pictures.subList(VPX_KEY_FRAME - 1, pictures.size()), readAll(reader));
            }
        }
    }

    @ParameterizedTest
    @EnumSource
    void filesThatAreCutOffHaveAllPicturesInFrontOfTheCut(VideoCodec codec) throws IOException {
        List<byte[]> packets = keyFrameSample(codec);
        byte[] file = file(codec, packets, i -> i * FRAME_MILLIS);
        List<String> pictures;
        try (VideoReader reader = open(file)) {
            pictures = readAll(reader);
        }
        for (int i = 1; i < packets.size(); i++) {
            int end = file(codec, packets.subList(0, i), k -> k * FRAME_MILLIS).length;
            // Nothing of the next packet, and everything except for its last byte
            for (int size : new int[]{end, file(codec, packets.subList(0, i + 1), k -> k * FRAME_MILLIS).length - 1}) {
                try (VideoReader reader = open(Arrays.copyOf(file, size))) {
                    assertEquals(pictures.subList(0, i), readAll(reader));
                    reader.seek(Long.MAX_VALUE);
                    assertEquals(pictures.subList(i - 1, i), readAll(reader));
                }
            }
        }
    }

    @ParameterizedTest
    @EnumSource(names = {"VP8", "VP9"})
    void goesOnBehindUnreadablePackets(VideoCodec codec) throws IOException {
        List<byte[]> packets = keyFrameSample(codec);
        List<String> pictures;
        try (VideoReader reader = open(file(codec, packets, i -> i * FRAME_MILLIS))) {
            pictures = readAll(reader);
        }
        Arrays.fill(packets.get(2), (byte) 0);
        try (VideoReader reader = open(file(codec, packets, i -> i * FRAME_MILLIS))) {
            assertEquals(pictures.subList(0, 2), read(reader, 2));
            assertThrows(VideoFormatException.class, reader::readPicture);
            List<String> rest = readAll(reader);
            assertEquals(pictures.subList(VPX_KEY_FRAME, pictures.size()), rest.subList(rest.size() - (pictures.size() - VPX_KEY_FRAME), rest.size()));
            reader.seek(0L);
            assertEquals(pictures.subList(0, 2), read(reader, 2));
        }
    }

    @Test
    void goesOnBehindBrokenParts() throws IOException {
        List<String> pictures;
        try (VideoReader reader = this.open()) {
            pictures = readAll(reader);
        }
        // An invalid vector for an intra block copy, while the headers are still fine
        this.packets.get(3)[4] = 22;
        try (VideoReader reader = this.open()) {
            assertEquals(pictures.subList(0, 3), read(reader, 3));
            // Threads find the problem, so it's not always the same call that tells about it
            List<String> rest = new ArrayList<>();
            int problems = 0;
            while (true) {
                try {
                    List<String> next = read(reader, 1);
                    if (next.isEmpty()) break;
                    rest.addAll(next);
                } catch (VideoFormatException ex) {
                    problems++;
                }
            }
            assertEquals(1, problems);
            assertFalse(rest.contains(pictures.get(3)));
            assertEquals(pictures.subList(SECOND_KEY_FRAME, pictures.size()), rest.subList(rest.size() - (pictures.size() - SECOND_KEY_FRAME), rest.size()));
        }
    }

    @Test
    void seekingReturnsTheVisiblePictureEvenIfTheNextOneIsBroken() throws IOException {
        List<String> pictures;
        try (VideoReader reader = this.open()) {
            pictures = readAll(reader);
        }
        this.packets.get(3)[4] = 22;
        this.packets.subList(4, this.packets.size()).clear();
        try (VideoReader reader = this.open()) {
            for (long position : new long[]{(2L * FRAME_NANOS) + 1L, Long.MAX_VALUE}) {
                reader.seek(position);
                assertEquals(pictures.subList(2, 3), read(reader, 1));
                assertThrows(VideoFormatException.class, reader::readPicture);
                assertNull(reader.readPicture());
            }
        }
    }

    @Test
    void brokenPicturesAtTheEndAreNotSilent() throws IOException {
        this.packets.get(3)[4] = 22;
        this.packets.subList(4, this.packets.size()).clear();
        try (VideoReader reader = this.open()) {
            read(reader, 3);
            assertThrows(VideoFormatException.class, reader::readPicture);
            assertNull(reader.readPicture());
        }
    }

    @Test
    void readsHdrVideosLikeAllOthers() throws IOException {
        try (VideoReader normal = this.open(); VideoReader hdr = VideoReader.open(new ArrayByteSource(this.file(16)))) {
            DecodedPicture normalPicture = normal.readPicture();
            DecodedPicture hdrPicture = hdr.readPicture();
            assertFalse(normalPicture.colors.isHdr());
            assertTrue(hdrPicture.colors.isHdr());
            // The pixels are the same, but they mean something else
            assertFalse(Arrays.equals(normalPicture.toArgb(), hdrPicture.toArgb()));
            normalPicture.release();
            hdrPicture.release();
        }
    }

    @Test
    void closesTheSourceIfOpeningFails() {
        CountDownLatch closed = new CountDownLatch(1);
        ByteSource source = new WrappedSource(new byte[1000]) {

            @Override
            public void close() {
                closed.countDown();
            }

        };
        assertEquals(VideoFormatException.Problem.CONTAINER, assertThrows(VideoFormatException.class, () -> VideoReader.open(source)).getProblem());
        assertEquals(0L, closed.getCount());
    }

    @Test
    void closingAbortsAWaitingRead() throws Exception {
        CountDownLatch waiting = new CountDownLatch(1);
        CountDownLatch closed = new CountDownLatch(1);
        byte[] file = this.file(NO_COLOR_INFO);
        VideoReader reader = VideoReader.open(new WrappedSource(file) {

            @Override
            public int read(long position, byte @NotNull [] target, int offset, int length) throws IOException {
                if (position < (file.length / 2)) return super.read(position, target, offset, length);
                waiting.countDown();
                try {
                    closed.await();
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                }
                throw new IOException("closed");
            }

            @Override
            public void close() {
                closed.countDown();
            }

        });
        CompletableFuture<Throwable> result = CompletableFuture.supplyAsync(() -> assertThrows(IOException.class, () -> readAll(reader)));
        waiting.await();
        reader.close();
        assertInstanceOf(IOException.class, result.get());
        assertThrows(IOException.class, reader::readPicture);
    }

    private VideoReader open() throws IOException {
        return open(this.file(NO_COLOR_INFO));
    }

    private static VideoReader open(byte[] file) throws IOException {
        return VideoReader.open(new ArrayByteSource(file));
    }

    private byte[] file(int transferCharacteristics) {
        return MatroskaWriter.videoFile(this.packets, FRAME_MILLIS, i -> (i % SECOND_KEY_FRAME) == 0, transferCharacteristics);
    }

    /**
     * @param times The time of every packet in milliseconds.
     */
    private static byte[] file(VideoCodec codec, List<byte[]> packets, IntUnaryOperator times) {
        return MatroskaWriter.videoFile(codec, packets, times, FRAME_MILLIS, i -> isKeyFrame(codec, packets.get(i), i), NO_COLOR_INFO);
    }

    private static boolean isKeyFrame(VideoCodec codec, byte[] packet, int index) {
        return switch (codec) {
            case AV1 -> (index % SECOND_KEY_FRAME) == 0;
            // The bits show_existing_frame and frame_type
            case VP9 -> (packet[0] & 0x0C) == 0;
            case VP8 -> (packet[0] & 1) == 0;
        };
    }

    /**
     * A video with a second key frame, without hidden packets.
     */
    private static List<byte[]> keyFrameSample(VideoCodec codec) {
        return switch (codec) {
            case AV1 -> Av1Sample.SCREEN.packets();
            case VP9 -> Vp9Sample.KEY_FRAMES.packets();
            case VP8 -> Vp8Sample.KEY_FRAMES.packets();
        };
    }

    private static List<String> readAll(VideoReader reader) throws IOException {
        return read(reader, Integer.MAX_VALUE);
    }

    /**
     * Returns the time of every picture with its size and a hash of its pixels.
     */
    private static List<String> read(VideoReader reader, int count) throws IOException {
        List<String> pictures = new ArrayList<>();
        while (pictures.size() < count) {
            DecodedPicture picture = reader.readPicture();
            if (picture == null) break;
            pictures.add(picture.timestamp + " " + picture.width + "x" + picture.height + " " + Arrays.hashCode(picture.toArgb()));
            picture.release();
        }
        return pictures;
    }

    private static class WrappedSource implements ByteSource {

        private final ArrayByteSource data;

        private WrappedSource(byte[] data) {
            this.data = new ArrayByteSource(data);
        }

        @Override
        public int read(long position, byte @NotNull [] target, int offset, int length) throws IOException {
            return this.data.read(position, target, offset, length);
        }

        @Override
        public long size() {
            return this.data.size();
        }

        @Override
        public void close() {
        }

    }

}
