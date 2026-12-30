package de.keksuccino.persephone.media.video.player;

import de.keksuccino.persephone.media.subtitle.SubtitleImage;
import de.keksuccino.persephone.media.subtitle.SubtitleRenderer;
import de.keksuccino.persephone.media.video.container.ByteSource;
import de.keksuccino.persephone.media.video.container.Chapter;
import de.keksuccino.persephone.media.video.container.Packet;
import de.keksuccino.persephone.media.video.decoder.DecodedPicture;
import de.keksuccino.persephone.media.video.player.loop.LoopMemory;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Runs players with their real threads while several other threads control them at the same time. Nothing can be heard, because the sound card is a fake.
 */
class PlaybackThreadsTest {

    private static final int PLAYERS = 6;
    private static final long TEST_NANOS = 1_200_000_000L;

    @Test
    void controllingPlayersFromManyThreadsNeverBreaksThem() throws Exception {
        AtomicReference<Throwable> problem = new AtomicReference<>();
        List<Player> players = new ArrayList<>();
        for (int i = 0; i < PLAYERS; i++) players.add(new Player(i, problem));
        List<Thread> threads = new ArrayList<>();
        for (Player player : players) {
            threads.add(start(problem, player.engine.getWorker()::run));
            threads.add(start(problem, player.subtitleWorker::run));
        }
        ExecutorService control = Executors.newCachedThreadPool();
        long end = System.nanoTime() + TEST_NANOS;
        for (int i = 0; i < 4; i++) {
            Random random = new Random(i);
            control.execute(() -> run(problem, () -> {
                while ((System.nanoTime() - end) < 0L) {
                    control(players.get(random.nextInt(PLAYERS)), random);
                }
            }));
        }
        // The render thread also runs the listeners, like the game does
        control.execute(() -> run(problem, () -> {
            while ((System.nanoTime() - end) < 0L) {
                for (Player player : players) player.render();
                Thread.yield();
            }
        }));
        // Some players get closed while everything else goes on
        control.execute(() -> run(problem, () -> {
            for (int i = 0; i < (PLAYERS / 2); i++) {
                while ((System.nanoTime() - end) < (-TEST_NANOS / (i + 2))) Thread.yield();
                players.get(i).closePlayer();
            }
        }));
        control.shutdown();
        assertTrue(control.awaitTermination(20, TimeUnit.SECONDS));
        for (Player player : players.subList(PLAYERS / 2, PLAYERS)) player.awaitRightSubtitles();
        for (Player player : players) player.closePlayer();
        for (Thread thread : threads) {
            thread.join(10_000L);
            assertFalse(thread.isAlive(), "A thread of a player didn't end");
        }
        // The audio thread frees its outputs on its own a moment later, this makes sure it's not in the middle of it
        AudioThread.INSTANCE.releaseOutputs();
        if (problem.get() != null) throw new AssertionError(problem.get());
        for (Player player : players) {
            assertNull(player.engine.getError());
            assertEquals(0, player.media.openDecoders);
            assertEquals(0, player.media.openReaders);
            assertFalse(player.media.hasLeakedPictures());
            assertTrue(player.closed);
            assertTrue(player.shown > 0);
            assertEquals(0, player.subtitles.openReaders);
        }
    }

    /**
     * The download stops right behind the first line, so the reader waits for the next one while the first one has to appear.
     */
    @Test
    @Timeout(20)
    void requestsReachASubtitleReaderThatWaitsForTheDownload(@TempDir Path directory) throws Exception {
        CountDownLatch end = new CountDownLatch(1);
        StreamSource source = new StreamSource(() -> new InputStream() {
            @Override
            public int read() {
                try {
                    end.await();
                } catch (InterruptedException ignored) {
                    // Also ends the download
                }
                return -1;
            }
        }, directory, false, 0L);
        SubtitleSimulation subtitles = new SubtitleSimulation(new SubtitleSimulation.Line(1, 1_000_000L, 2_000_000L, 0, 0, 10, 10, false));
        AtomicReference<Throwable> problem = new AtomicReference<>();
        SubtitleWorker worker = new SubtitleWorker(new SynchronizedSink(subtitles), (opener, ex) -> problem.set(ex), source::wakeWaitingReaders, System::nanoTime);
        worker.show(cancelled -> new WaitingReader(subtitles.opener.open(cancelled), source.openBytes(cancelled, true)), 0L, false);
        Thread thread = start(problem, worker::run);
        for (long time = 900_000L; time <= 2_100_000L; time += 200_000L) {
            SubtitleMoment moment = new SubtitleMoment(0, time, time);
            worker.request(List.of(moment), subtitles.canvas, true);
            awaitRightSubtitles(subtitles, moment);
        }
        worker.close();
        thread.join();
        source.close();
        end.countDown();
        assertNull(problem.get());
        assertEquals(1, subtitles.openings);
        assertEquals(0, subtitles.openReaders);
    }

