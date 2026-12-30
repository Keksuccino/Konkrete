package de.keksuccino.persephone.media.video.decoder.job;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Checks what {@link DecoderThreads} promises about background decoders, with decoders whose tasks only run some code of the test.
 */
@Timeout(20)
class BackgroundDecoderTest {

    @Test
    void onlyOneTaskRunsAtATime() throws InterruptedException {
        AtomicInteger running = new AtomicInteger();
        AtomicInteger mostRunning = new AtomicInteger();
        CountDownLatch done = new CountDownLatch(200);
        try (TestDecoder first = background(); TestDecoder second = background()) {
            for (TestDecoder decoder : new TestDecoder[]{first, second}) {
                decoder.start(100, worker -> {
                    mostRunning.accumulateAndGet(running.incrementAndGet(), Math::max);
                    for (long end = System.nanoTime() + 20_000L; System.nanoTime() < end;) Thread.onSpinWait();
                    running.decrementAndGet();
                    done.countDown();
                });
            }
            await(done);
        }
        assertEquals(1, mostRunning.get());
    }

    /** All threads need the same lock. One with a low priority can get stopped for seconds while it has the lock, and then all videos stand still. */
    @Test
    void noTaskRunsWithALowPriority() throws InterruptedException {
        Set<Integer> priorities = ConcurrentHashMap.newKeySet();
        CountDownLatch done = new CountDownLatch(40);
        try (TestDecoder background = background(); TestDecoder video = new TestDecoder()) {
            for (TestDecoder decoder : new TestDecoder[]{background, video}) {
                decoder.start(20, worker -> {
                    priorities.add(Thread.currentThread().getPriority());
                    done.countDown();
                });
            }
            await(done);
        }
        assertEquals(Set.of(Thread.NORM_PRIORITY), priorities);
    }

    @Test
    void nothingStartsWhileANormalDecoderHasWork() throws InterruptedException {
        assumeTrue(DecoderThreads.INSTANCE.getMaxThreads() > 1);
        CountDownLatch videoRuns = new CountDownLatch(1);
        CountDownLatch videoEnds = new CountDownLatch(1);
        AtomicInteger backgroundTasks = new AtomicInteger();
        CountDownLatch done = new CountDownLatch(10);
        try (TestDecoder video = new TestDecoder(); TestDecoder background = background()) {
            video.start(1, worker -> {
                videoRuns.countDown();
                await(videoEnds);
            });
            await(videoRuns);
            background.start(10, worker -> {
                backgroundTasks.incrementAndGet();
                done.countDown();
            });
            // Every one of them makes another thread look for work, before and after its task
            for (int i = 0; i < 20; i++) {
                CountDownLatch otherTask = new CountDownLatch(1);
                video.start(1, worker -> otherTask.countDown());
                await(otherTask);
            }
            assertEquals(0, backgroundTasks.get());
            videoEnds.countDown();
            await(done);
        }
    }

    @Test
    void videosUseTheOtherThreadsWhileATaskStillRuns() throws InterruptedException {
        assumeTrue(DecoderThreads.INSTANCE.getMaxThreads() > 1);
        CountDownLatch backgroundRuns = new CountDownLatch(1);
        CountDownLatch backgroundEnds = new CountDownLatch(1);
        CountDownLatch videoDone = new CountDownLatch(5);
        try (TestDecoder background = background(); TestDecoder video = new TestDecoder()) {
            background.start(1, worker -> {
                backgroundRuns.countDown();
                await(backgroundEnds);
            });
            await(backgroundRuns);
            video.start(5, worker -> videoDone.countDown());
            await(videoDone);
            backgroundEnds.countDown();
        }
    }

    @Test
    void closingDuringATaskKeepsItsScratchObjectsAndLetsTheNextDecoderStart() throws InterruptedException {
        CountDownLatch firstRuns = new CountDownLatch(1);
        CountDownLatch firstIsClosed = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(2);
        Object[] tools = new Object[3];
        TestDecoder first = background();
        first.start(1, worker -> {
            tools[0] = worker.getTools(Object.class, Object::new);
            firstRuns.countDown();
            await(firstIsClosed);
            tools[1] = worker.getTools(Object.class, Object::new);
            done.countDown();
        });
        await(firstRuns);
        first.close();
        firstIsClosed.countDown();
        // The first task has to be completely over, otherwise both decoders overlap and share their objects
        for (long end = System.nanoTime() + 10_000_000_000L; !hasNoBackgroundTools() && (System.nanoTime() < end);) Thread.onSpinWait();
        try (TestDecoder second = background()) {
            second.start(1, worker -> {
                tools[2] = worker.getTools(Object.class, Object::new);
                done.countDown();
            });
            await(done);
        }
        assertSame(tools[0], tools[1]);
        assertNotSame(tools[0], tools[2]);
    }

    @NotNull
    private static TestDecoder background() {
        TestDecoder decoder = new TestDecoder();
        decoder.setBackground();
        return decoder;
    }

    private static boolean hasNoBackgroundTools() {
        DecoderThreads.INSTANCE.lock.lock();
        try {
            return DecoderThreads.INSTANCE.backgroundTools.isEmpty();
        } finally {
            DecoderThreads.INSTANCE.lock.unlock();
        }
    }

    private static void await(@NotNull CountDownLatch latch) {
        try {
            assertTrue(latch.await(10L, TimeUnit.SECONDS));
        } catch (InterruptedException ex) {
            throw new IllegalStateException(ex);
        }
    }

}
