package de.keksuccino.persephone.media.image;

import org.jetbrains.annotations.NotNull;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Holds a thread in the middle of a read until the test opens the gate, like a slow disk. Interrupts don't let the thread pass, because reads of files don't stop for them either.
 */
public final class ReadGate {

    /** How long tests wait for other threads before they fail, so a broken test never hangs. */
    public static final long TIMEOUT_SECONDS = 10L;

    private final CountDownLatch reached = new CountDownLatch(1);
    private final CountDownLatch opened = new CountDownLatch(1);

    /**
     * Waits until the test opens the gate.
     */
    public void pass() {
        this.reached.countDown();
        boolean interrupted = false;
        try {
            while (true) {
                try {
                    if (!this.opened.await(TIMEOUT_SECONDS, TimeUnit.SECONDS)) throw new IllegalStateException("The test never opened the read gate");
                    return;
                } catch (InterruptedException ex) {
                    interrupted = true;
                }
            }
        } finally {
            if (interrupted) Thread.currentThread().interrupt();
        }
    }

    /**
     * Waits until a thread waits at the gate.
     */
    public void awaitReached() throws InterruptedException {
        assertTrue(this.reached.await(TIMEOUT_SECONDS, TimeUnit.SECONDS), "No thread reached the read gate");
    }

    public void open() {
        this.opened.countDown();
    }

    /**
     * Waits for the thread to finish and fails if it doesn't.
     */
    public static void join(@NotNull Thread thread) throws InterruptedException {
        thread.join(TimeUnit.SECONDS.toMillis(TIMEOUT_SECONDS));
        assertFalse(thread.isAlive(), "The thread " + thread.getName() + " didn't finish");
    }

}
