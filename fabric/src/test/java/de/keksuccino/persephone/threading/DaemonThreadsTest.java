package de.keksuccino.persephone.threading;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Timeout(10)
class DaemonThreadsTest {

    @Test
    void threadsAreDaemonsWithTheirOwnName() throws Exception {
        CompletableFuture<Thread> running = new CompletableFuture<>();
        Thread first = DaemonThreads.start("Test-Thread", () -> running.complete(Thread.currentThread()));
        Thread second = DaemonThreads.start("Test-Thread", () -> {});
        assertSame(first, running.get());
        assertTrue(first.isDaemon());
        assertTrue(first.getName().startsWith("Test-Thread-"));
        assertNotEquals(first.getName(), second.getName());
    }

    @Test
    void threadsDoNotInheritTheHighPriorityOfTheRenderThread() throws Exception {
        CompletableFuture<Integer> started = new CompletableFuture<>();
        CompletableFuture<Integer> pooled = new CompletableFuture<>();
        ScheduledExecutorService pool = DaemonThreads.newPool("Test-Pool", 1);
        Thread renderThread = new Thread(() -> {
            DaemonThreads.start("Test-Thread", () -> started.complete(Thread.currentThread().getPriority()));
            pool.execute(() -> pooled.complete(Thread.currentThread().getPriority()));
        });
        renderThread.setPriority(Thread.MAX_PRIORITY);
        renderThread.start();
        assertEquals(Thread.NORM_PRIORITY, started.get());
        assertEquals(Thread.NORM_PRIORITY, pooled.get());
        pool.shutdownNow();
    }

    @Test
    void poolsUseDaemonThreadsAndSurviveFailures() throws Exception {
        ScheduledExecutorService pool = DaemonThreads.newPool("Test-Pool", 1);
        pool.execute(() -> { throw new IllegalStateException("Expected"); });
        Thread thread = pool.schedule(Thread::currentThread, 1L, TimeUnit.MILLISECONDS).get();
        assertTrue(thread.isDaemon());
        assertTrue(thread.getName().startsWith("Test-Pool-"));
        pool.shutdownNow();
        assertTrue(pool.awaitTermination(5L, TimeUnit.SECONDS));
    }

    @Test
    void shuttingDownPoolsDropsDelayedTasksAndInterruptsRunningOnes() throws Exception {
        ScheduledExecutorService pool = DaemonThreads.newPool("Test-Pool", 1);
        CountDownLatch started = new CountDownLatch(1);
        CompletableFuture<Boolean> interrupted = new CompletableFuture<>();
        pool.execute(() -> {
            started.countDown();
            try {
                new CountDownLatch(1).await();
            } catch (InterruptedException ex) {
                interrupted.complete(true);
            }
        });
        CompletableFuture<Void> delayed = new CompletableFuture<>();
        pool.schedule(() -> delayed.complete(null), 1L, TimeUnit.HOURS);
        started.await();
        pool.shutdownNow();
        assertTrue(interrupted.get());
        assertTrue(pool.awaitTermination(5L, TimeUnit.SECONDS));
        assertFalse(delayed.isDone());
    }

}
