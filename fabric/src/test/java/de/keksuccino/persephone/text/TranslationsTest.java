package de.keksuccino.persephone.text;

import net.minecraft.ChatFormatting;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.util.FormattedCharSequence;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class TranslationsTest {

    private final Language originalLanguage = Language.getInstance();

    @AfterEach
    void restoreLanguage() {
        Language.inject(this.originalLanguage);
    }

    @Test
    void getsLinesOfOneTranslation() {
        useTranslations(Map.of("text", "One\nTwo %s\n\n§cThree %s\nfour", "text.1", "unused"));
        assertEquals(List.of("One", "Two 5", "", "§cThree x y", "§cfour"), getLines("text", 5, Component.literal("§lx y").withStyle(ChatFormatting.BLUE)));
    }

    @Test
    void getsNumberedLines() {
        useTranslations(Map.of("text.1", "One %1$s", "text.2", "Two\nThree %2$s", "text.4", "unused"));
        assertEquals(List.of("One a", "Two", "Three b"), getLines("text", "a", "b"));
    }

    @Test
    void survivesBrokenAndMissingTranslations() {
        useTranslations(Map.of("broken", "100% %s", "percent", "100%%"));
        assertEquals(List.of("100% %s"), getLines("broken", "a"));
        assertEquals(List.of("100%"), getLines("percent"));
        assertEquals(List.of("missing"), getLines("missing", "a"));
        assertTrue(Translations.exists("broken"));
        assertFalse(Translations.exists("missing"));
    }

    @Test
    void usesTheNumberFormatOfTheLanguage() {
        useTranslations(Map.of("persephone.text.digit_group_separator", "."));
        assertEquals("-1.234.567", Translations.formatNumber(-1234567L));
        useTranslations(Map.of());
        assertEquals("1,000", Translations.formatNumber(1000L));
    }

    private static List<String> getLines(String key, Object... arguments) {
        return Translations.getLines(key, arguments).stream().map(ComponentConverter::toLegacyText).toList();
    }

    private static void useTranslations(Map<String, String> translations) {
        Language.inject(new Language() {

            @Override
            public String getOrDefault(String key, String fallback) {
                return translations.getOrDefault(key, fallback);
            }

            @Override
            public boolean has(String key) {
                return translations.containsKey(key);
            }

            @Override
            public boolean isDefaultRightToLeft() {
                return false;
            }

            @Override
            public FormattedCharSequence getVisualOrder(FormattedText text) {
                throw new UnsupportedOperationException();
            }

        });
    }

}
