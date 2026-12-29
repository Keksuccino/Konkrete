package de.keksuccino.persephone.registry;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Timeout(30)
class DescribableRegistryConcurrencyTest {

    private static final int THREADS = 4;
    private static final int ENTRIES_PER_THREAD = 100;

    private final DescribableRegistry<TestEntry> registry = new DescribableRegistry<>("test entry");

    @Test
    void lookupsAlwaysSeeACompleteRegistry() throws Exception {
        int total = THREADS * ENTRIES_PER_THREAD;
        List<Callable<Void>> tasks = new ArrayList<>();
        for (int thread = 0; thread < THREADS; thread++) {
            String prefix = "entry_" + thread + "_";
            tasks.add(() -> {
                for (int i = 0; i < ENTRIES_PER_THREAD; i++) {
                    TestEntry entry = new TestEntry(prefix + i, "Old " + prefix + i, "contested");
                    this.registry.register("persephone_test", entry);
                    assertSame(entry, this.registry.get(prefix + i));
                }
                return null;
            });
            tasks.add(() -> {
                TestEntry contested = null;
                for (int size = 0; size < total; ) {
                    long revision = this.registry.getRevision();
                    List<TestEntry> entries = this.registry.getAll();
                    assertTrue(entries.size() >= Math.max(size, revision));
                    if (!entries.isEmpty()) {
                        TestEntry last = entries.getLast();
                        assertSame(last, this.registry.get(last.getIdentifier()));
                        assertSame(last, this.registry.get("Old " + last.getIdentifier()));
                        // Whoever got it first keeps it
                        TestEntry current = this.registry.get("contested");
                        assertSame((contested != null) ? contested : entries.getFirst(), current);
                        contested = current;
                    }
                    size = entries.size();
                }
                return null;
            });
        }
        runAtTheSameTime(tasks);
        assertEquals(total, this.registry.getAll().size());
        assertEquals(total, this.registry.getRevision());
        for (TestEntry entry : this.registry.getAll()) assertEquals(1, entry.registeredCalls.get());
    }

    @Test
    void onlyOneEntryGetsAnIdentifier() throws Exception {
        for (int round = 0; round < 50; round++) {
            String identifier = "round_" + round;
            AtomicInteger failures = new AtomicInteger();
            List<TestEntry> entries = new ArrayList<>();
            List<Callable<Void>> tasks = new ArrayList<>();
            for (int thread = 0; thread < THREADS; thread++) {
                TestEntry entry = new TestEntry(identifier, identifier + " old " + thread);
                entries.add(entry);
                tasks.add(() -> {
                    try {
                        this.registry.register("persephone_test", entry);
                    } catch (IllegalStateException ex) {
                        failures.incrementAndGet();
                    }
                    return null;
                });
            }
            runAtTheSameTime(tasks);
            assertEquals(THREADS - 1, failures.get());
            TestEntry winner = this.registry.get(identifier);
            for (int thread = 0; thread < THREADS; thread++) {
                TestEntry entry = entries.get(thread);
                assertEquals((entry == winner) ? 1 : 0, entry.registeredCalls.get());
                if (entry == winner) {
                    assertSame(entry, this.registry.get(identifier + " old " + thread));
                } else {
                    assertNull(this.registry.get(identifier + " old " + thread));
                }
            }
            assertEquals(round + 1, this.registry.getAll().size());
        }
    }

    private static void runAtTheSameTime(@NotNull List<Callable<Void>> tasks) throws Exception {
        CyclicBarrier start = new CyclicBarrier(tasks.size());
        try (ExecutorService executor = Executors.newFixedThreadPool(tasks.size())) {
            List<Future<Void>> results = tasks.stream().map(task -> executor.submit(() -> {
                start.await();
                return task.call();
            })).toList();
            for (Future<Void> result : results) result.get();
        }
    }

}
