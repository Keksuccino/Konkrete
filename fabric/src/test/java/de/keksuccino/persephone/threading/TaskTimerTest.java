package de.keksuccino.persephone.threading;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Timeout(10)
class TaskTimerTest {

    private final FakeClock clock = new FakeClock();
    /** Tasks that wait for the main thread. */
    private final ArrayDeque<Runnable> mainThread = new ArrayDeque<>();
    private final TaskTimer timer = new TaskTimer(this.mainThread::add, this.clock);
    /** When the task ran, in seconds. */
    private final List<Long> runs = new ArrayList<>();

    private void recordRun() {
        this.runs.add(Duration.ofNanos(this.clock.now).toSeconds());
    }

    private void passSeconds(long seconds) {
        this.clock.pass(Duration.ofSeconds(seconds));
    }

    private void runMainThread() {
        for (int i = this.mainThread.size(); i > 0; i--) {
            this.mainThread.remove().run();
        }
    }

    private void passSecondsWithFreeMainThread(long seconds) {
        for (int i = 0; i < seconds; i++) {
            this.passSeconds(1L);
            this.runMainThread();
        }
    }

    @Test
    void delayedTasksRunOnce() {
        ScheduledTask task = this.timer.runLater(Duration.ofSeconds(5L), this::recordRun);
        this.passSecondsWithFreeMainThread(4L);
        assertFalse(task.isDone());
        this.passSecondsWithFreeMainThread(20L);
        assertEquals(List.of(5L), this.runs);
        assertTrue(task.isDone());
        task.cancel();
        assertFalse(task.isCancelled(), "It already ran, so there was nothing left to cancel");
    }

    @Test
    void cancelledTasksNeverRunAndDoNotStayInTheTimer() {
        ScheduledTask task = this.timer.runLater(Duration.ofDays(1L), this::recordRun);
        task.cancel();
        assertTrue(task.isCancelled());
        assertTrue(task.isDone());
        assertTrue(this.clock.waiting.stream().allMatch(waiting -> waiting.future.isCancelled()));
        this.clock.pass(Duration.ofDays(2L));
        this.runMainThread();
        assertTrue(this.runs.isEmpty());
    }

    @Test
    void tasksCanGetCancelledWhileTheyWaitForTheMainThread() {
        ScheduledTask delayed = this.timer.runLater(Duration.ZERO, this::recordRun);
        ScheduledTask repeated = this.timer.runRepeatedly(Duration.ZERO, Duration.ofSeconds(1L), this::recordRun);
        this.passSeconds(0L);
        assertEquals(2, this.mainThread.size());
        delayed.cancel();
        repeated.cancel();
        this.passSecondsWithFreeMainThread(5L);
        assertTrue(this.runs.isEmpty());
    }

    @Test
    void repeatedTasksKeepTheirInterval() {
        this.timer.runRepeatedly(Duration.ofSeconds(3L), Duration.ofSeconds(10L), this::recordRun);
        this.passSecondsWithFreeMainThread(12L);
        // The run at 13 comes 4 seconds too late, which must not move the ones after it
        this.passSeconds(5L);
        this.passSecondsWithFreeMainThread(17L);
        assertEquals(List.of(3L, 18L, 23L, 33L), this.runs);
    }

    @Test
    void repeatedTasksSkipMissedTurns() {
        this.timer.runRepeatedly(Duration.ZERO, Duration.ofSeconds(1L), this::recordRun);
        this.passSeconds(100L);
        assertEquals(1, this.mainThread.size());
        this.passSecondsWithFreeMainThread(3L);
        // One run for all turns until 101, and then the normal interval again
        assertEquals(List.of(101L, 102L, 103L), this.runs);
    }

    @Test
    void pausesStartAfterTheTaskIsDone() {
        this.timer.runWithPauses(Duration.ZERO, Duration.ofSeconds(10L), () -> {
            this.recordRun();
            this.passSeconds(25L);
        });
        this.passSeconds(0L);
        this.runMainThread();
        this.passSeconds(9L);
        assertTrue(this.mainThread.isEmpty());
        this.passSeconds(1L);
        this.runMainThread();
        assertEquals(List.of(0L, 35L), this.runs);
    }

    @Test
    void repeatedTasksCanCancelThemselves() {
        this.timer.runRepeatedly(Duration.ZERO, Duration.ofSeconds(1L), task -> {
            this.recordRun();
            if (this.runs.size() == 3) task.cancel();
        });
        this.passSecondsWithFreeMainThread(10L);
        assertEquals(3, this.runs.size());
    }

