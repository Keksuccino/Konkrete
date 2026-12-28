package de.keksuccino.persephone.rendering.texture;

import de.keksuccino.persephone.lifecycle.ClientHooks;
import de.keksuccino.persephone.media.image.ImageFormatTest;
import de.keksuccino.persephone.media.image.ImageSource;
import de.keksuccino.persephone.media.image.LogCapture;
import de.keksuccino.persephone.media.image.ReadGate;
import de.keksuccino.persephone.media.image.animated.AnimatedFrameStream;
import de.keksuccino.persephone.media.image.animated.AnimatedImage;
import de.keksuccino.persephone.media.image.animated.AnimatedImageTestSupport;
import de.keksuccino.persephone.media.image.apng.ApngImage;
import de.keksuccino.persephone.media.image.apng.ApngTestFiles;
import de.keksuccino.persephone.media.image.gif.GifFrame;
import de.keksuccino.persephone.media.image.gif.GifTestFiles;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Plays real images with a fake clock and a texture in the memory, like a game that renders 100 frames per second.
 */
class ImageTextureTest {

    private static final long STEP_NANOS = 10_000_000L;

    private long now = 1_000_000_000L;
    private final AnimatedImageTestSupport.ManualExecutor decoder = new AnimatedImageTestSupport.ManualExecutor(() -> this.now);
    private final List<ImageTexture> textures = new ArrayList<>();
    private final List<AnimatedFrameStream> streams = new ArrayList<>();
    private final List<FakeTarget> targets = new ArrayList<>();
    @TempDir
    Path directory;

    @AfterEach
    void closingFreesEverything() {
        this.textures.forEach(ImageTexture::close);
        ClientHooks.FRAME_START.run();
        this.decoder.runTasks();
        for (AnimatedFrameStream stream : this.streams) assertEquals(0L, stream.getNativeMemoryBytes());
        for (FakeTarget target : this.targets) assertTrue(target.closed);
    }

    // ---------------------------------------- Playback ----------------------------------------

    @ParameterizedTest
    @EnumSource
    void animationShowsEveryFrameInTimeAndCountsItsPlays(Format format) throws Exception {
        ImageTexture texture = this.load(format.fourFrames());
        int[][] expected = AnimatedImageTestSupport.composeAll(format.read(format.fourFrames()));

        assertTrue(texture.isAnimated());
        assertEquals(4, texture.getWidth());
        assertEquals(4, texture.getHeight());
        for (int frame = 0; frame < 9; frame++) {
            // Every frame is visible for 100 ms
            this.render(texture);
            assertArrayEquals(expected[frame % 4], this.target().pixels, "frame " + frame);
            assertEquals(frame / 4, texture.getCompletedPlayCycles());
            this.now += 90_000_000L;
            this.render(texture);
            assertEquals(frame + 1, this.target().uploads);
            this.now += 10_000_000L;
        }
        assertTrue(texture.isPlaying());
    }

    @ParameterizedTest
    @EnumSource
    void imageWithoutAnimationCountsAsPlayedOnceItGotRendered(Format format) throws Exception {
        AnimatedImageTestSupport.MemorySource source = new AnimatedImageTestSupport.MemorySource(format.stillImage());
        ImageTexture texture = this.load(ImageTexture.ofSource("image", () -> source));
        assertTrue(texture.isPlaying());
        assertEquals(0, texture.getCompletedPlayCycles());

        Identifier location = this.render(texture);

        // Code that waits for the end of a texture must not wait forever
        assertFalse(texture.isPlaying());
        assertTrue(texture.isFinished());
        assertEquals(1, texture.getCompletedPlayCycles());
        assertTrue(source.isClosed());
        texture.restart();
        assertTrue(texture.isPlaying());
        assertEquals(0, texture.getCompletedPlayCycles());
        assertSame(location, this.render(texture));
        assertEquals(1, texture.getCompletedPlayCycles());
        assertEquals(1, this.target().uploads);
    }

