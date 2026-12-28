package de.keksuccino.persephone.placeholder.placeholders.advanced;

import de.keksuccino.persephone.placeholder.DeserializedPlaceholderString;
import net.minecraft.locale.Language;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class LocalizationPlaceholderTest {

    private static String translate(String key) {
        return new LocalizationPlaceholder().getReplacementFor(DeserializedPlaceholderString.of("local", "key", key));
    }

    @Test
    void asksFallbacksOnlyForUnknownKeys() {
        LocalizationPlaceholder.addFallback(key -> key.equals("persephone.test.fallback") ? "found" : null);
        LocalizationPlaceholder.addFallback(key -> key.equals("persephone.test.fallback") ? "too late" : key);
        assertEquals("found", translate("persephone.test.fallback"));
        assertEquals("persephone.test.unknown", translate("persephone.test.unknown"));
        assertEquals(Language.getInstance().getOrDefault("gui.done"), translate("gui.done"));
        assertNull(new LocalizationPlaceholder().getReplacementFor(DeserializedPlaceholderString.of("local")));
    }

    @Test
    void handlesPercentSignsLikeMinecraft() {
        // The text of this key has "%s%%" in it, and there are no arguments
        assertTrue(translate("options.percent_value").startsWith("Format error: "));
        // Keys can have percent signs too
        assertEquals("100%", translate("100%%"));
    }

}