    @Test
    void failedTasksRunAgain() {
        this.timer.runRepeatedly(Duration.ZERO, Duration.ofSeconds(1L), () -> {
            this.recordRun();
            if (this.runs.size() == 1) throw new IllegalStateException("Expected");
            throw new NoClassDefFoundError("Expected");
        });
        this.passSecondsWithFreeMainThread(5L);
        assertEquals(5, this.runs.size());
    }

    @Test
    void rejectedTasksAreCancelled() {
        TaskTimer rejecting = new TaskTimer(task -> { throw new RejectedExecutionException("Expected"); }, this.clock);
        ScheduledTask task = rejecting.runRepeatedly(Duration.ZERO, Duration.ofSeconds(1L), this::recordRun);
        this.passSeconds(0L);
        assertTrue(task.isCancelled());
        this.clock.stopped = true;
        assertTrue(this.timer.runLater(Duration.ZERO, this::recordRun).isCancelled());
    }

    @Test
    void acceptsAllDelaysButNoEndlessLoops() {
        this.timer.runLater(Duration.ofSeconds(-5L), this::recordRun);
        this.timer.runLater(Duration.ofSeconds(Long.MAX_VALUE), this::recordRun);
        this.passSecondsWithFreeMainThread(1L);
        assertEquals(1, this.runs.size());
        assertThrows(IllegalArgumentException.class, () -> this.timer.runRepeatedly(Duration.ZERO, Duration.ZERO, this::recordRun));
        assertThrows(IllegalArgumentException.class, () -> this.timer.runWithPauses(Duration.ZERO, Duration.ofSeconds(-1L), this::recordRun));
    }

    @Test
    void everyBackgroundTaskRunsExactlyOnce() throws InterruptedException {
        int threads = 4;
        int tasksPerThread = 2_500;
        CountDownLatch done = new CountDownLatch(threads * tasksPerThread);
        AtomicInteger runs = new AtomicInteger();
        for (int i = 0; i < threads; i++) {
            Thread.startVirtualThread(() -> {
                for (int task = 0; task < tasksPerThread; task++) {
                    TaskTimer.BACKGROUND.runLater(Duration.ZERO, () -> {
                        runs.incrementAndGet();
                        done.countDown();
                    });
                }
            });
        }
        done.await();
        assertEquals(threads * tasksPerThread, runs.get());
    }

    @Test
    void waitingBackgroundTasksDoNotBlockOthers() throws InterruptedException {
        CountDownLatch release = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(100);
        for (int i = 0; i < 100; i++) {
            TaskTimer.BACKGROUND.runLater(Duration.ZERO, () -> {
                try {
                    release.await();
                    done.countDown();
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                }
            });
        }
        TaskTimer.BACKGROUND.runLater(Duration.ofMillis(1L), release::countDown);
        done.await();
    }

    /** Runs the tasks in the thread that moves the time. */
    private static final class FakeClock implements TaskTimer.Clock {

        private final List<Waiting> waiting = new ArrayList<>();
        private long now = 0L;
        private boolean stopped = false;

        @Override
        public long nanoTime() {
            return this.now;
        }

        @Override
        public @NotNull Future<?> schedule(@NotNull Runnable task, long delayNanos) {
            if (this.stopped) throw new RejectedExecutionException("Expected");
            Waiting entry = new Waiting(task, delayNanos, this.now, new CompletableFuture<>());
            this.waiting.add(entry);
            return entry.future;
        }

        private void pass(@NotNull Duration duration) {
            long end = this.now + duration.toNanos();
            while (true) {
                Waiting next = this.waiting.stream().filter(entry -> entry.remaining(end) <= 0L).min(Comparator.comparingLong(entry -> entry.remaining(end))).orElse(null);
                if (next == null) break;
                this.waiting.remove(next);
                this.now = Math.max(this.now, next.start + next.delay);
                if (!next.future.isCancelled()) next.task.run();
            }
            this.now = Math.max(this.now, end);
        }

        private record Waiting(@NotNull Runnable task, long delay, long start, @NotNull CompletableFuture<Void> future) {

            /** Avoids adding the delay to the start, because that overflows with extremely long delays. */
            private long remaining(long time) {
                return this.delay - (time - this.start);
            }

        }

    }

}
