package de.keksuccino.persephone.threading;

import de.keksuccino.persephone.threading.RefreshingCache.State;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import java.io.IOException;
import java.time.Duration;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Timeout(10)
class RefreshingCacheTest {

    private final AtomicLong clock = new AtomicLong();
    private final AtomicInteger loads = new AtomicInteger();
    private volatile IOException failure = null;

    private RefreshingCache.Builder<String, String> builder() {
        return RefreshingCache.<String, String>builder("Test-Cache", (key, previous) -> {
            if (this.failure != null) throw this.failure;
            return key + this.loads.incrementAndGet();
        }).clock(this.clock::get).refreshAfter(Duration.ofSeconds(10L)).retryAfter(Duration.ofSeconds(5L));
    }

    private void passSeconds(long seconds) {
        this.clock.addAndGet(Duration.ofSeconds(seconds).toNanos());
    }

    @Test
    void loadsOnceAndRefreshesOldValues() throws Exception {
        RefreshingCache<String, String> cache = this.builder().build();
        assertEquals(State.UNKNOWN, cache.getState("a"));
        assertNull(cache.getIfLoaded("a"));
        assertNull(cache.get("a"));
        assertEquals("a1", cache.load("a").get());
        // Has to be there as soon as the future is done
        assertEquals("a1", cache.getIfLoaded("a"));
        assertEquals(State.LOADED, cache.getState("a"));
        this.passSeconds(9L);
        assertEquals("a1", cache.load("a").get());
        this.passSeconds(1L);
        assertEquals("a1", cache.get("a"), "The old value stays until the new one is there");
        assertEquals("a2", cache.load("a").get());
        assertEquals("a3", cache.refresh("a").get());
        assertEquals("b4", cache.load("b").get());
    }

    @Test
    void valuesCanHaveTheirOwnAge() throws Exception {
        RefreshingCache<String, String> cache = this.builder().refreshAfter((key, value) -> key.equals("endless") ? ChronoUnit.FOREVER.getDuration() : Duration.ofSeconds(value.endsWith("2") ? 3L : 20L)).build();
        assertEquals("endless1", cache.load("endless").get());
        assertEquals("a2", cache.load("a").get());
        this.passSeconds(2L);
        assertEquals("a2", cache.load("a").get());
        this.passSeconds(1L);
        assertEquals("a3", cache.load("a").get());
        this.passSeconds(19L);
        assertEquals("a3", cache.load("a").get());
        this.passSeconds(Duration.ofDays(1000L).toSeconds());
        assertEquals("a4", cache.load("a").get());
        assertEquals("endless1", cache.load("endless").get());
    }

    @Test
    void keepsOldValuesIfLoadingFails() throws Exception {
        List<Exception> failures = Collections.synchronizedList(new ArrayList<>());
        RefreshingCache<String, String> cache = this.builder().onFailure((key, ex) -> failures.add(ex)).build();
        assertEquals("a1", cache.load("a").get());
        this.passSeconds(10L);
        this.failure = new IOException("Expected");
        assertSame(this.failure, assertThrows(ExecutionException.class, () -> cache.load("a").get()).getCause());
        assertEquals("a1", cache.get("a"));
        assertEquals(State.LOADED, cache.getState("a"));
        assertSame(this.failure, cache.getFailure("a"));
        assertInstanceOf(IOException.class, assertThrows(ExecutionException.class, () -> cache.load("b").get()).getCause());
        assertEquals(State.FAILED, cache.getState("b"));
        IOException expected = this.failure;
        this.failure = null;
        // Doesn't try it again right away
        assertThrows(ExecutionException.class, () -> cache.load("a").get());
        assertEquals(1, this.loads.get());
        this.passSeconds(5L);
        assertEquals("a2", cache.load("a").get());
        assertNull(cache.getFailure("a"));
        while (failures.size() < 2) Thread.onSpinWait();
        assertEquals(List.of(expected, expected), failures);
    }

    @Test
    void forgetsTheValuesNobodyUses() throws Exception {
        RefreshingCache<String, String> cache = this.builder().maxEntries(2).build();
        cache.load("a").get();
        cache.load("b").get();
        cache.get("a");
        cache.load("c").get();
        assertEquals(3, cache.size(), "Values that got used right now have to stay, even if there are too many");
        cache.remove("c");
        this.passSeconds(8L);
        cache.getIfLoaded("a");
        this.passSeconds(8L);
        cache.load("c").get();
        assertEquals(2, cache.size());
        assertNull(cache.getIfLoaded("b"));
        assertEquals("a1", cache.getIfLoaded("a"));
        cache.remove("a");
        assertNull(cache.getIfLoaded("a"));
    }

