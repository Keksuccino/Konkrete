package de.keksuccino.persephone.event;

import de.keksuccino.persephone.parameter.ParameterType;
import de.keksuccino.persephone.registry.Availability;
import org.jetbrains.annotations.NotNull;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * The registry is global and events can't get removed, so every test needs its own identifiers for the events that it registers.
 */
final class TestEvents {

    static final String MOD_ID = "persephone_test";

    private TestEvents() {
    }

    /**
     * An event with a text as data, which is also the value of its variable {@code text}.
     */
    @NotNull
    static EventType.Builder<String> builder(@NotNull String id) {
        return EventType.<String>builder("persephone_test_" + id, Availability.EVERYWHERE).variable("text", ParameterType.TEXT, text -> text);
    }

    @NotNull
    static EventType<String> register(@NotNull EventType.Builder<String> builder) {
        EventType<String> event = builder.build();
        EventRegistry.register(MOD_ID, event);
        return event;
    }

    static void runAtTheSameTime(@NotNull List<Callable<Void>> tasks) throws Exception {
        CyclicBarrier start = new CyclicBarrier(tasks.size());
        try (ExecutorService executor = Executors.newFixedThreadPool(tasks.size())) {
            List<Future<Void>> results = new ArrayList<>();
            for (Callable<Void> task : tasks) {
                results.add(executor.submit(() -> {
                    start.await();
                    return task.call();
                }));
            }
            for (Future<Void> result : results) result.get();
        }
    }

    /**
     * Counts how often it got started and stopped, and fails if it ever runs twice at once.
     */
    static final class CountingSource implements EventType.Source<String> {

        final AtomicInteger starts = new AtomicInteger();
        final AtomicInteger stops = new AtomicInteger();
        final AtomicInteger mistakes = new AtomicInteger();

        @Override
        @NotNull
        public Runnable start(@NotNull EventType<String> event) {
            if (this.starts.incrementAndGet() != (this.stops.get() + 1)) this.mistakes.incrementAndGet();
            return () -> {
                if (this.stops.incrementAndGet() != this.starts.get()) this.mistakes.incrementAndGet();
            };
        }

        @NotNull
        String getCounts() {
            return this.starts + " starts, " + this.stops + " stops, " + this.mistakes + " mistakes";
        }

    }

}
