package de.keksuccino.persephone.input;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ClickRateTest {

    // The nano time can have any value, also one that overflows while the game runs
    @ParameterizedTest
    @ValueSource(longs = {0L, -500_000_000L, Long.MAX_VALUE - 500_000_000L})
    void onlyCountsClicksOfTheLastSecond(long start) {
        ClickRate rate = new ClickRate();
        assertEquals(0, rate.count(start));
        rate.add(start);
        rate.add(start + TimeUnit.MILLISECONDS.toNanos(400L));
        rate.add(start + TimeUnit.MILLISECONDS.toNanos(400L));
        assertEquals(3, rate.count(start + TimeUnit.MILLISECONDS.toNanos(999L)));
        assertEquals(2, rate.count(start + TimeUnit.MILLISECONDS.toNanos(1000L)));
        assertEquals(0, rate.count(start + TimeUnit.MILLISECONDS.toNanos(1400L)));
    }

}
