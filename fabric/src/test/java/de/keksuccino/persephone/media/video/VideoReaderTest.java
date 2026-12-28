package de.keksuccino.persephone.media.video;

import de.keksuccino.persephone.media.video.av1.Av1Sample;
import de.keksuccino.persephone.media.video.av1.DecodedPicture;
import de.keksuccino.persephone.media.video.webm.ArrayByteSource;
import de.keksuccino.persephone.media.video.webm.ByteSource;
import de.keksuccino.persephone.media.video.webm.WebmWriter;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

@Timeout(60)
class VideoReaderTest {

    private static final int FRAME_MILLIS = 40;
    private static final long FRAME_NANOS = FRAME_MILLIS * 1_000_000L;
    private static final int SECOND_KEY_FRAME = 6;
    private static final int NO_COLOR_INFO = 2;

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
    void refusesHdrVideosAndClosesTheirSource() {
        CountDownLatch closed = new CountDownLatch(1);
        ByteSource source = new WrappedSource(this.file(16)) {

            @Override
            public void close() {
                closed.countDown();
            }

        };
        assertEquals(VideoFormatException.Problem.HDR, assertThrows(VideoFormatException.class, () -> VideoReader.open(source)).getProblem());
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
        return VideoReader.open(new ArrayByteSource(this.file(NO_COLOR_INFO)));
    }

    private byte[] file(int transferCharacteristics) {
        return WebmWriter.videoFile(this.packets, FRAME_MILLIS, i -> (i % SECOND_KEY_FRAME) == 0, transferCharacteristics);
    }

    private static List<String> readAll(VideoReader reader) throws IOException {
        return read(reader, Integer.MAX_VALUE);
    }

    /**
     * Returns the time of every picture with a hash of its pixels.
     */
    private static List<String> read(VideoReader reader, int count) throws IOException {
        List<String> pictures = new ArrayList<>();
        while (pictures.size() < count) {
            DecodedPicture picture = reader.readPicture();
            if (picture == null) break;
            pictures.add(picture.timestamp + " " + Arrays.hashCode(picture.toArgb()));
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
