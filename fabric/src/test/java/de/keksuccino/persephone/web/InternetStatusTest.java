package de.keksuccino.persephone.web;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.function.Executable;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Timeout(10)
class InternetStatusTest {

    private static final Duration LONG = Duration.ofHours(1L);
    private volatile boolean connected = true;
    private final AtomicInteger checks = new AtomicInteger();

    private volatile Executable beforeCheck = () -> {};

    private boolean checkConnection() {
        assertDoesNotThrow(this.beforeCheck);
        this.checks.incrementAndGet();
        return this.connected;
    }

    @Test
    void neverBlocksAndStartsByItself() throws Exception {
        CountDownLatch answer = new CountDownLatch(1);
        InternetStatus status = new InternetStatus(() -> {
            try {
                answer.await();
            } catch (InterruptedException ignored) {
                return false;
            }
            return true;
        }, LONG, LONG);
        assertFalse(status.isRunning());
        assertFalse(status.getStatus());
        assertTrue(status.isRunning());
        answer.countDown();
        while (!status.getStatus()) Thread.sleep(1L);
    }

    @Test
    void checksRightAwayIfAsked() throws Exception {
        InternetStatus status = new InternetStatus(this::checkConnection, LONG, LONG);
        assertTrue(status.requestCheck().get());
        assertTrue(status.getStatus());
        this.connected = false;
        assertFalse(status.requestCheck().get());
        assertFalse(status.getStatus());
        assertEquals(2, this.checks.get());
    }

    @Test
    void tellsListenersAboutChanges() throws Exception {
        InternetStatus status = new InternetStatus(this::checkConnection, LONG, LONG);
        status.requestCheck().get();
        List<Boolean> events = new CopyOnWriteArrayList<>();
        Consumer<Boolean> listener = events::add;
        status.add(Runnable::run, listener);
        status.add(Runnable::run, event -> { throw new IllegalStateException("Expected"); });
        status.requestCheck().get();
        this.connected = false;
        status.requestCheck().get();
        status.requestCheck().get();
        assertEquals(List.of(true, false), events);
        status.remove(listener);
        this.connected = true;
        status.requestCheck().get();
        assertEquals(2, events.size());
    }

    @Test
    void stopsWhenNobodyNeedsIt() throws Exception {
        InternetStatus status = new InternetStatus(this::checkConnection, Duration.ofMillis(5L), Duration.ofMillis(50L));
        status.getStatus();
        while (status.isRunning()) Thread.sleep(1L);
        assertTrue(this.checks.get() > 1);
        int checksBefore = this.checks.get();
        CompletableFuture<Boolean> result = status.requestCheck();
        assertTrue(result.get());
        assertTrue(this.checks.get() > checksBefore);
        Consumer<Boolean> listener = event -> {};
        status.add(Runnable::run, listener);
        Thread.sleep(150L);
        assertTrue(status.isRunning(), "Listeners always need the status");
        status.remove(listener);
        while (status.isRunning()) Thread.sleep(1L);
    }

    /** The last status could be hours old, so nothing may use it anymore. */
    @Test
    void theStatusIsUnknownUntilTheFirstCheckAfterABreak() throws Exception {
        InternetStatus status = new InternetStatus(this::checkConnection, Duration.ofMillis(5L), Duration.ofMillis(50L));
        assertFalse(status.hasStatus());
        assertTrue(status.requestCheck().get());
        assertTrue(status.hasStatus());
        while (status.isRunning()) Thread.sleep(1L);
        CountDownLatch answer = new CountDownLatch(1);
        this.beforeCheck = answer::await;
        assertFalse(status.getStatus());
        assertFalse(status.hasStatus());
        answer.countDown();
        assertTrue(status.requestCheck().get());
        assertTrue(status.hasStatus());
    }

    @Test
    void brokenListenersDoNotStopTheStatus() throws Exception {
        InternetStatus status = new InternetStatus(this::checkConnection, LONG, LONG);
        List<Boolean> events = new CopyOnWriteArrayList<>();
        status.add(Runnable::run, event -> { throw new NoSuchMethodError("Expected"); });
        status.add(Runnable::run, events::add);
        assertTrue(status.requestCheck().get());
        assertTrue(status.requestCheck().get());
        assertEquals(List.of(true), events);
    }

}
