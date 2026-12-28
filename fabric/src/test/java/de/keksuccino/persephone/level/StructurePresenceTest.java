package de.keksuccino.persephone.level;

import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StructurePresenceTest {

    private final StructurePresence<String> presence = new StructurePresence<>(3);

    @Test
    void structuresCountRightAwayAndStayDuringTheGraceTime() {
        assertTrue(this.presence.update(List.of("village")));
        assertFalse(this.presence.update(List.of("village")));
        assertEquals(Set.of("village"), this.presence.getPresent());

        for (int tick = 0; tick < 3; tick++) {
            assertFalse(this.presence.update(List.of()));
            assertEquals(Set.of("village"), this.presence.getPresent());
        }
        assertTrue(this.presence.update(List.of()));
        assertEquals(Set.of(), this.presence.getPresent());
    }

    @Test
    void comingBackResetsTheGraceTime() {
        this.presence.update(List.of("village"));
        for (int i = 0; i < 5; i++) {
            assertFalse(this.presence.update(List.of()));
            assertFalse(this.presence.update(List.of()));
            assertFalse(this.presence.update(List.of("village")));
        }
    }

    @Test
    void structuresGetCountedIndependently() {
        this.presence.update(List.of("village"));
        assertTrue(this.presence.update(List.of("mineshaft")));
        assertEquals(Set.of("village", "mineshaft"), this.presence.getPresent());

        this.presence.update(List.of("mineshaft"));
        this.presence.update(List.of("mineshaft"));
        assertTrue(this.presence.update(List.of("mineshaft")));
        assertEquals(Set.of("mineshaft"), this.presence.getPresent());
    }

}
