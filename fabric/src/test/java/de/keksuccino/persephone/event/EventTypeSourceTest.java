package de.keksuccino.persephone.event;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Sources only run while someone listens, no matter what happens.
 */
@Timeout(30)
class EventTypeSourceTest {

    private final TestEvents.CountingSource source = new TestEvents.CountingSource();
    private final EventType<String> event = TestEvents.builder("source").source(this.source).build();

    @Test
    void sourceRunsFromTheFirstToTheLastListener() {
        EventType.Listener first = this.event.listen(text -> {});
        EventType.Listener second = this.event.listen(text -> {});
        first.remove();
        first.remove();
        assertEquals("1 starts, 0 stops, 0 mistakes", this.source.getCounts());
        second.remove();
        second.remove();
        assertEquals("1 starts, 1 stops, 0 mistakes", this.source.getCounts());
        this.event.listen(text -> {}).remove();
        assertEquals("2 starts, 2 stops, 0 mistakes", this.source.getCounts());
    }

    @Test
    void listenersCanRestartTheSourceDuringTheEvent() {
        EventType.Listener[] listener = new EventType.Listener[1];
        listener[0] = this.event.listen(text -> {
            listener[0].remove();
            listener[0] = this.event.listen(other -> {});
        });
        this.event.fire("a");
        assertEquals("2 starts, 1 stops, 0 mistakes", this.source.getCounts());
        listener[0].remove();
        assertEquals("2 starts, 2 stops, 0 mistakes", this.source.getCounts());
    }

    @Test
    void manyThreadsNeverStartTheSourceTwice() throws Exception {
        List<Callable<Void>> tasks = new ArrayList<>();
        for (int thread = 0; thread < 4; thread++) {
            tasks.add(() -> {
                for (int i = 0; i < 500; i++) this.event.listen(text -> {}).remove();
                return null;
            });
        }
        TestEvents.runAtTheSameTime(tasks);
        assertEquals(0, this.source.mistakes.get());
        assertEquals(this.source.starts.get(), this.source.stops.get());
        assertFalse(this.event.hasListeners());
    }

    @Test
    void failingSourcesOnlyStopThemselves() {
        AtomicInteger starts = new AtomicInteger();
        AtomicInteger runs = new AtomicInteger();
        EventType<String> failing = TestEvents.builder("failing_source").source(started -> switch (starts.incrementAndGet()) {
            case 1 -> throw new IllegalStateException("Test failure");
            case 2 -> throw new NoClassDefFoundError("Test failure");
            case 3 -> null;
            default -> () -> {
                throw new IllegalStateException("Test failure");
            };
        }).build();
        for (int i = 1; i <= 5; i++) {
            EventType.Listener listener = failing.listen(text -> runs.incrementAndGet());
            failing.fire("a");
            listener.remove();
            assertEquals(i, starts.get());
            assertEquals(i, runs.get());
        }
    }

    /** Happens with hooks that run right away in some situations, for example while the game closes. */
    @Test
    void sourcesCanFireWhileTheyStart() {
        AtomicInteger starts = new AtomicInteger();
        AtomicInteger stops = new AtomicInteger();
        List<EventType.Listener> added = new ArrayList<>();
        EventType<String> eager = TestEvents.builder("eager_source").source(started -> {
            starts.incrementAndGet();
            started.fire("now");
            return stops::incrementAndGet;
        }).build();
        EventType.Listener first = eager.listen(text -> added.add(eager.listen(other -> {})));
        assertEquals(1, added.size());
        assertEquals(1, starts.get());
        first.remove();
        assertEquals(0, stops.get());
        added.getFirst().remove();
        assertEquals(1, stops.get());
    }

}
