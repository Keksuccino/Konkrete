package de.keksuccino.persephone.media.video.container;

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Turns the language codes in video files into language tags (BCP 47). Most files have codes with three letters (ISO 639-2), but BCP 47 wants the ones with two letters if there are some.
 */
@ApiStatus.Internal
public final class LanguageTags {

    private static final String UNDETERMINED = "und";
    /** Some languages have two different codes with three letters. Java only knows one of them, these are the others. */
    private static final String[] BIBLIOGRAPHIC_CODES = {
            "alb", "sq", "arm", "hy", "baq", "eu", "bur", "my", "chi", "zh", "cze", "cs", "dut", "nl", "fre", "fr", "geo", "ka", "ger", "de",
            "gre", "el", "ice", "is", "mac", "mk", "mao", "mi", "may", "ms", "per", "fa", "rum", "ro", "slo", "sk", "tib", "bo", "wel", "cy"
    };
    private static final Map<String, String> SHORT_CODES = createShortCodes();

    private LanguageTags() {
    }

    private static Map<String, String> createShortCodes() {
        Map<String, String> codes = new HashMap<>();
        for (String language : Locale.getISOLanguages()) {
            Locale locale = Locale.forLanguageTag(language);
            // Java lists a few languages with codes that are outdated, the tag has the right one
            codes.put(locale.getISO3Language(), locale.toLanguageTag());
        }
        for (int i = 0; i < BIBLIOGRAPHIC_CODES.length; i += 2) codes.put(BIBLIOGRAPHIC_CODES[i], BIBLIOGRAPHIC_CODES[i + 1]);
        return codes;
    }

    /**
     * Turns the language code of a track into the shortest language tag for it, like "ger" and "deu" into "de". Everything behind the language stays, so "pt_BR" gets "pt-BR". Languages without a code
     * with two letters keep the one with three.
     *
     * @param code A code with three letters like "ger", or a language tag like "pt-BR".
     * @return NULL if it doesn't stand for a language, like "und" (undetermined).
     */
    @Nullable
    public static String normalize(@NotNull String code) {
        String tag = Locale.forLanguageTag(code.replace('_', '-')).toLanguageTag();
        int end = tag.indexOf('-');
        String language = (end < 0) ? tag : tag.substring(0, end);
        if (language.equals(UNDETERMINED)) return null;
        String shortCode = SHORT_CODES.get(language);
        return (shortCode == null) ? tag : (shortCode + tag.substring(language.length()));
    }

    /**
     * Tells how well something in one language fits for somebody who wants to read another one. Of several texts, the one with the highest number is the best.
     *
     * @param tag From {@link #normalize(String)}. NULL if nobody knows the language.
     * @return 0 if it's a different language or an unknown one. Everything else is the right language. It's higher if the script and the country are the right ones too, which matters for Chinese and
     * Portuguese, for example.
     */
    public static int getMatch(@Nullable String tag, @NotNull Locale wanted) {
        if (tag == null) return 0;
        Locale locale = Locale.forLanguageTag(tag);
        if (!locale.getLanguage().equals(wanted.getLanguage())) return 0;
        return 1 + 3 * getMatch(getScript(locale), getScript(wanted)) + getMatch(locale.getCountry(), wanted.getCountry());
    }

    /**
     * If one of them isn't known, that's better than a wrong one, but not as good as the right one.
     */
    private static int getMatch(String subtag, String wanted) {
        if (subtag.isEmpty() || wanted.isEmpty()) return 1;
        return subtag.equals(wanted) ? 2 : 0;
    }

    /**
     * Chinese is the only common language whose tags often leave out the script although it isn't clear without the country.
     */
    private static String getScript(Locale locale) {
        if (!locale.getScript().isEmpty() || !locale.getLanguage().equals("zh")) return locale.getScript();
        return switch (locale.getCountry()) {
            case "TW", "HK", "MO" -> "Hant";
            case "CN", "SG" -> "Hans";
            default -> "";
        };
    }

}
