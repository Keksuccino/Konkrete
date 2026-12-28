package de.keksuccino.persephone.media.image;

import de.keksuccino.persephone.media.image.animated.AnimatedImageTestSupport;
import de.keksuccino.persephone.media.image.apng.ApngTestFiles;
import de.keksuccino.persephone.media.image.apng.ApngImage;
import de.keksuccino.persephone.media.image.apng.ApngReader;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.channels.ClosedChannelException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Random;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ImageSourceTest {

    @TempDir
    Path directory;

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 100_000, MemoryImageSource.MAX_COPY_BYTES})
    void smallStreamsStayInTheMemory(int size) throws IOException {
        byte[] bytes = randomBytes(size);

        try (ImageSource source = ImageSource.copyOf(new ByteArrayInputStream(bytes), this.directory.resolve("temp"))) {
            assertEquals(size, source.size());
            assertArrayEquals(bytes, readAll(source));
        }

        assertEquals(List.of(), list(this.directory));
    }

    @ParameterizedTest
    @ValueSource(ints = {MemoryImageSource.MAX_COPY_BYTES + 1, 2_500_000})
    void bigStreamsGoToATemporaryFileThatGetsDeletedOnClose(int size) throws IOException {
        byte[] bytes = randomBytes(size);
        Path tempDirectory = this.directory.resolve("temp");

        ImageSource source = ImageSource.copyOf(new ByteArrayInputStream(bytes), tempDirectory);
        assertInstanceOf(FileImageSource.class, source);
        assertEquals(size, source.size());
        assertArrayEquals(bytes, readAll(source));
        source.close();

        assertEquals(List.of(), list(tempDirectory));
    }

    @Test
    void failedCopyLeavesNoFile() throws IOException {
        Path tempDirectory = this.directory.resolve("temp");
        InputStream brokenDownload = new InputStream() {
            private int remaining = 3_000_000;
            @Override
            public int read() {
                throw new UnsupportedOperationException();
            }
            @Override
            public int read(byte[] buffer, int offset, int length) throws IOException {
                if (this.remaining <= 0) throw new IOException("Connection lost");
                int count = Math.min(length, this.remaining);
                this.remaining -= count;
                return count;
            }
        };

        assertThrows(IOException.class, () -> ImageSource.copyOf(brokenDownload, tempDirectory));

        assertEquals(List.of(), list(tempDirectory));
    }

    @Test
    void imageThatFailsToLoadDeletesItsCopy() throws IOException {
        Path tempDirectory = this.directory.resolve("temp");

        assertThrows(IOException.class, () -> ImageFormat.readImage(ImageSource.copyOf(new ByteArrayInputStream(new byte[2_000_000]), tempDirectory), "broken"));

        assertEquals(List.of(), list(tempDirectory));
    }

    @Test
    void closedMemorySourceCantGetRead() {
        ImageSource source = ImageSource.of(new byte[10]);

        source.close();
        source.close();

        assertThrows(IOException.class, () -> source.read(ByteBuffer.allocate(1), 0L));
        assertThrows(IOException.class, source::size);
    }

    @Test
    void localFileGetsReadInPlaceWithoutACopy() throws IOException {
        byte[] file = ApngTestFiles.fourFrames();
        Path path = Files.write(this.directory.resolve("image.apng"), file);

        try (ApngImage image = ApngReader.read(ImageSource.open(path), path.toString())) {
            assertArrayEquals(ApngTestFiles.composeAll(file), AnimatedImageTestSupport.composeAll(image));
            assertEquals(List.of(path), list(this.directory));
            // Frames read the file itself, so they notice when it gets changed in place
            Files.write(path, ApngTestFiles.changedFrameData(file, 2));
            assertThrows(ImageSourceChangedException.class, () -> AnimatedImageTestSupport.composeAll(image));
        }
    }

    @Test
    void localFileCanGetRenamedAndDeletedWhileItPlays() throws IOException {
        byte[] file = ApngTestFiles.fourFrames();
        int[][] expected = ApngTestFiles.composeAll(file);
        Path path = Files.write(this.directory.resolve("image.apng"), file);

        try (ApngImage image = ApngReader.read(ImageSource.open(path), path.toString())) {
            Path renamed = Files.move(path, this.directory.resolve("renamed.apng"));
            assertArrayEquals(expected, AnimatedImageTestSupport.composeAll(image));
            Files.delete(renamed);
            assertArrayEquals(expected, AnimatedImageTestSupport.composeAll(image));
        }

        assertEquals(List.of(), list(this.directory));
    }

    @Test
    void localFileThatGetsShorterWhileItPlaysCountsAsChanged() throws IOException {
        byte[] file = ApngTestFiles.fourFrames();
        Path path = Files.write(this.directory.resolve("image.apng"), file);

        try (ApngImage image = ApngReader.read(ImageSource.open(path), path.toString())) {
            Files.write(path, new byte[file.length / 2]);
            assertThrows(ImageSourceChangedException.class, () -> AnimatedImageTestSupport.composeAll(image));
        }
    }

    @Test
    void closingFromAnotherThreadWhileAThreadReadsMakesAllLaterReadsFail() throws Exception {
        byte[] bytes = new byte[1024 * 1024];
        new Random(2).nextBytes(bytes);
        Path path = Files.write(this.directory.resolve("image.gif"), bytes);
        ImageSource source = ImageSource.open(path);
        AtomicReference<Throwable> readerFailure = new AtomicReference<>();
        CountDownLatch reading = new CountDownLatch(1);
        Thread reader = new Thread(() -> {
            ByteBuffer buffer = ByteBuffer.allocate(64 * 1024);
            try {
                // Reads the file over and over, like decoding threads read frames while the image plays
                for (long position = 0L; ; position = (position + buffer.capacity()) % bytes.length) {
                    buffer.clear();
                    if (source.read(buffer, position) <= 0) throw new IOException("The source ended early");
                    reading.countDown();
                }
            } catch (Throwable throwable) {
                readerFailure.set(throwable);
            }
        }, "Animated image test reader");
        reader.start();
        assertTrue(reading.await(ReadGate.TIMEOUT_SECONDS, TimeUnit.SECONDS));

        source.close();

        assertThrows(ClosedChannelException.class, () -> source.read(ByteBuffer.allocate(1), 0L));
        ReadGate.join(reader);
        assertInstanceOf(ClosedChannelException.class, readerFailure.get());
    }

    private static byte[] randomBytes(int count) {
        byte[] bytes = new byte[count];
        new Random(1).nextBytes(bytes);
        return bytes;
    }

    private static byte[] readAll(ImageSource source) throws IOException {
        ByteBuffer buffer = ByteBuffer.allocate((int) source.size());
        while (buffer.hasRemaining()) {
            if (source.read(buffer, buffer.position()) < 0) break;
        }
        return buffer.array();
    }

    private static List<Path> list(Path directory) throws IOException {
        try (Stream<Path> files = Files.list(directory)) {
            return files.collect(Collectors.toList());
        }
    }

}
