package de.keksuccino.persephone.media.video.player;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StretchedQueueTest {

    @Test
    void everyPartHasItsOwnSpeed() {
        StretchedQueue queue = new StretchedQueue();
        queue.add(1000, 1.0D);
        queue.add(500, 2.0D);
        queue.add(500, 2.0D);
        queue.add(1000, 0.5D);
        assertEquals(500.0D, queue.getSoundPosition(500L));
        assertEquals(1000.0D, queue.getSoundPosition(1000L));
        assertEquals(2500.0D, queue.getSoundPosition(1750L));
        assertEquals(3250.0D, queue.getSoundPosition(2500L));
        assertEquals(3500.0D, queue.getSoundEnd());
        assertEquals(1.0D, queue.getSpeed(999L));
        assertEquals(2.0D, queue.getSpeed(1000L));
        assertEquals(0.5D, queue.getSpeed(5000L));
        // What got played already doesn't matter anymore, but everything else stays where it is
        queue.removeUntil(1200L);
        assertEquals(2500.0D, queue.getSoundPosition(1750L));
        assertEquals(3500.0D, queue.getSoundEnd());
        queue.clear();
        assertEquals(0.0D, queue.getSoundEnd());
        assertEquals(1.0D, queue.getSpeed(0L));
    }

    @Test
    void onlyWhatIsLeftHasToHaveTheRightSpeed() {
        StretchedQueue queue = new StretchedQueue();
        assertTrue(queue.hasOnly(2.0D, 0L));
        queue.add(1000, 1.0D);
        queue.add(1000, 2.0D);
        assertFalse(queue.hasOnly(2.0D, 999L));
        assertTrue(queue.hasOnly(2.0D, 1000L));
        assertFalse(queue.hasOnly(1.0D, 0L));
        assertTrue(queue.hasOnly(1.0D, 2000L));
    }

}
