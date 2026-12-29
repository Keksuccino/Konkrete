package de.keksuccino.persephone.media.subtitle.shape.unicode;

import java.util.Arrays;

/**
 * What role characters have in a syllable, for the scripts of India and Southeast Asia. The names are the ones of the properties Indic_Syllabic_Category and Indic_Positional_Category.
 */
public final class SyllabicData {

    public static final int OTHER = 0;
    public static final int AVAGRAHA = 1;
    public static final int BINDU = 2;
    public static final int BRAHMI_JOINING_NUMBER = 3;
    public static final int CANTILLATION_MARK = 4;
    public static final int CONSONANT = 5;
    public static final int CONSONANT_DEAD = 6;
    public static final int CONSONANT_FINAL = 7;
    public static final int CONSONANT_HEAD_LETTER = 8;
    public static final int CONSONANT_INITIAL_POSTFIXED = 9;
    public static final int CONSONANT_KILLER = 10;
    public static final int CONSONANT_MEDIAL = 11;
    public static final int CONSONANT_PLACEHOLDER = 12;
    public static final int CONSONANT_PRECEDING_REPHA = 13;
    public static final int CONSONANT_PREFIXED = 14;
    public static final int CONSONANT_SUBJOINED = 15;
    public static final int CONSONANT_SUCCEEDING_REPHA = 16;
    public static final int CONSONANT_WITH_STACKER = 17;
    public static final int GEMINATION_MARK = 18;
    public static final int INVISIBLE_STACKER = 19;
    public static final int JOINER = 20;
    public static final int MODIFYING_LETTER = 21;
    public static final int NON_JOINER = 22;
    public static final int NUKTA = 23;
    public static final int NUMBER = 24;
    public static final int NUMBER_JOINER = 25;
    public static final int PURE_KILLER = 26;
    public static final int REGISTER_SHIFTER = 27;
    public static final int REORDERING_KILLER = 28;
    public static final int SYLLABLE_MODIFIER = 29;
    public static final int TONE_LETTER = 30;
    public static final int TONE_MARK = 31;
    public static final int VIRAMA = 32;
    public static final int VISARGA = 33;
    public static final int VOWEL = 34;
    public static final int VOWEL_DEPENDENT = 35;
    public static final int VOWEL_INDEPENDENT = 36;

    /** Where a vowel or mark stands next to its consonant. */
    public static final int POSITION_NOT_APPLICABLE = 0;
    public static final int POSITION_BOTTOM = 1;
    public static final int POSITION_BOTTOM_AND_LEFT = 2;
    public static final int POSITION_BOTTOM_AND_RIGHT = 3;
    public static final int POSITION_LEFT = 4;
    public static final int POSITION_LEFT_AND_RIGHT = 5;
    public static final int POSITION_OVERSTRUCK = 6;
    public static final int POSITION_RIGHT = 7;
    public static final int POSITION_TOP = 8;
    public static final int POSITION_TOP_AND_BOTTOM = 9;
    public static final int POSITION_TOP_AND_BOTTOM_AND_LEFT = 10;
    public static final int POSITION_TOP_AND_BOTTOM_AND_RIGHT = 11;
    public static final int POSITION_TOP_AND_LEFT = 12;
    public static final int POSITION_TOP_AND_LEFT_AND_RIGHT = 13;
    public static final int POSITION_TOP_AND_RIGHT = 14;
    public static final int POSITION_VISUAL_ORDER_LEFT = 15;

    private static final int CATEGORY_MASK = 0x3F;
    private static final int POSITION_SHIFT = 6;

    public static int getCategory(int codepoint) {
        return find(codepoint) & CATEGORY_MASK;
    }

    public static int getPosition(int codepoint) {
        return find(codepoint) >> POSITION_SHIFT;
    }

    private static int find(int codepoint) {
        // Characters without an entry have both properties as 0
        return Math.max(0, UnicodeTables.find(UnicodeTables.SYLLABIC_DATA, codepoint));
    }

    /**
     * The same as {@link #getCategory(int)}, but with the changes that the Universal Shaping Engine needs.
     */
    public static int getUniversalCategory(int codepoint) {
        return findUniversal(codepoint) & CATEGORY_MASK;
    }

    /**
     * The same as {@link #getPosition(int)}, but with the changes that the Universal Shaping Engine needs.
     */
    public static int getUniversalPosition(int codepoint) {
        return findUniversal(codepoint) >> POSITION_SHIFT;
    }

    private static int findUniversal(int codepoint) {
        int data = UnicodeTables.find(UnicodeTables.UNIVERSAL_ADDITIONS, codepoint);
        return (data < 0) ? find(codepoint) : data;
    }

    /**
     * If two characters must not follow each other, because together they look like a single letter that has a character of its own. The text is written wrong then, and the shapers put a dotted
     * circle between both to show it.
     */
    public static boolean isDiscouraged(int first, int second) {
        int difference = second - first;
        return difference == (byte) difference && Arrays.binarySearch(UnicodeTables.DISCOURAGED_VOWELS, first << 8 | difference & 0xFF) >= 0;
    }

    private SyllabicData() {
    }

}
