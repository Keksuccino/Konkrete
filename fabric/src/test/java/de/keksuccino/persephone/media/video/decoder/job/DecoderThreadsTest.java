package de.keksuccino.persephone.media.video.decoder.job;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Checks how many threads work for normal decoders, and who comes first. The deadlines are hours away or over, so the speed of the computer doesn't matter.
 */
@Timeout(20)
class DecoderThreadsTest {

    private static final long HOUR = 3_600_000_000_000L;

    private final boolean limited = DecoderThreads.INSTANCE.limited;

    @BeforeEach
    void limitThreads() {
        setLimited(true);
    }

    @AfterEach
    void restoreLimit() {
        setLimited(this.limited);
    }

    private static void setLimited(boolean limited) {
        DecoderThreads.INSTANCE.lock.lock();
        DecoderThreads.INSTANCE.limited = limited;
        DecoderThreads.INSTANCE.lock.unlock();
    }

    /** All frames of these decoders have the timestamp 0. */
    private static void setTimeLeft(@NotNull TestDecoder decoder, long nanos) {
        decoder.setPace(-nanos, 1.0D, 0L);
    }

    /**
     * Has to be much faster than the threads, which look for work on their own every 10 seconds. That would hide that nobody woke them up.
     */
    private static void await(@NotNull CountDownLatch latch) {
        try {
            assertTrue(latch.await(4L, TimeUnit.SECONDS));
        } catch (InterruptedException ex) {
            throw new IllegalStateException(ex);
        }
    }

    /**
     * Every task waits until all threads have one, so this only ends if all of them work at the same time.
     */
    private static void assertAllThreadsWork(@NotNull TestDecoder decoder) {
        int threads = DecoderThreads.INSTANCE.getMaxThreads();
        CountDownLatch running = new CountDownLatch(threads);
        CountDownLatch done = new CountDownLatch(threads);
        decoder.start(threads, worker -> {
            running.countDown();
            await(running);
            done.countDown();
        });
        await(done);
    }

    @Test
    void allThreadsWorkWithoutAPaceAndForLatePictures() {
        try (TestDecoder decoder = new TestDecoder()) {
            assertAllThreadsWork(decoder);
            setTimeLeft(decoder, -HOUR);
            assertAllThreadsWork(decoder);
            setTimeLeft(decoder, HOUR);
            decoder.clearPace();
            assertAllThreadsWork(decoder);
        }
    }

    @Test
    void allThreadsWorkWithoutALimit() {
        setLimited(false);
        try (TestDecoder decoder = new TestDecoder()) {
            setTimeLeft(decoder, HOUR);
            assertAllThreadsWork(decoder);
        }
    }

    @Test
    void oneThreadIsEnoughWithLotsOfTime() {
        AtomicInteger running = new AtomicInteger();
        AtomicInteger mostRunning = new AtomicInteger();
        CountDownLatch done = new CountDownLatch(300);
        try (TestDecoder first = new TestDecoder(); TestDecoder second = new TestDecoder()) {
            setTimeLeft(first, HOUR);
            setTimeLeft(second, HOUR);
            for (int i = 0; i < 3; i++) {
                for (TestDecoder decoder : List.of(first, second)) {
                    decoder.start(50, worker -> {
                        mostRunning.accumulateAndGet(running.incrementAndGet(), Math::max);
                        // What running tasks do when they made progress. That must not wake up more threads
                        DecoderThreads.INSTANCE.signalWork();
                        running.decrementAndGet();
                        done.countDown();
                    });
                }
            }
            await(done);
        }
        assertEquals(1, mostRunning.get());
    }

    @Test
    void moreThreadsWakeUpWhenTheTimeGetsShort() {
        assumeTrue(DecoderThreads.INSTANCE.getMaxThreads() > 1);
        CountDownLatch firstRuns = new CountDownLatch(1);
        CountDownLatch secondRuns = new CountDownLatch(2);
        CountDownLatch done = new CountDownLatch(2);
        try (TestDecoder decoder = new TestDecoder()) {
            setTimeLeft(decoder, HOUR);
            decoder.start(2, worker -> {
                secondRuns.countDown();
                firstRuns.countDown();
                await(secondRuns);
                done.countDown();
            });
            await(firstRuns);
            assertEquals(1L, secondRuns.getCount());
            setTimeLeft(decoder, -HOUR);
            await(done);
        }
    }

