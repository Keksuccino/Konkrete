package de.keksuccino.persephone.event;

import de.keksuccino.persephone.condition.ConditionGroup;
import de.keksuccino.persephone.condition.ConditionInstance;
import de.keksuccino.persephone.condition.ConditionRegistry;
import de.keksuccino.persephone.condition.SimpleCondition;
import de.keksuccino.persephone.condition.TextComparison;
import de.keksuccino.persephone.condition.conditions.BuiltInConditions;
import de.keksuccino.persephone.condition.conditions.Conditions;
import de.keksuccino.persephone.placeholder.PlaceholderParser;
import de.keksuccino.persephone.placeholder.TestPlaceholderCaching;
import de.keksuccino.persephone.placeholder.TestPlaceholders;
import de.keksuccino.persephone.registry.Availability;
import de.keksuccino.persephone.threading.MainThread;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicIntegerArray;

import static org.junit.jupiter.api.Assertions.*;

/**
 * How triggers stay connected with their event, and when they run something.
 */
@Timeout(30)
class EventTriggerListeningTest {

    private static final String IS_LONG_EVENT = "persephone_test_is_long_event";

    private final List<String> log = new ArrayList<>();

    @BeforeAll
    static void registerConditions() {
        BuiltInConditions.register();
        MainThread.setSide(new MainThread.Side(true, () -> true));
        ConditionRegistry.register(TestEvents.MOD_ID, SimpleCondition.builder(IS_LONG_EVENT, Availability.EVERYWHERE, (values, context) -> {
            EventContext<?> event = context.get(EventContext.KEY);
            return (event != null) && (event.getData() instanceof String text) && (text.length() > 3);
        }).build());
    }

    @AfterAll
    static void resetSide() {
        MainThread.setSide(null);
    }

    @NotNull
    private EventType.Listener listen(@NotNull String prefix, @NotNull EventTrigger trigger) {
        return trigger.listen(context -> this.log.add(prefix + context.getData()));
    }

    // ---------------------------------------- Conditions ----------------------------------------

    @Test
    void conditionsGetCheckedWithTheVariablesOfEveryEvent() {
        EventType<String> event = TestEvents.builder("conditions_variables").build();
        this.listen("", EventTrigger.of(event).withConditions(Conditions.isText("$$text", TextComparison.EQUALS, "stone")));
        for (String text : List.of("stone", "dirt", "stone", "stone ", "$$text")) event.fire(text);
        assertEquals(List.of("stone", "stone"), this.log);
    }

    @Test
    void conditionsCanAskForTheEvent() {
        EventType<String> event = TestEvents.builder("conditions_event").build();
        ConditionInstance isLong = ConditionInstance.of(IS_LONG_EVENT);
        assertFalse(isLong.isMet());
        this.listen("long ", EventTrigger.of(event).withConditions(isLong));
        this.listen("short ", EventTrigger.of(event).withConditions(ConditionGroup.noneOf(isLong)));
        event.fire("abc");
        event.fire("abcd");
        assertEquals(List.of("short abc", "long abcd"), this.log);
    }

    /**
     * Something that shows a placeholder in every frame can have cached its value right before the event changed it.
     */
    @Test
    void conditionsSeeTheValuesFromAfterTheEvent() {
        String key = "trigger_conditions_fresh";
        ConditionInstance isLow = Conditions.isText(TestPlaceholders.value(key), TextComparison.EQUALS, "low");
        EventType<String> event = TestEvents.builder("conditions_fresh").build();
        this.listen("", EventTrigger.of(event).withConditions(isLow));
        TestPlaceholderCaching.on();
        try {
            TestPlaceholders.setValue(key, "high");
            assertFalse(isLow.isMet());
            TestPlaceholders.setValue(key, "low");
            event.fire("hit");
        } finally {
            PlaceholderParser.removeCachingDuration("persephone_test");
        }
        assertEquals(List.of("hit"), this.log);
    }

    // ---------------------------------------- Registration ----------------------------------------

    @Test
    void waitsForEventsThatGetRegisteredLater() {
        EventType.Listener first = this.listen("first ", EventTrigger.of("persephone_test_waiting"));
        EventType.Listener removed = this.listen("removed ", EventTrigger.of("persephone_test_waiting"));
        this.listen("old ", EventTrigger.of("Old Waiting"));
        removed.remove();
        TestEvents.CountingSource source = new TestEvents.CountingSource();
        EventType<String> event = TestEvents.register(TestEvents.builder("waiting").legacyIdentifiers("Old Waiting").source(source));
        event.fire("a");
        // Connects nothing twice
        TestEvents.register(TestEvents.builder("waiting_other"));
        event.fire("b");
        first.remove();
        removed.remove();
        event.fire("c");
        assertEquals(List.of("first a", "old a", "first b", "old b", "old c"), this.log);
        assertEquals("1 starts, 0 stops, 0 mistakes", source.getCounts());
    }

