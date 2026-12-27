package de.keksuccino.persephone.text;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import java.time.Duration;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class TextFormatterTest {

    @ParameterizedTest
    @CsvSource({"0,0:00,0s", "999,0:00,999ms", "7999,0:07,7s", "309000,5:09,5m 9s", "3909000,1:05:09,1h 5m 9s", "93600000,26:00:00,1d 2h", "86403000,24:00:03,1d 3s", "-65000,-1:05,-1m 5s", "-20,0:00,-20ms"})
    void formatsDurations(long millis, String expectedClock, String expectedText) {
        assertEquals(expectedClock, TextFormatter.formatClock(Duration.ofMillis(millis)));
        assertEquals(expectedText, TextFormatter.formatDuration(Duration.ofMillis(millis)));
    }

    @Test
    void limitsTheUnitsOfDurations() {
        Duration duration = Duration.ofDays(1).plusHours(2).plusMinutes(5).plusSeconds(3);
        assertEquals("1d 2h", TextFormatter.formatDuration(duration, 2));
        assertEquals("1d", TextFormatter.formatDuration(duration, 1));
        // Units that are 0 count too, because "1d 3s" would look more exact than it is
        assertEquals("1d", TextFormatter.formatDuration(Duration.ofDays(1).plusSeconds(3), 2));
        assertEquals("0s", TextFormatter.formatDuration(Duration.ofNanos(5), 1));
        assertThrows(IllegalArgumentException.class, () -> TextFormatter.formatDuration(duration, 0));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {"0|0", "999|999", "-999|-999", "1000|1,000", "-1000|-1,000", "12345|12,345", "123456|123,456", "1234567|1,234,567", "-9223372036854775808|-9,223,372,036,854,775,808"})
    void groupsDigits(long number, String expected) {
        assertEquals(expected, TextFormatter.groupDigits(number));
        assertEquals(expected.replace(",", ". "), TextFormatter.groupDigits(number, ". "));
    }

    @Test
    void joinsLists() {
        assertEquals("a, b and c", TextFormatter.joinList(List.of("a", "b", "c"), ", ", " and "));
        assertEquals("1 and 2", TextFormatter.joinList(List.of(1, 2), ", ", " and "));
        assertEquals("a", TextFormatter.joinList(List.of("a"), ", ", " and "));
        assertEquals("", TextFormatter.joinList(List.of(), ", ", " and "));
        assertEquals(", ", TextFormatter.joinList(List.of("", ""), "; ", ", "));
    }

}
