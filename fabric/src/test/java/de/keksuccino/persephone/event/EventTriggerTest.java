package de.keksuccino.persephone.event;

import de.keksuccino.persephone.condition.ConditionGroup;
import de.keksuccino.persephone.condition.ConditionInstance;
import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * What a trigger knows about its event and its settings.
 */
class EventTriggerTest {

    private static final ConditionInstance CONDITION = ConditionInstance.of("persephone_test_some_condition", "key", "value");

    // ---------------------------------------- Event ----------------------------------------

    @Test
    void findsEventsThatGetRegisteredLater() {
        EventTrigger trigger = EventTrigger.of("persephone_test_trigger_later").withModId("some_mod");
        assertNull(trigger.getEvent());
        assertEquals("some_mod", trigger.getModId());
        assertEquals(List.of(), trigger.getVariables());
        assertEquals(1, trigger.findProblems().size());
        EventType<String> event = TestEvents.register(TestEvents.builder("trigger_later"));
        assertSame(event, trigger.getEvent());
        assertEquals(TestEvents.MOD_ID, trigger.getModId());
        assertEquals(event.getVariables(), trigger.getVariables());
        assertEquals(List.of(), trigger.findProblems());
    }

    @Test
    void legacyIdentifiersLeadToTheEventAndStayEqual() {
        EventTrigger trigger = EventTrigger.of("Old Trigger Name");
        EventTrigger renamed = EventTrigger.of("persephone_test_trigger_renamed").withIdentifier(trigger.getIdentifier());
        assertEquals("Old Trigger Name", trigger.getEventIdentifier());
        assertNotEquals(trigger, renamed);
        int hash = trigger.hashCode();
        TestEvents.register(TestEvents.builder("trigger_renamed").legacyIdentifiers("Old Trigger Name"));
        assertEquals("persephone_test_trigger_renamed", trigger.getEventIdentifier());
        assertEquals(trigger, renamed);
        assertEquals(hash, trigger.hashCode());
    }

    /** Nobody has to register events that only code uses, so another event can have the same identifier. */
    @Test
    void eventsOfCodeNeverGetMixedUpWithRegisteredOnes() {
        EventType<String> known = TestEvents.builder("trigger_known").build();
        EventTrigger trigger = EventTrigger.of(known);
        TestEvents.register(TestEvents.builder("trigger_known_other").legacyIdentifiers(known.getIdentifier()));
        assertSame(known, trigger.getEvent());
        assertSame(known, trigger.withName("Name").getEvent());
        assertEquals(known.getIdentifier(), trigger.getEventIdentifier());
        assertNull(trigger.getModId());
        EventRegistry.register(TestEvents.MOD_ID, known);
        assertEquals(TestEvents.MOD_ID, trigger.getModId());
    }

    // ---------------------------------------- Settings ----------------------------------------

    @Test
    void changesCreateANewTriggerWithTheSameIdentifier() {
        EventTrigger trigger = EventTrigger.of("persephone_test_trigger_unknown");
        EventTrigger changed = trigger.withName("Name").withConditions(CONDITION).withModId("some_mod");
        assertEquals(trigger.getIdentifier(), changed.getIdentifier());
        assertEquals("Name", changed.getName());
        assertEquals("Name", changed.getDisplayName());
        assertEquals(List.of(CONDITION), changed.getConditions().getNodes());
        assertEquals("some_mod", changed.getModId());
        assertNull(changed.withName(null).getName());
        assertNull(trigger.getName());
        assertTrue(trigger.getConditions().isEmpty());
        ConditionGroup group = ConditionGroup.anyOf(CONDITION);
        assertSame(group, trigger.withConditions(group).getConditions());
    }

    @Test
    void equalityNeedsTheSameSettingsAndIdentifier() {
        EventTrigger trigger = EventTrigger.of("persephone_test_trigger_unknown").withName("Name").withConditions(CONDITION);
        EventTrigger same = EventTrigger.of("persephone_test_trigger_unknown").withName("Name").withConditions(CONDITION).withIdentifier(trigger.getIdentifier());
        assertEquals(trigger, same);
        assertEquals(1, Set.of(trigger).stream().filter(same::equals).count());
        assertEquals(trigger.hashCode(), same.hashCode());
        assertNotEquals(trigger, same.withName(null));
        assertNotEquals(trigger, same.withConditions(ConditionGroup.EMPTY));
        assertNotEquals(trigger, same.withIdentifier("other"));
        assertNotEquals(trigger, EventTrigger.of("persephone_test_trigger_unknown_2").withName("Name").withConditions(CONDITION).withIdentifier(trigger.getIdentifier()));
    }

    @Test
    void duplicatesOnlyHaveOtherIdentifiers() {
        EventTrigger trigger = EventTrigger.of("persephone_test_trigger_unknown").withName("Name").withModId("some_mod").withConditions(ConditionGroup.allOf(ConditionGroup.anyOf(CONDITION)).withName("Group"));
        EventTrigger duplicate = trigger.duplicate();
        assertNotEquals(trigger.getIdentifier(), duplicate.getIdentifier());
        ConditionInstance condition = duplicate.getConditions().getAllInstances().getFirst();
        assertNotEquals(CONDITION.getIdentifier(), condition.getIdentifier());
        assertTrue(trigger.getConditions().hasSameContent(duplicate.getConditions()));
        assertEquals("Group", duplicate.getConditions().getName());
        assertEquals("Name", duplicate.getName());
        assertEquals("some_mod", duplicate.getModId());
        assertEquals(trigger.getEventIdentifier(), duplicate.getEventIdentifier());
    }

    @Test
    void problemsOfConditionsAreProblemsOfTheTrigger() {
        assertEquals(2, EventTrigger.of("persephone_test_trigger_unknown").withConditions(CONDITION).findProblems().size());
    }

}
