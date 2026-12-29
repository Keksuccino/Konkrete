package de.keksuccino.persephone.media.subtitle;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Finds out if a text is Japanese, Korean or Chinese. The same Chinese characters look different in every country, so the right font for them depends on it. Tracks of videos tell their language, but files don't.
 */
final class EastAsianText {

    /** Common characters of the two ways to write Chinese. Each one is in the same place as its counterpart, which doesn't get used in the other one. */
    private static final String SIMPLIFIED = "们这来时说国过对会发没还为给让吗请么话头经现无爱开关间问听见实觉谁样两种个";
    private static final String TRADITIONAL = "們這來時說國過對會發沒還為給讓嗎請麼話頭經現無愛開關間問聽見實覺誰樣兩種個";
    /** At least one of this many lines is Chinese in every Chinese file. If there are less, they are signs in subtitles for a Japanese video. */
    private static final int MIN_CHINESE_PART = 10;
    /** More lines wouldn't change the result anymore. */
    private static final int MAX_LINES = 2000;

    private EastAsianText() {
    }

    /**
     * Compares how many lines there are in every language. Songs and signs can be in another one than the rest: many Chinese files also contain the Japanese lyrics.
     *
     * @param text UTF-8.
     * @return A language tag, or NULL if it's a text in another language.
     */
    @Nullable
    static String guessLanguage(byte @NotNull [] text) {
        int lines = 0;
        int japanese = 0;
        int korean = 0;
        int chinese = 0;
        int simplified = 0;
        int traditional = 0;
        boolean space = false;
        boolean kana = false;
        boolean hangul = false;
        boolean han = false;
        for (int i = 0; (i <= text.length) && ((japanese + korean + chinese) < MAX_LINES); i++) {
            if ((i == text.length) || (text[i] == '\n') || (text[i] == '\r')) {
                // Fonts inside of a script have thousands of lines, but none of them contains a space
                if (space) lines++;
                if (hangul) korean++;
                // Chinese lines never contain them, but nearly all Japanese ones do
                else if (kana) japanese++;
                else if (han) chinese++;
                space = kana = hangul = han = false;
                continue;
            }
            space |= text[i] == ' ';
            // All of the characters have three bytes
            if (((text[i] & 0xF0) != 0xE0) || ((i + 2) >= text.length)) continue;
            int character = ((text[i] & 0x0F) << 12) | ((text[i + 1] & 0x3F) << 6) | (text[i + 2] & 0x3F);
            i += 2;
            if (isKana(character)) kana = true;
            else if ((character >= 0xAC00) && (character <= 0xD7A3)) hangul = true;
            else if ((character >= 0x4E00) && (character <= 0x9FFF)) {
                han = true;
                if (SIMPLIFIED.indexOf(character) >= 0) simplified++;
                else if (TRADITIONAL.indexOf(character) >= 0) traditional++;
            }
        }
        if ((japanese + korean + chinese) == 0) return null;
        if ((korean >= japanese) && (korean >= chinese)) return "ko";
        if (japanese >= chinese) return "ja";
        if (((long) chinese * MIN_CHINESE_PART) < lines) return null;
        return (traditional > simplified) ? "zh-Hant" : "zh-Hans";
    }

    /**
     * Without punctuation, because Chinese texts use the dot between the parts of a name, too.
     */
    private static boolean isKana(int character) {
        return ((character >= 0x3041) && (character <= 0x3096)) || ((character >= 0x30A1) && (character <= 0x30FA));
    }

}
