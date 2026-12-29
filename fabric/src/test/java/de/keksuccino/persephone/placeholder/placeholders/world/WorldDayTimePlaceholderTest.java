package de.keksuccino.persephone.placeholder.placeholders.world;

import de.keksuccino.persephone.level.DayTime;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.Duration;
import java.time.LocalTime;

import static org.junit.jupiter.api.Assertions.assertEquals;

class WorldDayTimePlaceholderTest {

    @ParameterizedTest
    @CsvSource({"0, 06, 06", "999, 06, 06", "1000, 07, 07", "6000, 12, 12", "7000, 13, 01", "17999, 23, 11", "18000, 00, 12", "19000, 01, 01", "23999, 05, 05", "24000, 06, 06", "2400018000, 00, 12"})
    void hoursStartAtSixInTheMorning(long time, String hour, String twelveHourFormat) {
        assertEquals(hour, WorldDayTimePlaceholder.formatHour(time, false));
        assertEquals(twelveHourFormat, WorldDayTimePlaceholder.formatHour(time, true));
    }

    @ParameterizedTest
    @CsvSource({"0, 00", "16, 00", "17, 01", "83, 04", "84, 05", "500, 30", "983, 58", "984, 59", "999, 59", "1000, 00", "23999, 59", "24000, 00", "2400000500, 30"})
    void minutesHaveTwoDigits(long time, String minute) {
        assertEquals(minute, WorldDayTimePlaceholder.formatMinute(time));
    }

    /**
     * Compares both placeholders with a real clock, which has to go around exactly once while a day passes in the world.
     */
    @Test
    void everyTickOfADayHasTheRightTime() {
        long nanosPerTick = Duration.ofDays(1L).toNanos() / DayTime.TICKS_PER_DAY;
        LocalTime clock = LocalTime.of(6, 0);
        for (long time = 0L; time < DayTime.TICKS_PER_DAY; time++) {
            assertEquals(clock.toString().substring(0, 5), WorldDayTimePlaceholder.formatHour(time, false) + ":" + WorldDayTimePlaceholder.formatMinute(time), "Tick " + time);
            clock = clock.plusNanos(nanosPerTick);
        }
        assertEquals(LocalTime.of(6, 0), clock);
    }

}
