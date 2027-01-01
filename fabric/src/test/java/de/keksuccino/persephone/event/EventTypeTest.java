package de.keksuccino.persephone.event;

import de.keksuccino.persephone.media.image.LogCapture;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Adding and removing listeners, and telling them what happened.
 */
@Timeout(30)
class EventTypeTest {

    private final EventType<String> event = TestEvents.builder("listening").build();
    private final List<String> log = new ArrayList<>();

    // ---------------------------------------- Listeners ----------------------------------------

    @Test
    void listenersRunInTheirOrderUntilTheyGetRemoved() {
        EventType.Listener first = this.event.listen(text -> this.log.add("first " + text));
        EventType.Listener second = this.event.listen(text -> this.log.add("second " + text));
        this.event.fire("a");
        first.remove();
        first.remove();
        this.event.fire("b");
        assertTrue(this.event.hasListeners());
        second.remove();
        this.event.fire("c");
        assertFalse(this.event.hasListeners());
        assertEquals(List.of("first a", "second a", "second b"), this.log);
    }

    @Test
    void listeningOnceWorksAlsoIfTheEventMakesItselfHappen() {
        this.event.listenOnce(text -> {
            this.log.add("once " + text);
            this.event.fire("again");
        });
        EventType.Listener removed = this.event.listenOnce(text -> this.log.add("removed " + text));
        removed.remove();
        this.event.fire("a");
        this.event.fire("b");
        assertEquals(List.of("once a"), this.log);
        assertFalse(this.event.hasListeners());
    }

    @Test
    void theSameActionCanListenTwice() {
        EventType.Listener first = this.event.listen(this.log::add);
        this.event.listen(this.log::add);
        this.event.fire("a");
        first.remove();
        first.remove();
        this.event.fire("b");
        assertEquals(List.of("a", "a", "b"), this.log);
    }

    @Test
    void removingDuringTheEventWorksRightAway() {
        EventType.Listener[] listeners = new EventType.Listener[3];
        listeners[0] = this.event.listen(text -> {
            this.log.add("first " + text);
            listeners[0].remove();
            listeners[1].remove();
        });
        listeners[1] = this.event.listen(text -> this.log.add("second " + text));
        listeners[2] = this.event.listen(text -> this.log.add("third " + text));
        this.event.fire("a");
        this.event.fire("b");
        assertEquals(List.of("first a", "third a", "third b"), this.log);
    }

    @Test
    void listenersThatGetAddedDuringTheEventStartWithTheNextOne() {
        this.event.listen(text -> {
            if (text.equals("a")) this.event.listen(added -> this.log.add("added " + added));
        });
        this.event.fire("a");
        this.event.fire("b");
        assertEquals(List.of("added b"), this.log);
    }

    @Test
    void allThreadsCanAddAndRemoveListeners() throws Exception {
        AtomicInteger permanentRuns = new AtomicInteger();
        AtomicInteger runsAfterRemoving = new AtomicInteger();
        this.event.listen(text -> permanentRuns.incrementAndGet());
        List<Callable<Void>> tasks = new ArrayList<>();
        for (int thread = 0; thread < 4; thread++) {
            tasks.add(() -> {
                for (int i = 0; i < 300; i++) {
                    Thread current = Thread.currentThread();
                    boolean[] removed = new boolean[1];
                    EventType.Listener listener = this.event.listen(text -> {
                        // Only this thread knows for sure that it's already removed
                        if ((Thread.currentThread() == current) && removed[0]) runsAfterRemoving.incrementAndGet();
                    });
                    this.event.fire("a");
                    listener.remove();
                    removed[0] = true;
                    this.event.fire("b");
                }
                return null;
            });
        }
        TestEvents.runAtTheSameTime(tasks);
        assertEquals(4 * 300 * 2, permanentRuns.get());
        assertEquals(0, runsAfterRemoving.get());
    }

    // ---------------------------------------- Failures ----------------------------------------

    @Test
    void failingListenersNeverStopOthersAndOnlyLogTheFirstFailureInARow() {
        this.event.listen(text -> {
            if (text.equals("exception")) throw new IllegalStateException("Test failure");
            if (text.equals("missing class")) throw new NoClassDefFoundError("Test failure");
        });
        this.event.listen(this.log::add);
        try (LogCapture problems = LogCapture.problemsOf(EventType.class)) {
            this.event.fire("exception");
            this.event.fire("missing class");
            assertEquals(1, problems.messages().size());
            this.event.fire("fine");
            this.event.fire("exception");
            assertEquals(2, problems.messages().size());
        }
        assertEquals(List.of("exception", "missing class", "fine", "exception"), this.log);
    }

    @Test
    void dataOnlyGetsCreatedForListeners() {
        AtomicInteger created = new AtomicInteger();
        this.event.fireLazily(() -> "a" + created.incrementAndGet());
        assertEquals(0, created.get());
        this.event.listen(this.log::add);
        this.event.listen(this.log::add);
        this.event.fireLazily(() -> "b" + created.incrementAndGet());
        assertEquals(List.of("b1", "b1"), this.log);
    }

    @Test
    void failingDataTellsNobody() {
        this.event.listen(this.log::add);
        this.event.fireLazily(() -> {
            throw new IllegalStateException("Test failure");
        });
        this.event.fireLazily(() -> {
            throw new NoClassDefFoundError("Test failure");
        });
        this.event.fireLazily(() -> null);
        this.event.fireLazily(() -> "fine");
        assertEquals(List.of("fine"), this.log);
        assertThrows(NullPointerException.class, () -> this.event.fire(null));
    }

    // ---------------------------------------- Events That Trigger Each Other ----------------------------------------

    @Test
    void eventsCanHappenInsideOfEachOther() {
        EventType<String> inner = TestEvents.builder("inner").build();
        this.event.listen(text -> {
            this.log.add("before");
            inner.fire(text);
            this.log.add("after");
        });
        inner.listen(text -> {
            this.log.add("inner " + text.length());
            if (text.length() < 10) inner.fire(text + "x");
        });
        this.event.fire("12345678");
        assertEquals(List.of("before", "inner 8", "inner 9", "inner 10", "after"), this.log);
    }

    /** With more than one listener, a limit for the depth alone would still need billions of runs. */
    @Test
    void endlessChainsStopQuicklyAndBreakNothingAfterThem() {
        EventType<String> other = TestEvents.builder("other").build();
        AtomicInteger runs = new AtomicInteger();
        List<EventType.Listener> listeners = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            // Gives up on its own, so the test fails instead of running forever if nothing stops the chain
            listeners.add(this.event.listen(text -> {
                if (runs.incrementAndGet() < 2000) other.fire(text);
            }));
            listeners.add(other.listen(text -> {
                if (runs.incrementAndGet() < 2000) this.event.fire(text);
            }));
        }
        this.event.fire("a");
        int runsOfFirst = runs.get();
        assertTrue((runsOfFirst > 6) && (runsOfFirst < 1000), "Runs: " + runsOfFirst);
        this.event.fire("b");
        assertEquals(runsOfFirst * 2, runs.get());
        listeners.forEach(EventType.Listener::remove);
        this.event.listen(this.log::add);
        this.event.fire("c");
        assertEquals(List.of("c"), this.log);
    }

}
