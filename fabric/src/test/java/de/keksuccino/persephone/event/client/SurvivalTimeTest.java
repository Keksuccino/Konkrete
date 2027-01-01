package de.keksuccino.persephone.event.client;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class SurvivalTimeTest {

    private int requests = 0;
    private final SurvivalTime time = new SurvivalTime(() -> this.requests++);

    private void tick(Object session, int statistic, boolean alive, int times) {
        for (int i = 0; i < times; i++) this.time.tick(session, statistic, alive);
    }

    @Test
    void countsOnFromTheValueOfTheServer() {
        this.tick("world", 0, true, 3);
        this.tick("world", 48_000, true, 11);
        assertEquals(48_010L, this.time.finish());
        assertEquals(1, this.requests);
    }

    @Test
    void startsAgainAfterDying() {
        this.tick("world", 48_000, true, 1);
        this.time.finish();
        // The client still has the old value
        this.tick("world", 48_000, false, 100);
        this.tick("world", 48_000, true, 20);
        assertEquals(20L, this.time.finish());
    }

    @Test
    void everySessionAsksTheServer() {
        this.tick("first", 48_000, true, 5);
        this.tick(null, 0, false, 5);
        this.tick("second", 0, true, 5);
        assertEquals(4L, this.time.finish());
        assertEquals(2, this.requests);
    }

}
