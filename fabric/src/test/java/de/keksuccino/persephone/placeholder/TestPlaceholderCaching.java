package de.keksuccino.persephone.placeholder;

import org.junit.jupiter.api.extension.AfterEachCallback;
import org.junit.jupiter.api.extension.BeforeEachCallback;
import org.junit.jupiter.api.extension.ExtensionContext;

/**
 * Turns the caching of {@link PlaceholderParser} off for every test of a class with {@code @ExtendWith(TestPlaceholderCaching.class)}.
 * Tests of such a class can turn it on with {@link #on()}. After every test, the default caching is back.
 */
public final class TestPlaceholderCaching implements BeforeEachCallback, AfterEachCallback {

    private static final String MOD_ID = "persephone_test";

    public static void off() {
        PlaceholderParser.setCachingDuration(MOD_ID, () -> 0L);
    }

    /** Caches results for so long that they stay usable for the whole test. Results that got cached before are gone. */
    public static void on() {
        PlaceholderParser.setCachingDuration(MOD_ID, () -> 600_000L);
    }

    @Override
    public void beforeEach(ExtensionContext context) {
        off();
    }

    @Override
    public void afterEach(ExtensionContext context) {
        PlaceholderParser.removeCachingDuration(MOD_ID);
    }

}
