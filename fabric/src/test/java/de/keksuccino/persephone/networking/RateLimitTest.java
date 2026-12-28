package de.keksuccino.persephone.networking;

import org.junit.jupiter.api.Test;
import java.util.concurrent.TimeUnit;
import static org.junit.jupiter.api.Assertions.*;

class RateLimitTest {

    private static final long SECOND = TimeUnit.SECONDS.toNanos(1L);

    @Test
    void refillsOverTimeUpToTheBurst() {
        RateLimit limit = new RateLimit(4.0D, 2.0D, 0L);
        for (int i = 0; i < 4; i++) assertTrue(limit.tryTake(1.0D, 0L));
        assertFalse(limit.tryTake(1.0D, 0L));

        assertFalse(limit.tryTake(1.0D, SECOND / 4L));
        assertTrue(limit.tryTake(1.0D, SECOND / 2L));
        assertFalse(limit.tryTake(1.0D, SECOND / 2L));

        for (int i = 0; i < 4; i++) assertTrue(limit.tryTake(1.0D, SECOND * 1000L));
        assertFalse(limit.tryTake(1.0D, SECOND * 1000L));
    }

    @Test
    void clockCanJumpBackAndOverflow() {
        RateLimit limit = new RateLimit(1.0D, 1.0D, Long.MAX_VALUE);
        assertTrue(limit.tryTake(1.0D, Long.MAX_VALUE));
        assertFalse(limit.tryTake(1.0D, Long.MAX_VALUE - SECOND));
        assertTrue(limit.tryTake(1.0D, Long.MAX_VALUE - SECOND + (SECOND * 2L)));
    }

}