    @Test
    void pauseHoldsTheFrameForItsRemainingTime() throws Exception {
        ImageTexture texture = this.load(Format.GIF.fourFrames());
        this.renderFor(texture, 50_000_000L);
        texture.pause();
        assertTrue(texture.isPaused());
        assertFalse(texture.isPlaying());
        this.renderFor(texture, 500_000_000L);
        assertEquals(1, this.target().uploads);
        texture.play();
        assertTrue(texture.isPlaying());

        this.renderFor(texture, 40_000_000L);
        assertEquals(1, this.target().uploads);
        this.renderFor(texture, 20_000_000L);
        assertEquals(2, this.target().uploads);
    }

    @Test
    void pauseThatNobodyRendersDoesntStallTheTexture() throws Exception {
        ImageTexture texture = this.load(Format.GIF.fourFrames());
        // Two things share the texture. One of them shows it, the other one is hidden and always pauses it
        for (long elapsed = 0L; elapsed <= 1_000_000_000L; elapsed += STEP_NANOS) {
            texture.play();
            this.render(texture);
            texture.pause();
            this.now += STEP_NANOS;
        }

        assertEquals(11, this.target().uploads);
        assertEquals(2, texture.getCompletedPlayCycles());
    }

    @Test
    void stopShowsTheFirstFrameUntilItPlaysAgain() throws Exception {
        ImageTexture texture = this.load(Format.APNG.fourFrames());
        int[] first = AnimatedImageTestSupport.composeAll(Format.APNG.read(Format.APNG.fourFrames()))[0];
        this.renderFor(texture, 650_000_000L);
        assertEquals(1, texture.getCompletedPlayCycles());

        texture.stop();
        assertFalse(texture.isPlaying());
        assertFalse(texture.isPaused());
        assertEquals(0, texture.getCompletedPlayCycles());
        this.renderFor(texture, 500_000_000L);
        assertArrayEquals(first, this.target().pixels);
        int uploads = this.target().uploads;

        texture.play();
        this.renderFor(texture, 90_000_000L);
        assertEquals(uploads, this.target().uploads);
        this.renderFor(texture, 20_000_000L);
        assertEquals(uploads + 1, this.target().uploads);
    }

    @Test
    void stoppedTextureOnlyStartsWhenItGetsPlayed() throws Exception {
        List<String> events = new ArrayList<>();
        ImageTexture texture = this.load(this.source(ApngTestFiles.threeFrames(1)).stopped().listener(new RecordingListener(events)));

        this.renderFor(texture, 500_000_000L);
        assertFalse(texture.isPlaying());
        assertEquals(1, this.target().uploads);
        assertEquals(List.of(), events);
        texture.play();
        this.renderFor(texture, 500_000_000L);

        assertEquals(List.of("started false", "finished false"), events);
        assertTrue(texture.isFinished());
    }

    @Test
    void playingAFinishedAnimationStartsItAgain() throws Exception {
        ImageTexture texture = this.load(ApngTestFiles.threeFrames(1));
        this.renderFor(texture, 500_000_000L);
        assertTrue(texture.isFinished());
        assertFalse(texture.isPlaying());
        assertEquals(1, texture.getCompletedPlayCycles());

        texture.play();
        assertTrue(texture.isPlaying());
        this.renderFor(texture, 500_000_000L);

        assertEquals(6, this.target().uploads);
        assertEquals(1, texture.getCompletedPlayCycles());
    }

    @Test
    void listenerHearsEveryPlayAndCanRestart() throws Exception {
        List<String> events = new ArrayList<>();
        ImageTextureListener listener = new RecordingListener(events) {
            @Override
            public void onPlayFinished(@NotNull ImageTexture texture, boolean playsAgain) {
                super.onPlayFinished(texture, playsAgain);
                if (events.size() == 4) texture.restart();
            }
        };
        ImageTexture texture = this.load(this.source(ApngTestFiles.threeFrames(2)).listener(listener));

        this.renderFor(texture, 2_000_000_000L);

        assertEquals(List.of("started true", "finished true", "started false", "finished false", "started true", "finished true", "started false", "finished false"), events);
        assertFalse(texture.isPlaying());
        assertEquals(2, texture.getCompletedPlayCycles());
    }

