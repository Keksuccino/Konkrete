package de.keksuccino.persephone.level;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DayTimeTest {

    @ParameterizedTest
    @CsvSource({
            "0, 0, 6, 6, 0",
            "6000, 0, 12, 12, 0",
            "6500, 0, 12, 12, 30",
            "17999, 0, 23, 11, 59",
            "18000, 0, 0, 12, 0",
            "23999, 0, 5, 5, 59",
            "24000, 1, 6, 6, 0",
            "2400007250, 100000, 13, 1, 15"
    })
    void ticksBecomeClockTime(long ticks, long day, int hour, int hourOfHalfDay, int minute) {
        DayTime time = new DayTime(ticks);

        assertEquals(day, time.day());
        assertEquals(hour, time.hour());
        assertEquals(hourOfHalfDay, time.hourOfHalfDay());
        assertEquals(minute, time.minute());
    }

    @Test
    void timeNeverGoesBackDuringADay() {
        int previous = 0;
        for (int ticks = 18000; ticks < 42000; ticks++) {
            DayTime time = new DayTime(ticks);
            int minutes = (time.hour() * 60) + time.minute();
            assertTrue((minutes == previous) || (minutes == (previous + 1)), "Tick " + ticks);
            previous = minutes;
        }
    }

}
