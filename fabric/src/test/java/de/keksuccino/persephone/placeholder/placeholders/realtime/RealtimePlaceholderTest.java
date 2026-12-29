package de.keksuccino.persephone.placeholder.placeholders.realtime;

import de.keksuccino.persephone.placeholder.DeserializedPlaceholderString;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import java.util.TimeZone;

import static org.junit.jupiter.api.Assertions.*;

class RealtimePlaceholderTest {

    private static final RealtimePlaceholder OFFSET = new RealtimePlaceholder("test_offset", calendar -> Integer.toString(calendar.getTimeZone().getRawOffset() / 60_000));

    @ParameterizedTest
    @CsvSource({"Asia/Tokyo,540", "' Asia/Tokyo ',540", "UTC,0", "Z,0", "UTC+2,120", "GMT-3,-180", "+05:30,330"})
    void usesTheTimeZone(String timeZone, String expectedMinutes) {
        // Twice, because the second one comes from the cache
        assertEquals(expectedMinutes, OFFSET.getReplacementFor(DeserializedPlaceholderString.of("test_offset", "timezone", timeZone)));
        assertEquals(expectedMinutes, OFFSET.getReplacementFor(DeserializedPlaceholderString.of("test_offset", "timezone", timeZone)));
    }

    @Test
    void usesTheOneOfTheSystemForEverythingElse() {
        String expected = Integer.toString(TimeZone.getDefault().getRawOffset() / 60_000);
        for (String timeZone : new String[]{"system", "SYSTEM", "", " ", "asia/tokyo", "nonsense"}) {
            assertEquals(expected, OFFSET.getReplacementFor(DeserializedPlaceholderString.of("test_offset", "timezone", timeZone)), timeZone);
        }
        assertEquals(expected, OFFSET.getReplacementFor(DeserializedPlaceholderString.of("test_offset")));
    }

    @Test
    void smallNumbersHaveALeadingZero() {
        assertEquals("00", RealtimePlaceholder.toTwoDigits(0));
        assertEquals("09", RealtimePlaceholder.toTwoDigits(9));
        assertEquals("10", RealtimePlaceholder.toTwoDigits(10));
    }

    @Test
    void hoursGoFromOneToTwelveInTheTwelveHourFormat() {
        RealtimeHourPlaceholder placeholder = new RealtimeHourPlaceholder();
        // There always is a time zone for every hour of the day, so this covers all of them
        for (int offset = -11; offset <= 12; offset++) {
            String timeZone = "UTC" + ((offset < 0) ? "" : "+") + offset;
            DeserializedPlaceholderString twelveHours = DeserializedPlaceholderString.of("realtime_hour", "timezone", timeZone, "twelve_hour_format", "true");
            DeserializedPlaceholderString allHours = DeserializedPlaceholderString.of("realtime_hour", "timezone", timeZone);
            String result;
            int hour;
            do {
                hour = Integer.parseInt(placeholder.getReplacementFor(allHours));
                result = placeholder.getReplacementFor(twelveHours);
                // The hour can change between the calls
            } while (hour != Integer.parseInt(placeholder.getReplacementFor(allHours)));
            assertEquals(RealtimePlaceholder.toTwoDigits(((hour % 12) == 0) ? 12 : (hour % 12)), result);
        }
    }

}
