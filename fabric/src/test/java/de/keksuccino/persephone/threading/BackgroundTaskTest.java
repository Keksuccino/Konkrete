package de.keksuccino.persephone.threading;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import java.io.IOException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Timeout(10)
class BackgroundTaskTest {

    @Test
    void runsInANamedBackgroundThread() throws Exception {
        Thread thread = BackgroundTask.start("Test-Task", Thread::currentThread).get();
        assertEquals("Test-Task", thread.getName());
        assertTrue(thread.isDaemon());
    }

    @Test
    void failsWithTheExceptionOfTheWork() {
        BackgroundTask<Object> task = BackgroundTask.start("Test-Task", () -> { throw new IOException("Expected"); });
        assertInstanceOf(IOException.class, assertThrows(ExecutionException.class, task::get).getCause());
    }

    @Test
    void cancellingAndTimeoutsStopTheWork() throws Exception {
        for (boolean timeout : new boolean[] {false, true}) {
            CountDownLatch started = new CountDownLatch(1);
            CompletableFuture<Boolean> interrupted = new CompletableFuture<>();
            BackgroundTask<Object> task = BackgroundTask.start("Test-Task", () -> {
                started.countDown();
                try {
                    new CountDownLatch(1).await();
                } catch (InterruptedException ex) {
                    interrupted.complete(true);
                }
                return "Nobody needs this";
            });
            started.await();
            if (timeout) {
                task.orTimeout(1L, TimeUnit.MILLISECONDS);
            } else {
                task.cancel(true);
            }
            assertTrue(interrupted.get());
            assertTrue(task.isCompletedExceptionally());
        }
    }

}
