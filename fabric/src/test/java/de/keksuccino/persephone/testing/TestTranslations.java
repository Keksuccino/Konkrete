package de.keksuccino.persephone.testing;

import net.minecraft.locale.Language;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.util.FormattedCharSequence;
import org.jetbrains.annotations.NotNull;
import java.util.Map;

/**
 * Replaces the translations of the game, so tests don't depend on the real ones.
 */
public final class TestTranslations {

    private TestTranslations() {
    }

    /**
     * Stays like this for all tests that come after it, so always put the original language back with {@link Language#inject(Language)}.
     */
    public static void useTranslations(@NotNull Map<String, String> translations) {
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