    @Test
    void failingListenerDoesntStopTheAnimation() throws Exception {
        ImageTexture texture = this.load(this.source(ApngTestFiles.threeFrames(1)).listener(new ImageTextureListener() {
            @Override
            public void onPlayStarted(@NotNull ImageTexture texture, boolean playsAgain) {
                throw new IllegalStateException("Test");
            }
        }));

        try (LogCapture problems = LogCapture.problemsOf(ImageTexture.class)) {
            this.renderFor(texture, 500_000_000L);
            assertEquals(1, problems.messages().size());
        }

        assertEquals(3, this.target().uploads);
        assertEquals(1, texture.getCompletedPlayCycles());
    }

    @Test
    void listenerCanCloseTheTexture() throws Exception {
        ImageTexture texture = this.load(this.source(ApngTestFiles.threeFrames(1)).listener(new ImageTextureListener() {
            @Override
            public void onPlayStarted(@NotNull ImageTexture texture, boolean playsAgain) {
                texture.close();
            }
        }));

        this.decoder.runTasks();
        assertNull(texture.getTextureLocation());
        assertEquals(ImageTexture.State.CLOSED, texture.getState());
    }

    @Test
    void numberOfPlaysCanGetReplaced() throws Exception {
        ImageTexture twice = this.load(this.source(ApngTestFiles.threeFrames(AnimatedImage.INFINITE_PLAYS)).plays(2));
        this.renderFor(twice, 5_000_000_000L);
        assertEquals(2, twice.getCompletedPlayCycles());
        assertTrue(twice.isFinished());

        ImageTexture forever = this.load(this.source(ApngTestFiles.threeFrames(1)).plays(AnimatedImage.INFINITE_PLAYS));
        this.renderFor(forever, 3_050_000_000L);
        assertEquals(10, forever.getCompletedPlayCycles());
        assertTrue(forever.isPlaying());
    }

    @Test
    void playsThatGotSkippedWhileNobodyRenderedCountAsWell() throws Exception {
        // Two frames of 20 ms. The stream has a few frames ready, which get dropped after a while
        byte[] file = ApngTestFiles.png(4, 4, 8, ApngImage.COLOR_TYPE_RGBA).header().animationControl(2, 5)
                .frameControl(4, 4, 0, 0, 1, 50, 0, 0).imageData(ApngTestFiles.solid(4, 4, 255, 0, 0, 255))
                .frame(4, 4, 0, 0, 1, 50, 0, 0, ApngTestFiles.solid(4, 4, 0, 255, 0, 255))
                .end();
        ImageTexture texture = this.load(file);
        this.renderFor(texture, 30_000_000L);
        this.now += 20_000_000_000L;
        this.decoder.runTasks();

        this.renderFor(texture, 1_000_000_000L);

        assertEquals(5, texture.getCompletedPlayCycles());
        assertTrue(texture.isFinished());
    }

    @Test
    void frameThatNobodySeesDoesntGetUploaded() throws Exception {
        // Every frame covers everything and is visible for 20 ms, but the texture only gets rendered every 50 ms
        ApngTestFiles.Png png = ApngTestFiles.png(4, 4, 8, ApngImage.COLOR_TYPE_RGBA).header().animationControl(6, 0)
                .frameControl(4, 4, 0, 0, 1, 50, 0, 0).imageData(ApngTestFiles.solid(4, 4, 0, 0, 0, 255));
        for (int i = 1; i < 6; i++) png.frame(4, 4, 0, 0, 1, 50, 0, 0, ApngTestFiles.solid(4, 4, i * 40, 0, 0, 255));
        ImageTexture texture = this.load(png.end());
        this.render(texture);

        int frame = 0;
        for (int render = 1; render <= 10; render++) {
            this.now += 50_000_000L;
            this.render(texture);
            int shownFrame = (this.target().pixels[0] & 0xFF) / 40;
            int skipped = Math.floorMod(shownFrame - frame, 6);
            assertTrue((skipped == 2) || (skipped == 3), "skipped " + skipped);
            frame = shownFrame;
            assertEquals(render + 1, this.target().uploads);
        }
    }

