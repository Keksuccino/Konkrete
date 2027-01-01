package de.keksuccino.persephone.placeholder.placeholders.realtime;

import de.keksuccino.persephone.placeholder.DeserializedPlaceholderString;
import de.keksuccino.persephone.placeholder.placeholders.Placeholders;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import java.time.Year;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.*;

class RealtimePlaceholderTest {

    private static final RealtimePlaceholder OFFSET = new RealtimePlaceholder("test_offset", time -> Integer.toString(time.getOffset().getTotalSeconds() / 60));

    @ParameterizedTest
    @CsvSource({"Asia/Tokyo,540", "asia/tokyo,540", "' Asia/Tokyo ',540", "UTC,0", "Z,0", "UTC+2,120", "GMT-3,-180", "+05:30,330"})
    void usesTheTimeZone(String timeZone, String expectedMinutes) {
        // Twice, because the second one comes from the cache
        assertEquals(expectedMinutes, OFFSET.getReplacementFor(DeserializedPlaceholderString.of("test_offset", "timezone", timeZone)));
        assertEquals(expectedMinutes, OFFSET.getReplacementFor(DeserializedPlaceholderString.of("test_offset", "timezone", timeZone)));
    }

    @Test
    void usesTheOneOfTheSystemForEverythingElse() {
        String expected = Integer.toString(ZonedDateTime.now().getOffset().getTotalSeconds() / 60);
        for (String timeZone : new String[]{"system", "SYSTEM", "", " ", "nonsense"}) {
            assertEquals(expected, OFFSET.getReplacementFor(DeserializedPlaceholderString.of("test_offset", "timezone", timeZone)), timeZone);
        }
        assertEquals(expected, OFFSET.getReplacementFor(DeserializedPlaceholderString.of("test_offset")));
    }

    /** The calendar of Thai systems is 543 years ahead. */
    @Test
    void theYearDoesntDependOnTheCalendarOfTheSystem() {
        Locale previous = Locale.getDefault();
        try {
            Locale.setDefault(Locale.of("th", "TH"));
            int yearBefore = Year.now(ZoneOffset.UTC).getValue();
            int year = Integer.parseInt(Placeholders.REALTIME_YEAR.getReplacementFor(DeserializedPlaceholderString.of("realtime_year", "timezone", "UTC")));
            assertTrue((year >= yearBefore) && (year <= Year.now(ZoneOffset.UTC).getValue()), Integer.toString(year));
        } finally {
            Locale.setDefault(previous);
        }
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