    @Test
    void newEventsCanTakeOverALegacyIdentifier() {
        TestEvents.CountingSource source = new TestEvents.CountingSource();
        EventType<String> old = TestEvents.register(TestEvents.builder("takeover_old").legacyIdentifiers("persephone_test_takeover").source(source));
        EventType.Listener listener = this.listen("", EventTrigger.of("persephone_test_takeover"));
        this.listen("code ", EventTrigger.of(old)).remove();
        old.fire("old");
        EventType<String> current = TestEvents.register(TestEvents.builder("takeover"));
        assertFalse(old.hasListeners());
        assertEquals(source.starts.get(), source.stops.get());
        old.fire("old");
        current.fire("new");
        listener.remove();
        assertFalse(current.hasListeners());
        assertEquals(List.of("old", "new"), this.log);
    }

    /** The event happens while its source starts, so the listener gets removed before it's completely connected. */
    @Test
    void listenersCanRemoveThemselvesWhileTheyGetConnected() {
        AtomicInteger stops = new AtomicInteger();
        EventType.Listener[] listener = new EventType.Listener[1];
        listener[0] = EventTrigger.of("persephone_test_once").listen(context -> {
            this.log.add("once");
            listener[0].remove();
        });
        EventType<String> event = TestEvents.register(TestEvents.builder("once").source(started -> {
            started.fire("now");
            return stops::incrementAndGet;
        }));
        event.fire("a");
        assertEquals(List.of("once"), this.log);
        assertFalse(event.hasListeners());
        assertEquals(1, stops.get());
    }

    // ---------------------------------------- Threads ----------------------------------------

    @Test
    void noRegistrationGetsLostBetweenThreads() throws Exception {
        int events = 60;
        AtomicIntegerArray runs = new AtomicIntegerArray(events);
        List<Callable<Void>> tasks = new ArrayList<>();
        tasks.add(() -> {
            for (int i = 0; i < events; i++) TestEvents.register(TestEvents.builder("race_" + i));
            return null;
        });
        for (int thread = 0; thread < 3; thread++) {
            tasks.add(() -> {
                for (int i = 0; i < events; i++) {
                    int index = i;
                    EventTrigger trigger = EventTrigger.of("persephone_test_race_" + i);
                    trigger.listen(context -> runs.incrementAndGet(index));
                    trigger.listen(context -> runs.addAndGet(index, 1000)).remove();
                }
                return null;
            });
        }
        TestEvents.runAtTheSameTime(tasks);
        for (int i = 0; i < events; i++) {
            @SuppressWarnings("unchecked")
            EventType<String> event = (EventType<String>)EventRegistry.getEvent("persephone_test_race_" + i);
            event.fire("a");
            assertEquals(3, runs.get(i));
        }
    }

    /** One thread starts the source of an event, which listens with a trigger, while another one connects a trigger with the same event. */
    @Test
    void sourcesCanListenWithTriggersWithoutADeadlock() throws Exception {
        EventType<String> base = TestEvents.register(TestEvents.builder("lock_base"));
        CountDownLatch sourceStarts = new CountDownLatch(1);
        Thread[] connecting = new Thread[1];
        EventType<String> derived = TestEvents.register(TestEvents.builder("lock_derived").source(event -> {
            sourceStarts.countDown();
            // Only one thread can change the listeners of the event at once, so the other one has to wait at some point
            while (connecting[0].getState() != Thread.State.BLOCKED) Thread.onSpinWait();
            return EventTrigger.of(base).listen(context -> event.fire("derived"))::remove;
        }));
        connecting[0] = Thread.ofPlatform().daemon().unstarted(() -> this.listen("trigger ", EventTrigger.of(derived)));
        Thread starting = Thread.ofPlatform().daemon().start(() -> derived.listen(text -> this.log.add("code " + text)));
        assertTrue(sourceStarts.await(5, TimeUnit.SECONDS));
        connecting[0].start();
        assertTrue(starting.join(Duration.ofSeconds(5)) && connecting[0].join(Duration.ofSeconds(5)), "The threads wait for each other");
        base.fire("a");
        assertEquals(List.of("code derived", "trigger derived"), this.log);
    }

}
