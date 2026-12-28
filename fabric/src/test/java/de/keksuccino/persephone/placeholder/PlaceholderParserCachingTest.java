package de.keksuccino.persephone.placeholder;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static de.keksuccino.persephone.placeholder.TestPlaceholders.counter;
import static de.keksuccino.persephone.placeholder.TestPlaceholders.echo;
import static org.junit.jupiter.api.Assertions.assertEquals;

class PlaceholderParserCachingTest {

    @AfterEach
    void removeDurations() {
        PlaceholderParser.removeCachingDuration("caching_test_a");
        PlaceholderParser.removeCachingDuration("caching_test_b");
    }

    @Test
    void shortestDurationOfAllModsCounts() {
        long defaultDuration = PlaceholderParser.getCachingDuration();
        PlaceholderParser.setCachingDuration("caching_test_a", () -> defaultDuration + 500L);
        assertEquals(defaultDuration + 500L, PlaceholderParser.getCachingDuration());
        PlaceholderParser.setCachingDuration("caching_test_b", () -> defaultDuration + 100L);
        assertEquals(defaultDuration + 100L, PlaceholderParser.getCachingDuration());
        PlaceholderParser.setCachingDuration("caching_test_b", () -> -5L);
        assertEquals(0L, PlaceholderParser.getCachingDuration());
        PlaceholderParser.removeCachingDuration("caching_test_b");
        assertEquals(defaultDuration + 500L, PlaceholderParser.getCachingDuration());
        PlaceholderParser.removeCachingDuration("caching_test_a");
        assertEquals(defaultDuration, PlaceholderParser.getCachingDuration());
    }

    @Test
    void resultsStayUntilTheyGetCleared() {
        PlaceholderParser.setCachingDuration("caching_test_a", () -> 600_000L);
        String text = counter("caching_test_text");
        assertEquals("1", PlaceholderParser.replacePlaceholders(text));
        assertEquals("1", PlaceholderParser.replacePlaceholders(text));
        PlaceholderParser.clearCachedResults();
        assertEquals("2", PlaceholderParser.replacePlaceholders(text));
        assertEquals("2", PlaceholderParser.replacePlaceholders(text));

        String value = counter("caching_test_value");
        assertEquals("1", PlaceholderParser.replacePlaceholders(echo(value)));
        // Another text with the same value, so only the cached value can answer without parsing it again
        assertEquals("1|", PlaceholderParser.replacePlaceholders(echo(value) + "|"));
        PlaceholderParser.clearCachedResults();
        assertEquals("2||", PlaceholderParser.replacePlaceholders(echo(value) + "||"));
    }

    @Test
    void nothingGetsCachedWithoutADuration() {
        PlaceholderParser.setCachingDuration("caching_test_a", () -> 0L);
        String text = counter("caching_test_off");
        assertEquals("1", PlaceholderParser.replacePlaceholders(text));
        assertEquals("2", PlaceholderParser.replacePlaceholders(text));
    }

}