    @Test
    void theVideoWithTheNextDeadlineComesFirst() {
        List<String> order = Collections.synchronizedList(new ArrayList<>());
        CountDownLatch firstRuns = new CountDownLatch(1);
        CountDownLatch othersWait = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(7);
        try (TestDecoder first = new TestDecoder(); TestDecoder late = new TestDecoder(); TestDecoder early = new TestDecoder()) {
            setTimeLeft(first, 3L * HOUR);
            setTimeLeft(late, 2L * HOUR);
            setTimeLeft(early, HOUR);
            first.start(1, worker -> {
                firstRuns.countDown();
                await(othersWait);
                done.countDown();
            });
            await(firstRuns);
            late.start(3, worker -> {
                order.add("late");
                done.countDown();
            });
            early.start(3, worker -> {
                order.add("early");
                done.countDown();
            });
            othersWait.countDown();
            await(done);
        }
        assertEquals(List.of("early", "early", "early", "late", "late", "late"), order);
    }

    @Test
    void theLoadOfAllVideosAddsUp() {
        try (TestDecoder first = new TestDecoder(); TestDecoder second = new TestDecoder()) {
            for (TestDecoder decoder : List.of(first, second)) {
                setTimeLeft(decoder, HOUR);
                learn(decoder);
            }
            double load = (2.0D * 0.5D * WorkPlan.MARGIN) / DecoderThreads.INSTANCE.getMaxThreads();
            assertEquals(load, first.getLoad(), 1.0E-6D);
            // A video that waits doesn't need the threads
            second.clearPace();
            assertEquals(load / 2.0D, first.getLoad(), 1.0E-6D);
        }
    }

    /** Otherwise, a video that starts would lower the quality of all that play already. */
    @Test
    void playingVideosDoNotWaitForOnesThatStart() {
        CountDownLatch end = new CountDownLatch(1);
        try (TestDecoder playing = new TestDecoder(); TestDecoder starting = new TestDecoder()) {
            setTimeLeft(playing, HOUR);
            long alone = playing.estimateNanos(1000, 0L);
            starting.start(1, worker -> await(end));
            assertEquals(alone, playing.estimateNanos(1000, 0L));
            assertTrue(starting.estimateNanos(1000, 0L) > alone);
            end.countDown();
        }
    }

    /** Half of the time of a thread. */
    private static void learn(TestDecoder decoder) {
        DecoderThreads.INSTANCE.lock.lock();
        try {
            decoder.learnCosts(1000, 20L, 40L);
        } finally {
            DecoderThreads.INSTANCE.lock.unlock();
        }
    }

    @Test
    void onlyDecodersWithAPacePlay() {
        try (TestDecoder first = new TestDecoder(); TestDecoder second = new TestDecoder()) {
            assertFalse(DecoderThreads.INSTANCE.hasPlayingDecoders());
            setTimeLeft(second, HOUR);
            assertTrue(DecoderThreads.INSTANCE.hasPlayingDecoders());
            second.clearPace();
            assertFalse(DecoderThreads.INSTANCE.hasPlayingDecoders());
            setTimeLeft(first, HOUR);
        }
        assertFalse(DecoderThreads.INSTANCE.hasPlayingDecoders());
    }

    @Test
    void onlyDecodersWithAnUnfinishedFrameAreBusy() throws InterruptedException {
        CountDownLatch taskEnds = new CountDownLatch(1);
        try (TestDecoder video = new TestDecoder(); TestDecoder background = new TestDecoder()) {
            background.setBackground();
            assertFalse(DecoderThreads.INSTANCE.hasBusyDecoders());
            background.start(1, worker -> await(taskEnds));
            assertFalse(DecoderThreads.INSTANCE.hasBusyDecoders());
            video.start(2, worker -> await(taskEnds));
            assertTrue(DecoderThreads.INSTANCE.hasBusyDecoders());
            taskEnds.countDown();
            // The end of the frame comes a moment after its last task
            for (long end = System.nanoTime() + 4_000_000_000L; DecoderThreads.INSTANCE.hasBusyDecoders() && (System.nanoTime() < end);) Thread.sleep(1L);
            assertFalse(DecoderThreads.INSTANCE.hasBusyDecoders());
        }
    }

    @Test
    void onlyFramesOfNormalDecodersCountAsStarted() {
        long before = DecoderThreads.INSTANCE.getStartedFrames();
        CountDownLatch done = new CountDownLatch(3);
        try (TestDecoder video = new TestDecoder(); TestDecoder background = new TestDecoder()) {
            background.setBackground();
            background.start(1, worker -> done.countDown());
            video.start(1, worker -> done.countDown());
            video.start(1, worker -> done.countDown());
            await(done);
        }
        assertEquals(before + 2L, DecoderThreads.INSTANCE.getStartedFrames());
    }

}
