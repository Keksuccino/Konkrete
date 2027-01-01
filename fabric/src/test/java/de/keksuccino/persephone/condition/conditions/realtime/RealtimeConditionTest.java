package de.keksuccino.persephone.condition.conditions.realtime;

import de.keksuccino.persephone.condition.ConditionContext;
import de.keksuccino.persephone.parameter.ParameterValues;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.InstantSource;
import java.time.Month;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Calendar;
import java.util.GregorianCalendar;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;

import static org.junit.jupiter.api.Assertions.*;

class RealtimeConditionTest {

    /** A Sunday. */
    private static final Instant TIME = Instant.parse("2027-02-28T17:05:09Z");

    // ---------------------------------------- Values ----------------------------------------

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "year | 2027 | 2026",
            "month | february | march",
            "day | 28 | 27",
            "week_day | sunday | monday",
            "hour | 17 | 5",
            "minute | 5 | 9",
            "second | 9 | 5"
    })
    void looksAtItsOwnPartOfTheTime(String unit, String current, String other) {
        assertTrue(isMet(unit, current, TIME, "UTC"));
        assertFalse(isMet(unit, other, TIME, "UTC"));
        assertTrue(isMet(unit, other + "," + current, TIME, "UTC"));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "minute | 5.0", "minute | 05", "minute | ' 4 , 5 '",
            "month | 2", "month | 02", "month | 2.0", "month | FEBRUARY", "month | 'january, 2'",
            "week_day | 1", "week_day | 01", "week_day | 1.0", "week_day | Sunday", "week_day | nonsense,sunday"
    })
    void numbersAndOptionsCanLookDifferent(String unit, String value) {
        assertTrue(isMet(unit, value, TIME, "UTC"));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {"minute | ''", "minute | ,", "minute | nonsense", "minute | 5.5", "month | ''", "month | nonsense", "month | 0", "week_day | 7", "week_day | 8"})
    void valuesThatMakeNoSenseAreNeverMet(String unit, String value) {
        assertFalse(isMet(unit, value, TIME, "UTC"));
    }

    @Test
    void weekDaysHaveTheNumbersOfCalendars() {
        Calendar calendar = new GregorianCalendar(TimeZone.getTimeZone("UTC"), Locale.ROOT);
        for (int i = 0; i < 7; i++) {
            Instant time = TIME.plusSeconds(i * 86_400L);
            calendar.setTimeInMillis(time.toEpochMilli());
            String name = DayOfWeek.from(time.atOffset(ZoneOffset.UTC)).name();
            for (int number = 1; number <= 7; number++) assertEquals(number == calendar.get(Calendar.DAY_OF_WEEK), isMet("week_day", Integer.toString(number), time, "UTC"), name + " " + number);
            assertTrue(isMet("week_day", name, time, "UTC"), name);
        }
    }

    @Test
    void monthsHaveNumbersFromOneToTwelve() {
        for (Month month : Month.values()) {
            Instant time = TIME.atOffset(ZoneOffset.UTC).withDayOfMonth(1).withMonth(month.getValue()).toInstant();
            for (int number = 1; number <= 12; number++) assertEquals(number == month.getValue(), isMet("month", Integer.toString(number), time, "UTC"), month + " " + number);
        }
    }

    // ---------------------------------------- Time ----------------------------------------

    @Test
    void usesTheTimeZone() {
        Instant newYearInTokyo = Instant.parse("2027-12-31T23:30:00Z");
        Map<String, String> utc = Map.of("year", "2027", "month", "december", "day", "31", "week_day", "friday", "hour", "23");
        Map<String, String> tokyo = Map.of("year", "2028", "month", "january", "day", "1", "week_day", "saturday", "hour", "8");
        for (String unit : utc.keySet()) {
            assertTrue(isMet(unit, utc.get(unit), newYearInTokyo, "UTC"), unit);
            assertFalse(isMet(unit, utc.get(unit), newYearInTokyo, "Asia/Tokyo"), unit);
            assertTrue(isMet(unit, tokyo.get(unit), newYearInTokyo, "Asia/Tokyo"), unit);
        }
        assertTrue(isMet("minute", "0", newYearInTokyo, "+05:30"));
    }

    @Test
    void usesTheTimeZoneOfTheSystemWithoutAnotherOne() {
        String hour = Integer.toString(TIME.atZone(ZoneId.systemDefault()).getHour());
        for (String timeZone : List.of("system", "")) assertTrue(isMet("hour", hour, TIME, timeZone), timeZone);
    }

    @Test
    void neverMetInTimeZonesThatDontExist() {
        for (int hour = 0; hour < 24; hour++) assertFalse(isMet("hour", Integer.toString(hour), TIME, "nonsense"));
        assertTrue(isMet("hour", "2", TIME, "asia/tokyo"));
    }

    @Test
    void theYearDoesntDependOnTheCalendarOfTheSystem() {
        Locale previous = Locale.getDefault();
        try {
            Locale.setDefault(Locale.of("th", "TH"));
            assertTrue(isMet("year", "2027", TIME, "UTC"));
        } finally {
            Locale.setDefault(previous);
        }
    }

    private static boolean isMet(String unit, String value, Instant time, String timeZone) {
        InstantSource clock = InstantSource.fixed(time);
        RealtimeCondition condition = switch (unit) {
            case "year" -> RealtimeCondition.year(clock);
            case "month" -> RealtimeCondition.month(clock);
            case "day" -> RealtimeCondition.day(clock);
            case "week_day" -> RealtimeCondition.weekDay(clock);
            case "hour" -> RealtimeCondition.hour(clock);
            case "minute" -> RealtimeCondition.minute(clock);
            case "second" -> RealtimeCondition.second(clock);
            default -> throw new IllegalArgumentException(unit);
        };
        return condition.isMet(new ParameterValues(Map.of(unit, value, "timezone", timeZone)), ConditionContext.DEFAULT);
    }

}
