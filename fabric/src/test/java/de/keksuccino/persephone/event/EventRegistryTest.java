package de.keksuccino.persephone.event;

import de.keksuccino.persephone.parameter.ParameterType;
import de.keksuccino.persephone.registry.Category;
import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Only the things that events do differently, because everything else is in the tests of the registry itself.
 */
class EventRegistryTest {

    @Test
    void registeredEventsCanGetFound() {
        EventType<String> event = TestEvents.register(TestEvents.builder("registry").category(Category.CHAT));
        assertSame(event, EventRegistry.getEvent(event.getIdentifier()));
        assertSame(event, Objects.requireNonNull(EventRegistry.getRegistration(event.getIdentifier())).entry());
        assertTrue(EventRegistry.getEvents().contains(event));
        assertTrue(EventRegistry.getEventsByCategory().get(Category.CHAT).contains(event));
        assertNull(EventRegistry.getEvent(null));
    }

    @Test
    void identifiersHaveToBeValidAndUnique() {
        EventType<String> event = TestEvents.register(TestEvents.builder("registry_unique"));
        assertThrows(IllegalStateException.class, () -> EventRegistry.register(TestEvents.MOD_ID, event));
        assertThrows(IllegalStateException.class, () -> TestEvents.register(TestEvents.builder("registry_unique")));
        assertThrows(IllegalArgumentException.class, () -> TestEvents.register(TestEvents.builder("Not Valid")));
        assertThrows(IllegalArgumentException.class, () -> EventType.builder("persephone_test_nowhere", List.of()));
    }

    @Test
    void findsEventsByTheirVariables() {
        EventType<String> event = TestEvents.register(TestEvents.builder("registry_variable").variable("persephone_test_rare", ParameterType.TEXT, text -> text));
        assertEquals(List.of(event), EventRegistry.findEventsWithVariable("persephone_test_rare"));
        assertEquals(List.of(), EventRegistry.findEventsWithVariable("persephone_test"));
    }

}