    /** Otherwise, something would use a really old value as if it was a new one. */
    @Test
    void forgetsOldValuesAfterABreak() throws Exception {
        List<String> removedValues = Collections.synchronizedList(new ArrayList<>());
        RefreshingCache<String, String> cache = this.builder().forgetUnusedAfter(Duration.ofSeconds(60L)).onRemoved((key, value) -> removedValues.add(value)).build();
        assertEquals("a1", cache.load("a").get());
        // Every use counts, no matter how old the value is
        for (int i = 0; i < 3; i++) {
            this.passSeconds(59L);
            assertEquals("a1", cache.getIfLoaded("a"));
        }
        this.passSeconds(60L);
        assertEquals(State.UNKNOWN, cache.getState("a"));
        assertNull(cache.getIfLoaded("a"));
        assertNull(cache.getFailure("a"));
        assertNull(cache.get("a"));
        assertEquals(List.of("a1"), removedValues);
        assertEquals("a2", cache.load("a").get());
        assertEquals("a2", cache.getIfLoaded("a"));
        assertEquals(1, cache.size());
    }

    /** Values that take longer than the limit would never arrive otherwise. */
    @Test
    void neverForgetsValuesThatJustLoaded() throws Exception {
        CountDownLatch finish = new CountDownLatch(1);
        RefreshingCache<String, String> cache = RefreshingCache.<String, String>builder("Test-Cache", (key, previous) -> {
            finish.await();
            return key;
        }).clock(this.clock::get).forgetUnusedAfter(Duration.ofSeconds(60L)).build();
        CompletableFuture<String> loading = cache.load("a");
        this.passSeconds(100L);
        assertEquals(State.LOADING, cache.getState("a"));
        finish.countDown();
        assertEquals("a", loading.get());
        assertEquals("a", cache.get("a"));
    }

    @Test
    void clearingStopsRunningLoads() throws Exception {
        CountDownLatch started = new CountDownLatch(1);
        CompletableFuture<Boolean> interrupted = new CompletableFuture<>();
        List<Exception> failures = Collections.synchronizedList(new ArrayList<>());
        RefreshingCache<String, String> cache = RefreshingCache.<String, String>builder("Test-Cache", (key, previous) -> {
            started.countDown();
            try {
                new CountDownLatch(1).await();
                return key;
            } catch (InterruptedException ex) {
                interrupted.complete(true);
                throw ex;
            }
        }).onFailure((key, ex) -> failures.add(ex)).build();
        CompletableFuture<String> loading = cache.load("a");
        started.await();
        assertEquals(State.LOADING, cache.getState("a"));
        cache.clear();
        assertTrue(interrupted.get());
        assertThrows(Exception.class, loading::get);
        assertEquals(State.UNKNOWN, cache.getState("a"));
        assertTrue(failures.isEmpty());
    }

    @Test
    void limitsParallelLoads() throws Exception {
        AtomicInteger running = new AtomicInteger();
        AtomicInteger maxRunning = new AtomicInteger();
        Semaphore permits = new Semaphore(0);
        RefreshingCache<Integer, Integer> cache = RefreshingCache.<Integer, Integer>builder("Test-Cache", (key, previous) -> {
            maxRunning.accumulateAndGet(running.incrementAndGet(), Math::max);
            permits.acquire();
            running.decrementAndGet();
            return key;
        }).maxParallelLoads(2).build();
        List<CompletableFuture<Integer>> futures = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            futures.add(cache.load(i));
        }
        permits.release(6);
        CompletableFuture.allOf(futures.toArray(CompletableFuture[]::new)).get();
        assertTrue(maxRunning.get() <= 2);
    }

    @Test
    void tellsWhichValuesAreGone() throws Exception {
        List<String> removed = Collections.synchronizedList(new ArrayList<>());
        RefreshingCache<String, String> cache = this.builder().onRemoved((key, value) -> removed.add(value)).build();
        cache.load("a").get();
        cache.refresh("a").get();
        while (removed.isEmpty()) Thread.onSpinWait();
        cache.load("b").get();
        cache.remove("a");
        cache.clear();
        assertEquals(List.of("a1", "a2", "b3"), removed);
        RefreshingCache<String, String> sameValue = RefreshingCache.<String, String>builder("Test-Cache", (key, previous) -> (previous != null) ? previous : key).onRemoved((key, value) -> removed.add(value)).build();
        sameValue.load("a").get();
        sameValue.refresh("a").get();
        assertEquals(3, removed.size());
    }

    @Test
    void callbacksCanUseTheCacheWhileClearing() throws Exception {
        CountDownLatch blocked = new CountDownLatch(1);
        RefreshingCache<String, String> cache = RefreshingCache.<String, String>builder("Test-Cache", (key, previous) -> {
            if (key.startsWith("slow")) blocked.await();
            return key;
        }).build();
        cache.load("slow1").whenComplete((value, failure) -> cache.getIfLoaded("slow2"));
        cache.load("slow2").whenComplete((value, failure) -> cache.get("fast"));
        cache.clear();
        assertEquals("fast", cache.load("fast").get());
        assertEquals(State.UNKNOWN, cache.getState("slow1"));
    }

}