    private static void awaitRightSubtitles(@NotNull SubtitleSimulation subtitles, @NotNull SubtitleMoment moment) throws InterruptedException {
        long end = System.nanoTime() + 5_000_000_000L;
        while (true) {
            synchronized (subtitles) {
                subtitles.show(moment);
                try {
                    subtitles.check(moment.position());
                    return;
                } catch (AssertionError ex) {
                    if ((System.nanoTime() - end) > 0L) throw ex;
                }
            }
            Thread.sleep(1L);
        }
    }

    private static void control(@NotNull Player player, @NotNull Random random) {
        PlaybackEngine engine = player.engine;
        switch (random.nextInt(19)) {
            case 0, 1, 2 -> engine.play();
            case 3 -> engine.pause();
            case 4 -> engine.stop();
            case 5 -> engine.seek(random.nextLong(3_000_000L), true);
            case 6 -> engine.seek(random.nextLong(3_000_000L), false);
            case 7 -> engine.stepForward();
            case 8 -> engine.setLoop(random.nextBoolean());
            case 9 -> engine.setSpeed(0.25D + (random.nextDouble() * 1.75D));
            case 10 -> AudioThread.INSTANCE.releaseOutputs();
            case 11 -> engine.setSuspended(random.nextBoolean());
            case 12, 13 -> {
                if (player.media.audioFrames > 0) engine.selectAudio((random.nextInt(3) == 0) ? null : FakeMedia.AUDIO_TRACKS.get(random.nextInt(2)));
            }
            case 14 -> {
                // Otherwise, another thread could remove the chapters in between
                synchronized (engine.lock) {
                    boolean moved = random.nextBoolean() ? engine.seekToNextChapter() : engine.seekToPreviousChapter();
                    if (moved && engine.getChapters().isEmpty()) throw new AssertionError("There are no chapters");
                }
            }
            case 15 -> engine.setChapters((random.nextInt(4) == 0) ? null : List.of(Chapter.of(random.nextDouble(3.0D), "a"), Chapter.of(random.nextDouble(3.0D), "b")));
            case 16 -> player.subtitleWorker.show((random.nextInt(4) == 0) ? null : (random.nextBoolean() ? player.subtitles.opener : player.subtitles::open), 0L, random.nextBoolean());
            case 17 -> engine.setPreservingPitch(random.nextBoolean());
            default -> {
                long time = engine.getTime();
                if ((time < 0L) || (time > 3_100_000L)) throw new AssertionError("The time is " + time);
            }
        }
        // Gives the player some time to really start with something in between
        long until = System.nanoTime() + random.nextInt(3_000_000);
        while ((System.nanoTime() - until) < 0L) Thread.yield();
    }

    @NotNull
    private static Thread start(@NotNull AtomicReference<Throwable> problem, @NotNull Runnable task) {
        Thread thread = new Thread(() -> run(problem, task));
        thread.setDaemon(true);
        thread.start();
        return thread;
    }

    private static void run(@NotNull AtomicReference<Throwable> problem, @NotNull Runnable task) {
        try {
            task.run();
        } catch (Throwable ex) {
            problem.compareAndSet(null, ex);
        }
    }

    /**
     * Like the real texture, it gets used by the thread of the worker and the render thread.
     */
    private record SynchronizedSink(@NotNull SubtitleSimulation subtitles) implements SubtitleSink {

        @Override
        public boolean stage(@NotNull SubtitleMoment moment, @NotNull SubtitleUpdate update, @NotNull List<SubtitleImage> images) {
            synchronized (this.subtitles) {
                return this.subtitles.stage(moment, update, images);
            }
        }

        @Override
        public void clear() {
            synchronized (this.subtitles) {
                this.subtitles.clear();
            }
        }

    }

    /**
     * Waits for more bytes at the end of the known lines.
     */
    private record WaitingReader(@NotNull SubtitleReader reader, @NotNull ByteSource bytes) implements SubtitleReader {

        @Override
        @NotNull
        public SubtitleRenderer getRenderer() {
            return this.reader.getRenderer();
        }

        @Override
        @Nullable
        public Packet read() throws IOException {
            Packet packet = this.reader.read();
            if (packet == null) this.bytes.read(0L, new byte[1], 0, 1);
            return packet;
        }

        @Override
        public void seek(long time) throws IOException {
            this.reader.seek(time);
        }

        @Override
        public void close() {
            this.reader.close();
        }

    }

    private static final class Player implements PlaybackEngine.Listener, PictureSink {

