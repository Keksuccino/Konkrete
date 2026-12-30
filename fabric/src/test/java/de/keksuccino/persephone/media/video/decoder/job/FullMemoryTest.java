package de.keksuccino.persephone.media.video.decoder.job;

import de.keksuccino.persephone.media.video.VideoFormatException;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The memory of the game can be full for a moment because of something completely different. That may cost some frames, but never a thread, and later frames have to work again.
 */
@Timeout(20)
class FullMemoryTest {

    private static final int THREADS = DecoderThreads.INSTANCE.getMaxThreads();

    /**
     * Every task waits until all threads have one, so this fails if a single thread is missing.
     *
     * @return The scratch objects of all threads.
     */
    @NotNull
    private static Set<Object> assertAllThreadsWork(@NotNull TestDecoder decoder) throws InterruptedException {
        Set<Object> tools = Collections.synchronizedSet(Collections.newSetFromMap(new IdentityHashMap<>()));
        CountDownLatch running = new CountDownLatch(THREADS);
        CountDownLatch done = new CountDownLatch(THREADS);
        decoder.start(THREADS, worker -> {
            tools.add(worker.getTools(Object.class, Object::new));
            running.countDown();
            try {
                assertTrue(running.await(5L, TimeUnit.SECONDS));
            } catch (InterruptedException ex) {
                throw new IllegalStateException(ex);
            }
            done.countDown();
        });
        assertTrue(done.await(5L, TimeUnit.SECONDS));
        return tools;
    }

    @ParameterizedTest
    @EnumSource(TestDecoder.Failure.class)
    void noThreadEndsAndNoFrameBlocksTheVideo(@NotNull TestDecoder.Failure failure) throws Exception {
        try (TestDecoder decoder = new TestDecoder()) {
            // Only a few frames can be in the works, so this waits forever if one of them never ends
            for (int i = 0; i < (3 * THREADS); i++) decoder.start(3, failure, worker -> {});
            while (DecoderThreads.INSTANCE.hasBusyDecoders()) Thread.sleep(1L);
            VideoFormatException problem = assertThrows(VideoFormatException.class, () -> decoder.submit(new byte[0], 0, 0, 0L));
            assertSame(VideoFormatException.Problem.BROKEN_DATA, problem.getProblem());
            assertInstanceOf(OutOfMemoryError.class, problem.getCause());
            assertEquals(THREADS, assertAllThreadsWork(decoder).size());
            // Closing a decoder must not wait for frames that fail right now
            decoder.start(3, failure, worker -> {});
        }
        try (TestDecoder next = new TestDecoder()) {
            assertAllThreadsWork(next);
        }
    }

    /** Several arrays often grow together, and after an error in between, only some of them have the new size. */
    @Test
    void nobodyUsesObjectsThatCouldBeHalfGrown() throws Exception {
        try (TestDecoder decoder = new TestDecoder()) {
            Set<Object> before = assertAllThreadsWork(decoder);
            Object[] brokenTools = new Object[1];
            TestDecoder.TestJob broken = decoder.start(1, TestDecoder.Failure.RUN, worker -> brokenTools[0] = worker.getTools(Object.class, Object::new));
            while (DecoderThreads.INSTANCE.hasBusyDecoders()) Thread.sleep(1L);
            assertTrue(before.contains(brokenTools[0]));
            Set<Object> after = assertAllThreadsWork(decoder);
            assertFalse(after.contains(brokenTools[0]));
            before.remove(brokenTools[0]);
            // The other threads had no problem
            assertTrue(after.containsAll(before));
            for (int i = 0; i < 10; i++) assertNotSame(broken, decoder.start(1, null, worker -> {}));
        }
    }

}
