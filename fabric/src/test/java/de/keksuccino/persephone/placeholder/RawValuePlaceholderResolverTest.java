package de.keksuccino.persephone.placeholder;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import static org.junit.jupiter.api.Assertions.assertEquals;

@ExtendWith(TestPlaceholderCaching.class)
class RawValuePlaceholderResolverTest {

    @Test
    void keepsParametersThatLookLikeFormattingCodes() {
        String url = "https://example.com/page?theme=" + TestPlaceholders.echo("dark") + "&embed=true&f=1&lang=en&r=0&0=k";

        assertEquals("https://example.com/page?theme=dark&embed=true&f=1&lang=en&r=0&0=k", new RawValuePlaceholderResolver().resolve(url));
    }

    @Test
    void keepsFormattingCodeLookalikesInNestedPlaceholderValues() {
        String path = "config/assets/" + TestPlaceholders.echo("a&eb" + TestPlaceholders.echo("c&fd")) + ".png";

        assertEquals("config/assets/a&ebc&fd.png", new RawValuePlaceholderResolver().resolve(path));
    }

    @Test
    void localVariablesWorkAndFollowTheirValues() {
        RawValuePlaceholderResolver resolver = new RawValuePlaceholderResolver();
        for (String value : new String[]{"1&a", "2&b"}) {
            assertEquals("?page=" + value + "&embed", resolver.resolve("?page=$$page&embed", LocalVariables.of("page", () -> value)));
        }
        assertEquals("?page=$$page&embed", resolver.resolve("?page=$$page&embed"));
    }

    @Test
    void valuesWithoutPlaceholdersStayUnchanged() {
        RawValuePlaceholderResolver resolver = new RawValuePlaceholderResolver();

        assertEquals("https://example.com/?a=1&embed=true&f=1", resolver.resolve("https://example.com/?a=1&embed=true&f=1"));
        assertEquals("", resolver.resolve(""));
    }

    @Test
    void followsChangingPlaceholderResults() {
        String key = "raw_value_resolver_changes";
        TestPlaceholders.setValue(key, "first");
        RawValuePlaceholderResolver resolver = new RawValuePlaceholderResolver();
        String url = "https://example.com/?page=" + TestPlaceholders.value(key) + "&embed=true";

        assertEquals("https://example.com/?page=first&embed=true", resolver.resolve(url));
        TestPlaceholders.setValue(key, "second");
        assertEquals("https://example.com/?page=second&embed=true", resolver.resolve(url));
    }

    @Test
    void onlyRunsTheFormattingPreservingParseAgainAfterAChange() {
        String key = "raw_value_resolver_evaluations";
        TestPlaceholders.setValue(key, "first");
        RawValuePlaceholderResolver resolver = new RawValuePlaceholderResolver();
        String url = "https://example.com/?page=" + TestPlaceholders.value(key) + "&embed=true";

        resolver.resolve(url);
        assertEquals(2, TestPlaceholders.evaluations(key));
        resolver.resolve(url);
        resolver.resolve(url);
        assertEquals(4, TestPlaceholders.evaluations(key));
        TestPlaceholders.setValue(key, "second");
        resolver.resolve(url);
        assertEquals(6, TestPlaceholders.evaluations(key));
    }

    @Test
    void resolvesAgainWhenOnlyTheRawValueChanges() {
        RawValuePlaceholderResolver resolver = new RawValuePlaceholderResolver();
        String placeholder = TestPlaceholders.echo("x");

        assertEquals("x&e", resolver.resolve(placeholder + "&e"));
        assertEquals("x§e", resolver.resolve(placeholder + "§e"));
    }

    /**
     * The cached result of other code can be older than the one of the slow parse.
     */
    @Test
    void neverRemembersResultsFromDifferentMomentsTogether() {
        TestPlaceholderCaching.on();
        String key = "raw_value_resolver_moments";
        String value = TestPlaceholders.value(key) + "&embed";
        RawValuePlaceholderResolver resolver = new RawValuePlaceholderResolver();
        TestPlaceholders.setValue(key, "old");
        PlaceholderParser.replacePlaceholders(value);
        TestPlaceholders.setValue(key, "new");

        assertEquals("new&embed", resolver.resolve(value));
        TestPlaceholders.setValue(key, "old");
        assertEquals("old&embed", resolver.resolve(value));
    }

}