    // ---------------------------------------- Loading ----------------------------------------

    @Test
    void everyFormatLoadsThroughItsContent() throws Exception {
        for (byte[] file : List.of(Format.APNG.stillImage(), Format.GIF.stillImage(), ImageFormatTest.encode("jpg", 5, 3), ImageFormatTest.encode("bmp", 5, 3))) {
            ImageTexture texture = this.load(ImageTexture.ofStream(new ByteArrayInputStream(file), "image").tempDirectory(this.directory));
            this.render(texture);
            assertFalse(texture.isAnimated());
            assertEquals(texture.getWidth() * texture.getHeight(), this.target().pixels.length);
        }
    }

    @Test
    void unknownContentFails() throws Exception {
        AnimatedImageTestSupport.MemorySource source = new AnimatedImageTestSupport.MemorySource("<html>404</html>".getBytes());
        ImageTexture texture;
        try (LogCapture problems = LogCapture.problemsOf(ImageTexture.class)) {
            texture = this.start(ImageTexture.ofSource("image", () -> source));
            ExecutionException failure = assertThrows(ExecutionException.class, () -> texture.whenLoaded().get(ReadGate.TIMEOUT_SECONDS, TimeUnit.SECONDS));
            assertSame(texture.getFailure(), failure.getCause());
        }

        assertEquals(ImageTexture.State.FAILED, texture.getState());
        assertInstanceOf(IOException.class, texture.getFailure());
        assertNull(texture.getTextureLocation());
        assertFalse(texture.isPlaying());
        assertTrue(source.isClosed());
    }

    @Test
    void failingSourceFails() throws Exception {
        try (LogCapture problems = LogCapture.problemsOf(ImageTexture.class)) {
            ImageTexture missingFile = this.start(ImageTexture.ofFile(this.directory.resolve("missing.png")));
            // Errors count as well, because the texture would load forever otherwise
            ImageTexture error = this.start(ImageTexture.ofSource("image", () -> {
                throw new OutOfMemoryError("Test");
            }));
            for (ImageTexture texture : List.of(missingFile, error)) {
                assertThrows(ExecutionException.class, () -> texture.whenLoaded().get(ReadGate.TIMEOUT_SECONDS, TimeUnit.SECONDS));
                assertEquals(ImageTexture.State.FAILED, texture.getState());
            }
        }
    }

    @Test
    void brokenFirstFrameFails() throws Exception {
        byte[] file = ApngTestFiles.png(4, 4, 8, ApngImage.COLOR_TYPE_RGBA).header().chunk("IDAT", new byte[] {0x78, (byte) 0x9C, 1, 2, 3}).end();
        ImageTexture texture = this.load(file);
        try (LogCapture problems = LogCapture.problemsOf(AnimatedFrameStream.class, ImageTexture.class)) {
            this.decoder.runTasks();
            assertNull(texture.getTextureLocation());
            assertEquals(1, problems.messages().size());
        }

        assertEquals(ImageTexture.State.FAILED, texture.getState());
        assertNotNull(texture.getFailure());
    }

    @Test
    void textureThatTheGpuCantCreateFails() throws Exception {
        ImageTexture texture = ImageTexture.ofSource("image", () -> ImageSource.of(Format.GIF.stillImage()))
                .runWith(this::createStream, (width, height) -> { throw new IllegalArgumentException("Test"); }, () -> this.now).load();
        this.textures.add(texture);
        await(texture);
        this.decoder.runTasks();

        try (LogCapture problems = LogCapture.problemsOf(ImageTexture.class)) {
            assertNull(texture.getTextureLocation());
            assertNull(texture.getTextureLocation());
            assertEquals(1, problems.messages().size());
        }

        assertEquals(ImageTexture.State.FAILED, texture.getState());
    }