        private final FakeMedia media;
        private final PlaybackEngine engine;
        private final ConcurrentLinkedQueue<Runnable> events = new ConcurrentLinkedQueue<>();
        private final AtomicReference<Throwable> problem;
        private final SubtitleSimulation subtitles = new SubtitleSimulation(new SubtitleSimulation.Line(1, 0L, 1_500_000L, 0, 0, 10, 10, true), new SubtitleSimulation.Line(2, 1_000_000L, 2_900_000L, 0, 10, 20, 8, false));
        private final SubtitleWorker subtitleWorker;
        private VideoPlayerState state = VideoPlayerState.LOADING;
        private volatile long stagedTime = -1L;
        private volatile int shown;
        private volatile boolean closed;

        private Player(int number, @NotNull AtomicReference<Throwable> problem) {
            this.problem = problem;
            this.media = new FakeMedia(180, 60.0D, 10 + (number * 10), ((number % 2) == 0) ? 144_000 : 0, System::nanoTime);
            this.media.decodeNanos = 200_000L * (number + 1);
            this.engine = new PlaybackEngine(this.media, this, new FakeAudioOutput(System::nanoTime), this, this.events::add, AudioThread.INSTANCE::wake, System::nanoTime, LoopMemory.SHARED, PictureMemory.SHARED);
            this.subtitleWorker = new SubtitleWorker(new SynchronizedSink(this.subtitles), (opener, ex) -> problem.compareAndSet(null, ex), () -> {}, System::nanoTime);
            this.subtitleWorker.show(this.subtitles.opener, 0L, false);
        }

        private void closePlayer() {
            this.subtitleWorker.close();
            this.engine.close();
        }

        /**
         * Whatever happened before, a video that stands still has to show the subtitles of its picture.
         */
        private void awaitRightSubtitles() throws InterruptedException {
            this.subtitleWorker.show(this.subtitles.opener, 0L, false);
            this.engine.pause();
            long end = System.nanoTime() + 5_000_000_000L;
            while (true) {
                boolean changing = this.render();
                synchronized (this.subtitles) {
                    try {
                        if (!changing) {
                            this.subtitles.check(this.engine.getSubtitleMoments().get(0).position());
                            return;
                        }
                    } catch (AssertionError ex) {
                        if ((System.nanoTime() - end) > 0L) throw new AssertionError("The subtitles are still wrong: " + this.engine.getSubtitleMoments() + ", " + ex.getMessage(), this.problem.get());
                    }
                }
                if ((System.nanoTime() - end) > 0L) throw new AssertionError("The video never stops, state: " + this.engine.getState(), this.problem.get());
                Thread.sleep(1L);
            }
        }

        /**
         * @return If something still changes on its own.
         */
        private boolean render() {
            this.engine.renderFrame();
            List<SubtitleMoment> moments = this.engine.getSubtitleMoments();
            if (!moments.isEmpty()) {
                synchronized (this.subtitles) {
                    this.subtitles.show(moments.get(0));
                }
                this.subtitleWorker.request(moments, this.subtitles.canvas, this.engine.isRunning());
            }
            Runnable event;
            while ((event = this.events.poll()) != null) event.run();
            return moments.isEmpty() || this.engine.isRunning() || (this.engine.pendingSeek != null);
        }

        @Override
        public void stage(@NotNull DecodedPicture picture) {
            long time = FakeMedia.readTime(picture);
            // Loops only add whole lengths of the video (3 seconds, apart from rounding), so a picture that got reused too early would have the wrong pixels
            long difference = Math.floorMod((picture.timestamp - time) + 1000L, 3_000_000L) - 1000L;
            if (Math.abs(difference) >= 1000L) this.problem.compareAndSet(null, new AssertionError("Picture " + picture.timestamp + " has the pixels of " + time));
            if (this.closed) this.problem.compareAndSet(null, new AssertionError("The sink is closed already"));
            this.stagedTime = time;
        }

        @Override
        public UploadResult uploadStaged(@Nullable DecodedPicture picture) {
            if (this.stagedTime < 0L) this.problem.compareAndSet(null, new AssertionError("There is no staged picture"));
            // Now and then the GPU is busy
            if ((this.shown % 7) == 3) {
                this.shown++;
                return UploadResult.NOTHING;
            }
            this.stagedTime = -1L;
            this.shown++;
            return UploadResult.LATEST;
        }

        @Override
        public void close() {
            this.closed = true;
        }

        @Override
        public void onStateChanged(@NotNull VideoPlayerState oldState, @NotNull VideoPlayerState newState) {
            // No state change may get lost or come in the wrong order
            if (oldState != this.state) this.problem.compareAndSet(null, new AssertionError("The state was " + this.state + " and not " + oldState));
            this.state = newState;
        }

        @Override
        public void onLooped(int completedCycles) {
        }

        @Override
        public void onEnded() {
        }

        @Override
        public void onChapterChanged(@Nullable Chapter chapter) {
        }

        @Override
        public void onFailed(@NotNull Exception failure) {
            this.problem.compareAndSet(null, failure);
        }

    }

}
