package de.keksuccino.persephone.threading;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Timeout(10)
class ClientExecutorTest {

    private final ClientExecutor executor = new ClientExecutor(TimeUnit.MILLISECONDS.toNanos(1L), true);
    private final ClientExecutor tickExecutor = new ClientExecutor(Long.MAX_VALUE, false);

    @Test
    void runsTasksInOrderAndSurvivesFailures() {
        List<String> results = new ArrayList<>();
        this.tickExecutor.execute(() -> { throw new IllegalStateException("Expected"); });
        this.tickExecutor.execute(() -> results.add("first"));
        this.tickExecutor.execute(() -> results.add("second"));
        assertTrue(results.isEmpty());
        this.tickExecutor.runTasks();
        assertEquals(List.of("first", "second"), results);
    }

    @Test
    void endlessTasksDoNotFreezeTheGame() {
        AtomicInteger count = new AtomicInteger();
        SerialExecutor serialExecutor = new SerialExecutor(this.executor);
        Runnable endless = new Runnable() {

            @Override
            public void run() {
                count.incrementAndGet();
                serialExecutor.execute(this);
            }

        };
        serialExecutor.execute(endless);
        this.executor.runTasks();
        int countAfterFirstFrame = count.get();
        assertTrue(countAfterFirstFrame > 0);
        this.executor.runTasks();
        assertTrue(count.get() > countAfterFirstFrame);
    }

    @Test
    void tasksCanCountTicks() {
        List<String> results = new ArrayList<>();
        this.tickExecutor.execute(() -> {
            results.add("first");
            this.tickExecutor.execute(() -> results.add("next tick"));
        });
        this.tickExecutor.execute(() -> results.add("second"));
        this.tickExecutor.runTasks();
        assertEquals(List.of("first", "second"), results);
        this.tickExecutor.runTasks();
        assertEquals(List.of("first", "second", "next tick"), results);
    }

    @Test
    void nestedTicksKeepTheOrder() {
        List<String> results = new ArrayList<>();
        this.tickExecutor.execute(() -> {
            results.add("first");
            this.tickExecutor.execute(() -> results.add("third"));
            this.tickExecutor.runTasks();
        });
        this.tickExecutor.execute(() -> results.add("second"));
        this.tickExecutor.runTasks();
        this.tickExecutor.runTasks();
        assertEquals(List.of("first", "second", "third"), results);
    }

    @Test
    void everyTaskRunsExactlyOnce() throws InterruptedException {
        int threads = 4;
        int tasksPerThread = 10_000;
        // Only this thread runs the tasks, so the counter needs no synchronization
        int[] runs = new int[threads * tasksPerThread];
        CountDownLatch done = new CountDownLatch(threads);
        for (int thread = 0; thread < threads; thread++) {
            int firstTask = thread * tasksPerThread;
            Thread.startVirtualThread(() -> {
                for (int task = firstTask; task < (firstTask + tasksPerThread); task++) {
                    int index = task;
                    this.tickExecutor.execute(() -> runs[index]++);
                }
                done.countDown();
            });
        }
        while (done.getCount() > 0L) {
            this.tickExecutor.runTasks();
        }
        this.tickExecutor.runTasks();
        for (int count : runs) {
            assertEquals(1, count);
        }
    }

}