    @ParameterizedTest
    @EnumSource
    void animationStopsAtTheVisibleFrameIfItsFileChanges(Format format) throws Exception {
        byte[] file = format.fourFrames();
        AnimatedImageTestSupport.MemorySource source = new AnimatedImageTestSupport.MemorySource(file);
        ImageTexture texture = this.load(ImageTexture.ofSource("image", () -> source));
        Identifier location = this.render(texture);

        source.data = format.changeFrameData(file, 2);
        this.renderFor(texture, 1_000_000_000L);

        assertSame(location, texture.getTextureLocation());
        assertEquals(ImageTexture.State.READY, texture.getState());
        assertFalse(texture.isPlaying());
        assertTrue(source.isClosed());
        texture.restart();
        this.render(texture);
        assertFalse(texture.isPlaying());
    }

    // ---------------------------------------- Closing ----------------------------------------

    @Test
    void closingFreesTheTextureInTheNextFrame() throws Exception {
        ImageTexture texture = this.load(Format.GIF.fourFrames());
        this.render(texture);

        texture.close();
        texture.close();

        assertNull(texture.getTextureLocation());
        // The current frame can still render it
        assertFalse(this.target().closed);
        ClientHooks.FRAME_START.run();
        assertTrue(this.target().closed);
        assertFalse(texture.isPlaying());
    }

    @Test
    void closingReleasesTheFileRightAway() throws Exception {
        AnimatedImageTestSupport.MemorySource source = new AnimatedImageTestSupport.MemorySource(Format.GIF.fourFrames());
        ImageTexture texture = this.load(ImageTexture.ofSource("image", () -> source));
        this.render(texture);
        assertFalse(source.isClosed());

        texture.close();

        assertTrue(source.isClosed());
    }

    @Test
    void closingWhileTheImageGetsReadReleasesItsFileWithoutAnError() throws Exception {
        AnimatedImageTestSupport.GatedSource source = new AnimatedImageTestSupport.GatedSource(Format.GIF.fourFrames());
        ReadGate gate = new ReadGate();
        source.holdNextRead(gate);
        try (LogCapture problems = LogCapture.problemsOf(ImageTexture.class, AnimatedFrameStream.class)) {
            ImageTexture texture = this.start(ImageTexture.ofSource("image", () -> source));
            gate.awaitReached();

            texture.close();

            assertTrue(source.isClosed());
            ExecutionException failure = assertThrows(ExecutionException.class, () -> texture.whenLoaded().get(ReadGate.TIMEOUT_SECONDS, TimeUnit.SECONDS));
            assertInstanceOf(CancellationException.class, failure.getCause());
            gate.open();
            assertEquals(ImageTexture.State.CLOSED, texture.getState());
            assertEquals(List.of(), problems.messages());
        }
        assertEquals(List.of(), this.streams);
    }

    @Test
    void closingStopsADownloadAndDeletesWhatIsThereAlready() throws Exception {
        CountDownLatch copying = new CountDownLatch(1);
        CountDownLatch finished = new CountDownLatch(1);
        Path tempDirectory = this.directory.resolve("temp");
        InputStream endlessDownload = new InputStream() {
            private long count = 0L;
            @Override
            public int read() {
                throw new UnsupportedOperationException();
            }
            @Override
            public int read(byte @NotNull [] buffer, int offset, int length) throws IOException {
                this.count += length;
                if (this.count > 4_000_000L) {
                    copying.countDown();
                    try {
                        new CountDownLatch(1).await(ReadGate.TIMEOUT_SECONDS, TimeUnit.SECONDS);
                    } catch (InterruptedException ex) {
                        throw new IOException("Interrupted", ex);
                    }
                }
                return length;
            }
            @Override
            public void close() {
                finished.countDown();
            }
        };
        try (LogCapture problems = LogCapture.problemsOf(ImageTexture.class)) {
            ImageTexture texture = this.start(ImageTexture.ofStream(endlessDownload, "image").tempDirectory(tempDirectory));
            assertTrue(copying.await(ReadGate.TIMEOUT_SECONDS, TimeUnit.SECONDS));

            texture.close();

            assertTrue(finished.await(ReadGate.TIMEOUT_SECONDS, TimeUnit.SECONDS));
            assertEquals(List.of(), problems.messages());
        }
        try (Stream<Path> files = Files.list(tempDirectory)) {
            assertEquals(0L, files.count());
        }
    }

