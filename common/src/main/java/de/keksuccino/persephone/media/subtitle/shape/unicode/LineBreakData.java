package de.keksuccino.persephone.media.subtitle.shape.unicode;

/**
 * What characters do at the end of a line, for {@link de.keksuccino.persephone.media.subtitle.shape.LineBreaks}. The names are the ones of the property Line_Break in Unicode Standard Annex #14, because its rules are written with them.
 * The classes that depend on something else (AI, CJ, SA, SG and XX) don't exist here, they already are what rule LB1 turns them into.
 */
public final class LineBreakData {

    /** Letters and everything that has no other class. */
    public static final int AL = 0;
    /** Digits. */
    public static final int NU = 1;
    /** Opening brackets. */
    public static final int OP = 2;
    /** Closing brackets and punctuation for East Asian texts. */
    public static final int CL = 3;
    /** The round and square closing brackets. */
    public static final int CP = 4;
    /** Quotation marks. */
    public static final int QU = 5;
    /** Spaces and other characters that never allow a break. */
    public static final int GL = 6;
    /** Characters that can't be at the start of a line, like small kana. */
    public static final int NS = 7;
    /** Question marks and exclamation marks. */
    public static final int EX = 8;
    /** The slash. */
    public static final int SY = 9;
    /** Points, commas and colons. */
    public static final int IS = 10;
    /** Signs in front of a number, like currencies. */
    public static final int PR = 11;
    /** Signs behind a number, like percent and degrees. */
    public static final int PO = 12;
    /** Hebrew letters. */
    public static final int HL = 13;
    /** Chinese characters, kana, emojis and everything else that is a word of its own. */
    public static final int ID = 14;
    /** Ellipses. */
    public static final int IN = 15;
    /** The hyphen of the keyboard. */
    public static final int HY = 16;
    /** Other hyphens. */
    public static final int HH = 17;
    /** Spaces with a fixed width and other characters that allow a break behind them. */
    public static final int BA = 18;
    /** Characters that allow a break in front of them. */
    public static final int BB = 19;
    /** The long dash, which allows breaks at both sides. */
    public static final int B2 = 20;
    /** The invisible space, which always allows a break. */
    public static final int ZW = 21;
    /** Marks and control characters. They belong to the character before them. */
    public static final int CM = 22;
    /** The invisible character that forbids a break. */
    public static final int WJ = 23;
    /** Korean syllables without a final consonant. */
    public static final int H2 = 24;
    /** Korean syllables with a final consonant. */
    public static final int H3 = 25;
    /** Single parts of Korean syllables: the first consonant. */
    public static final int JL = 26;
    /** The vowel. */
    public static final int JV = 27;
    /** The final consonant. */
    public static final int JT = 28;
    /** Two of them are a flag. */
    public static final int RI = 29;
    /** Emojis that can have a skin color. */
    public static final int EB = 30;
    /** Skin colors. */
    public static final int EM = 31;
    /** Joins several emojis to a single one. */
    public static final int ZWJ = 32;
    /** Stands for an object that isn't text. */
    public static final int CB = 33;
    /** The normal space. */
    public static final int SP = 34;
    /** Characters that always end a line. */
    public static final int BK = 35;
    public static final int CR = 36;
    public static final int LF = 37;
    public static final int NL = 38;
    /** Consonants of scripts like Balinese, Javanese and Brahmi. */
    public static final int AK = 39;
    /** Characters in front of such a consonant that belong to it. */
    public static final int AP = 40;
    /** Such letters that need no vowel sign. */
    public static final int AS = 41;
    /** The sign for a consonant at the end of such a syllable. */
    public static final int VF = 42;
    /** The sign that connects two of these consonants. */
    public static final int VI = 43;

    /** Added to the class in the table if the character has the East_Asian_Width F, W or H. */
    private static final int EAST_ASIAN = 64;

    /**
     * One of the constants of this class.
     */
    public static int getLineBreakClass(int codepoint) {
        return getProperties(codepoint) & (EAST_ASIAN - 1);
    }

    /**
     * If a character is as wide as a Chinese one, or a narrow version of one that normally is.
     */
    public static boolean isEastAsian(int codepoint) {
        return (getProperties(codepoint) & EAST_ASIAN) != 0;
    }

    private static int getProperties(int codepoint) {
        // Most texts have nothing else
        if (codepoint >= 'a' && codepoint <= 'z') return AL;
        int value = UnicodeTables.find(UnicodeTables.LINE_BREAKS, codepoint);
        return (value >= 0) ? value : getDefaultProperties(codepoint);
    }

    /**
     * What a character has if {@link UnicodeTables#LINE_BREAKS} doesn't contain it. <b>The table only fits to exactly this method.</b> Whoever changes it has to make the table new.
     */
    private static int getDefaultProperties(int codepoint) {
        if (codepoint >= 0xAC00 && codepoint <= 0xD7A3) return ((codepoint - 0xAC00) % 28 == 0 ? H2 : H3) | EAST_ASIAN;
        boolean ideographic = codepoint >= 0x2E80 && codepoint <= 0xA4CF || codepoint >= 0xF900 && codepoint <= 0xFAFF || codepoint >= 0x17000 && codepoint <= 0x1B2FF || codepoint >= 0x1F000 && codepoint <= 0x1F7FF || codepoint >= 0x1F900 && codepoint <= 0x1FAFF || codepoint >= 0x20000 && codepoint <= 0x3FFFD;
        if (ideographic) return ID | EAST_ASIAN;
        return switch (Character.getType(codepoint)) {
            case Character.NON_SPACING_MARK, Character.COMBINING_SPACING_MARK, Character.ENCLOSING_MARK, Character.CONTROL, Character.FORMAT -> CM;
            case Character.DECIMAL_DIGIT_NUMBER -> NU;
            case Character.CURRENCY_SYMBOL -> PR;
            case Character.START_PUNCTUATION -> OP;
            case Character.END_PUNCTUATION -> CL;
            case Character.INITIAL_QUOTE_PUNCTUATION, Character.FINAL_QUOTE_PUNCTUATION -> QU;
            default -> AL;
        };
    }

    private LineBreakData() {
    }

}
