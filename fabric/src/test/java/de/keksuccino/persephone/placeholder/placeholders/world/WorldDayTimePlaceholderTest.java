package de.keksuccino.persephone.placeholder.placeholders.world;

import de.keksuccino.persephone.level.DayTime;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;

class WorldDayTimePlaceholderTest {

    @ParameterizedTest
    @CsvSource({"0, 06, 06", "999, 06, 06", "1000, 07, 07", "6000, 12, 12", "7000, 13, 01", "17999, 23, 11", "18000, 00, 12", "19000, 01, 01", "23999, 05, 05", "24000, 06, 06", "2400018000, 00, 12"})
    void hoursStartAtSixInTheMorning(long time, String hour, String twelveHourFormat) {
        assertEquals(hour, WorldDayTimePlaceholder.formatHour(time, false));
        assertEquals(twelveHourFormat, WorldDayTimePlaceholder.formatHour(time, true));
    }

    @ParameterizedTest
    @CsvSource({"0, 00", "16, 00", "17, 01", "83, 05", "500, 30", "995, 59", "996, 59", "999, 59", "1000, 00", "23999, 59", "24000, 00", "24500, 30"})
    void minutesHaveTwoDigits(long time, String minute) {
        assertEquals(minute, WorldDayTimePlaceholder.formatMinute(time));
    }

    /**
     * Texts of users can compare the time with certain minutes, so none of them may start a tick earlier or later. 60 minutes with 16.6 ticks only fill 996 ticks, so the last one also has the rest of the hour.
     */
    @Test
    void everyTickOfADayHasItsMinute() {
        for (long time = 0L; time < DayTime.TICKS_PER_DAY; time++) {
            long tickOfHour = time % 1000L;
            long minute = (tickOfHour < 996L) ? (long) ((float) tickOfHour / 16.6F) : 59L;
            assertEquals(((minute < 10L) ? "0" : "") + minute, WorldDayTimePlaceholder.formatMinute(time), "Tick " + time);
        }
    }

}