    @Test
    void streamAlwaysGetsClosed() throws Exception {
        for (byte[] file : List.of(Format.GIF.fourFrames(), new byte[] {1, 2, 3})) {
            AtomicBoolean closed = new AtomicBoolean();
            InputStream in = new ByteArrayInputStream(file) {
                @Override
                public void close() {
                    closed.set(true);
                }
            };
            try (LogCapture problems = LogCapture.problemsOf(ImageTexture.class)) {
                ImageTexture texture = this.start(ImageTexture.ofStream(in, "image").tempDirectory(this.directory));
                texture.whenLoaded().handle((loaded, failure) -> null).get(ReadGate.TIMEOUT_SECONDS, TimeUnit.SECONDS);
            }
            assertTrue(closed.get());
        }
    }

    @Test
    void localFileCanGetDeletedAfterClosing() throws Exception {
        Path file = Files.write(this.directory.resolve("image.gif"), Format.GIF.fourFrames());
        ImageTexture texture = this.load(ImageTexture.ofFile(file));
        this.render(texture);
        texture.close();

        Files.delete(file);

        assertFalse(Files.exists(file));
    }

    // ---------------------------------------- Helpers ----------------------------------------

    @NotNull
    private ImageTexture.Builder source(byte @NotNull [] file) {
        return ImageTexture.ofSource("image", () -> ImageSource.of(file));
    }

    @NotNull
    private ImageTexture load(byte @NotNull [] file) throws Exception {
        return this.load(this.source(file));
    }

    @NotNull
    private ImageTexture load(@NotNull ImageTexture.Builder builder) throws Exception {
        ImageTexture texture = this.start(builder);
        await(texture);
        return texture;
    }

    @NotNull
    private ImageTexture start(@NotNull ImageTexture.Builder builder) {
        ImageTexture texture = builder.runWith(this::createStream, this::createTarget, () -> this.now).load();
        this.textures.add(texture);
        return texture;
    }

    private static void await(@NotNull ImageTexture texture) throws Exception {
        CompletableFuture<ImageTexture> loaded = texture.whenLoaded();
        assertSame(texture, loaded.get(ReadGate.TIMEOUT_SECONDS, TimeUnit.SECONDS));
        assertEquals(ImageTexture.State.READY, texture.getState());
    }

    @NotNull
    private AnimatedFrameStream createStream(@NotNull AnimatedImage image, int plays, @NotNull String name) {
        AnimatedFrameStream stream = new AnimatedFrameStream(image, plays, name, this.decoder, () -> this.now);
        this.streams.add(stream);
        return stream;
    }

    @NotNull
    private ImageTarget createTarget(int width, int height) {
        FakeTarget target = new FakeTarget(width, height, this.targets.size());
        this.targets.add(target);
        return target;
    }

    @NotNull
    private FakeTarget target() {
        return this.targets.getLast();
    }

    @NotNull
    private Identifier render(@NotNull ImageTexture texture) {
        this.decoder.runTasks();
        Identifier location = texture.getTextureLocation();
        assertNotNull(location);
        return location;
    }

    private void renderFor(@NotNull ImageTexture texture, long nanos) {
        for (long elapsed = 0L; elapsed < nanos; elapsed += STEP_NANOS) {
            this.render(texture);
            this.now += STEP_NANOS;
        }
    }

    private enum Format {

        APNG {
            @Override
            byte @NotNull [] stillImage() {
                return ApngTestFiles.png(4, 4, 8, ApngImage.COLOR_TYPE_RGBA).header().imageData(ApngTestFiles.solid(4, 4, 1, 2, 3, 255)).end();
            }

            @Override
            byte @NotNull [] fourFrames() {
                return ApngTestFiles.fourFrames();
            }

            @Override
            byte @NotNull [] changeFrameData(byte @NotNull [] file, int frame) throws IOException {
                return ApngTestFiles.changedFrameData(file, frame);
            }

            @Override
            @NotNull
            AnimatedImage read(byte @NotNull [] file) throws IOException {
                return ApngTestFiles.read(file);
            }
        },
        GIF {
            @Override
            byte @NotNull [] stillImage() {
                return GifTestFiles.paletteGif(4, 4).image(GifTestFiles.solidFrame(4, 4, 2)).end();
            }

            @Override
            byte @NotNull [] fourFrames() {
                GifTestFiles.Gif gif = GifTestFiles.paletteGif(4, 4).netscapeLoop(0);
                gif.graphicControl(1, 10, GifTestFiles.NO_TRANSPARENCY).image(GifTestFiles.solidFrame(4, 4, 0));
                gif.graphicControl(1, 10, GifTestFiles.NO_TRANSPARENCY).image(GifTestFiles.solidFrame(2, 2, 1));
                gif.graphicControl(1, 10, GifTestFiles.NO_TRANSPARENCY).image(GifTestFiles.solidFrame(2, 2, 2).at(2, 2));
                gif.graphicControl(1, 10, GifTestFiles.NO_TRANSPARENCY).image(GifTestFiles.solidFrame(1, 1, 3).at(1, 1));
                return gif.end();
            }

            @Override
            byte @NotNull [] changeFrameData(byte @NotNull [] file, int frame) throws IOException {
                GifFrame changedFrame = GifTestFiles.read(file).getFrame(frame);
                byte[] changed = file.clone();
                changed[(int) (changedFrame.dataPosition() + changedFrame.dataLength() / 2)] ^= 0x10;
                return changed;
            }

            @Override
            @NotNull
            AnimatedImage read(byte @NotNull [] file) throws IOException {
                return GifTestFiles.read(file);
            }
        };

        abstract byte @NotNull [] stillImage();

        /** 4x4 pixels, loops forever, every frame is visible for 100 ms. */
        abstract byte @NotNull [] fourFrames();

        abstract byte @NotNull [] changeFrameData(byte @NotNull [] file, int frame) throws IOException;

        @NotNull
        abstract AnimatedImage read(byte @NotNull [] file) throws IOException;

    }

    private static class RecordingListener implements ImageTextureListener {

        private final List<String> events;

        private RecordingListener(@NotNull List<String> events) {
            this.events = events;
        }

        @Override
        public void onPlayStarted(@NotNull ImageTexture texture, boolean playsAgain) {
            this.events.add("started " + playsAgain);
        }

        @Override
        public void onPlayFinished(@NotNull ImageTexture texture, boolean playsAgain) {
            this.events.add("finished " + playsAgain);
        }

    }

    /** Does the same as the GPU, but with an array. */
    private static final class FakeTarget implements ImageTarget {

        private final Identifier location;
        private final int width;
        private final int[] pixels;
        private int uploads = 0;
        private boolean closed = false;

        private FakeTarget(int width, int height, int id) {
            this.location = Identifier.fromNamespaceAndPath("persephone", "test/" + id);
            this.width = width;
            this.pixels = new int[width * height];
        }

        @Override
        @NotNull
        public Identifier getLocation() {
            return this.location;
        }

        @Override
        public void write(@NotNull ByteBuffer pixels, int x, int y, int width, int height) {
            assertFalse(this.closed);
            this.uploads++;
            for (int row = 0; row < height; row++) {
                pixels.slice(row * width * 4, width * 4).order(ByteOrder.LITTLE_ENDIAN).asIntBuffer().get(this.pixels, (y + row) * this.width + x, width);
            }
        }

        @Override
        public void close() {
            this.closed = true;
        }

    }

}
