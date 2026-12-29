package de.keksuccino.persephone.media.subtitle.shape.script;

import de.keksuccino.persephone.media.subtitle.shape.unicode.SyllabicData;

/**
 * The categories and positions of characters that the shaping rules for the scripts of India use. They come from the properties of Unicode, with some exceptions. Words like matra and halant are
 * explained in the docs of the package {@link de.keksuccino.persephone.media.subtitle.shape.script script}.
 */
final class IndicCharacters {

    /** Categories. */
    static final int OTHER = 0;
    static final int CONSONANT = 1;
    /** Independent vowels, which stand alone. */
    static final int VOWEL = 2;
    /** A dot at a consonant that makes another sound out of it. */
    static final int NUKTA = 3;
    /** Removes the vowel of a consonant, and connects it with the next one. {@link IndicScript} calls it virama. */
    static final int HALANT = 4;
    static final int NON_JOINER = 5;
    static final int JOINER = 6;
    /** Matras: vowel signs that belong to a consonant. */
    static final int MATRA = 7;
    /** Signs like anusvara and visarga at the end of a syllable. */
    static final int SYLLABLE_MODIFIER = 8;
    /** Accents of old Vedic texts, which come at the end of a syllable. */
    static final int VEDIC_MARK = 9;
    /** Digits and other characters that can have marks like a consonant. */
    static final int PLACEHOLDER = 10;
    static final int DOTTED_CIRCLE = 11;
    /** A matra that can come behind a syllable modifier. */
    static final int LATE_MATRA = 12;
    /** The letter ra in the form that it has on top of the next consonant, as a character of its own. */
    static final int REPHA = 13;
    /** The letter ra, which gets special forms next to other consonants. */
    static final int RA = 14;
    /** Consonants that are signs behind all other consonants and before the vowel signs. */
    static final int MEDIAL_CONSONANT = 15;
    /** Signs that are a syllable of their own, like the avagraha. */
    static final int SYMBOL = 16;
    /** A consonant at the start of a syllable that stands on top of the next one, without a halant between them. */
    static final int STACKED_CONSONANT = 17;
    /** Small digits behind a letter. Like syllable modifiers, but they can also stand alone. */
    static final int SMALL_DIGIT = 18;

    /** The names of the categories in {@link #GRAMMAR}. */
    private static final String[] NAMES = {"X", "C", "V", "N", "H", "ZWNJ", "ZWJ", "M", "SM", "VD", "Placeholder", "DottedCircle", "MPst", "Repha", "Ra", "CM", "Symbol", "CS", "Digit"};

    /** The kinds of syllables, which are the rules of {@link #GRAMMAR}. */
    static final int CONSONANT_SYLLABLE = 0;
    static final int VOWEL_SYLLABLE = 1;
    static final int STANDALONE_SYLLABLE = 2;
    static final int SYMBOL_SYLLABLE = 3;
    static final int NO_SYLLABLE = 4;
    /** Starts with something that needs a consonant. It gets a dotted circle instead. */
    static final int BROKEN_SYLLABLE = 5;

    static final SyllableGrammar GRAMMAR = new SyllableGrammar(NAMES, new String[] {
            "c", "C | Ra",
            "n", "N N?",
            "joiner", "ZWJ | ZWNJ",
            "reph", "Ra H | Repha",
            "cn", "c ZWJ? n?",
            "matra", "joiner* (M | sm? MPst) N? H?",
            "sm", "SM | Digit",
            "tail", "(joiner? sm sm? ZWNJ?)? VD*",
            "halant", "joiner? H (ZWJ N?)?",
            "ending", "halant | H ZWNJ | matra*",
            "rest", "(halant cn)* CM? ending tail"
    }, new String[] {
            "(Repha | CS)? cn rest",
            "reph? V n? (ZWJ | rest)",
            "((Repha | CS)? Placeholder | reph? DottedCircle) n? rest",
            "Symbol N? tail",
            "Digit",
            "reph? n? rest"
    });

    /**
     * Positions: {@link IndicInitialOrder} sorts the parts of a syllable by these numbers, so their order must not change. The names are the ones of the specification, which calls the base main, the
     * consonants below it subjoined, and the ones behind it post. The positions before and after these parts are for vowel signs and for the reph, because every script wants to have them in another
     * place.
     */
    static final int POSITION_REPH = 1;
    /** Vowel signs in front of the base. */
    static final int POSITION_PRE_MATRA = 2;
    /** All consonants before the base. */
    static final int POSITION_PRE_CONSONANT = 3;
    static final int POSITION_BASE = 4;
    static final int POSITION_AFTER_MAIN = 5;
    static final int POSITION_ABOVE = 6;
    static final int POSITION_BEFORE_SUBJOINED = 7;
    static final int POSITION_BELOW = 8;
    static final int POSITION_AFTER_SUBJOINED = 9;
    static final int POSITION_BEFORE_POST = 10;
    static final int POSITION_POST = 11;
    static final int POSITION_AFTER_POST = 12;
    /** Signs at the end, like anusvara and Vedic marks. */
    static final int POSITION_MODIFIER = 13;
    static final int POSITION_END = 14;

    private static final int GURMUKHI_UDAAT = 0x0A51;

    private IndicCharacters() {
    }

    static int getCategory(int codepoint) {
        switch (codepoint) {
            case 0x0930, 0x09B0, 0x09F0, 0x0A30, 0x0AB0, 0x0B30, 0x0BB0, 0x0C30, 0x0CB0, 0x0D30 -> {
                return RA;
            }
            // Accents that behave like anusvara
            case 0x0953, 0x0954, 0x11301, 0x11302, 0x11303 -> {
                return SYLLABLE_MODIFIER;
            }
            case 0x0A40 -> {
                return LATE_MATRA;
            }
            case GURMUKHI_UDAAT -> {
                return MATRA;
            }
            case 0x0A72, 0x0A73, 0x1CF5, 0x1CF6 -> {
                return CONSONANT;
            }
            case 0x1CE2, 0x1CE3, 0x1CE4, 0x1CE5, 0x1CE6, 0x1CE7, 0x1CE8, 0x1CED -> {
                return VEDIC_MARK;
            }
            case 0xA8F2, 0xA8F3, 0xA8F4, 0xA8F5, 0xA8F6, 0xA8F7, 0x1CE9, 0x1CEA, 0x1CEB, 0x1CEC, 0x1CEE, 0x1CEF, 0x1CF0, 0x1CF1 -> {
                return SYMBOL;
            }
            case 0x0AFB, 0x0B55, 0x1133B, 0x1133C -> {
                return NUKTA;
            }
            case 0x09FC, 0x0C80, 0x0D04, 0x2015, 0x2022, 0x25FB, 0x25FC, 0x25FD, 0x25FE -> {
                return PLACEHOLDER;
            }
            case 0x00B2, 0x00B3 -> {
                return SMALL_DIGIT;
            }
            case 0x25CC -> {
                return DOTTED_CIRCLE;
            }
            default -> {
            }
        }
        // Other scripts have different rules, even if some of their characters can be next to the ones here
        boolean hasRules = codepoint < 0x0100 || codepoint >= 0x0900 && codepoint < 0x0D80 || codepoint >= 0x1CD0 && codepoint < 0x1D00 || codepoint >= 0x2000 && codepoint < 0x2070 || codepoint >= 0xA8E0 && codepoint < 0xA900;
        if (!hasRules) {
            return OTHER;
        }
        return switch (SyllabicData.getCategory(codepoint)) {
            case SyllabicData.AVAGRAHA -> SYMBOL;
            case SyllabicData.BINDU, SyllabicData.GEMINATION_MARK, SyllabicData.SYLLABLE_MODIFIER, SyllabicData.VISARGA -> SYLLABLE_MODIFIER;
            case SyllabicData.CANTILLATION_MARK -> VEDIC_MARK;
            case SyllabicData.CONSONANT, SyllabicData.CONSONANT_DEAD, SyllabicData.CONSONANT_HEAD_LETTER, SyllabicData.CONSONANT_INITIAL_POSTFIXED -> CONSONANT;
            case SyllabicData.CONSONANT_FINAL, SyllabicData.CONSONANT_MEDIAL, SyllabicData.CONSONANT_SUBJOINED, SyllabicData.CONSONANT_SUCCEEDING_REPHA -> MEDIAL_CONSONANT;
            case SyllabicData.CONSONANT_PLACEHOLDER, SyllabicData.NUMBER, SyllabicData.NUMBER_JOINER, SyllabicData.BRAHMI_JOINING_NUMBER -> PLACEHOLDER;
            case SyllabicData.CONSONANT_PRECEDING_REPHA -> REPHA;
            case SyllabicData.CONSONANT_WITH_STACKER -> STACKED_CONSONANT;
            case SyllabicData.VIRAMA, SyllabicData.INVISIBLE_STACKER -> HALANT;
            case SyllabicData.JOINER -> JOINER;
            case SyllabicData.NON_JOINER -> NON_JOINER;
            case SyllabicData.NUKTA, SyllabicData.TONE_MARK -> NUKTA;
            case SyllabicData.VOWEL_DEPENDENT, SyllabicData.PURE_KILLER, SyllabicData.CONSONANT_KILLER -> MATRA;
            case SyllabicData.VOWEL, SyllabicData.VOWEL_INDEPENDENT -> VOWEL;
            default -> OTHER;
        };
    }

    /**
     * If something with a certain category can be the base of a syllable. That's not only true for consonants, but also for independent vowels, placeholders and the dotted circle.
     */
    static boolean isConsonant(int category) {
        return switch (category) {
            // Vowels and placeholders can be the base of a syllable, too
            case CONSONANT, STACKED_CONSONANT, RA, MEDIAL_CONSONANT, VOWEL, PLACEHOLDER, DOTTED_CIRCLE -> true;
            default -> false;
        };
    }

    static boolean isMatra(int category) {
        return category == MATRA || category == LATE_MATRA;
    }

    static boolean isJoiner(int category) {
        return category == JOINER || category == NON_JOINER;
    }

    /**
     * The position that a character has before {@link IndicInitialOrder} looks at the whole syllable. Everything that can be the base gets {@link #POSITION_BASE}.
     */
    static int getPosition(int codepoint, int category) {
        if (isConsonant(category)) {
            return POSITION_BASE;
        }
        if (isMatra(category)) {
            return getMatraPosition(codepoint);
        }
        if (category == SYLLABLE_MODIFIER || category == SMALL_DIGIT || category == VEDIC_MARK || category == SYMBOL) {
            // The specification has another place for the bindu of Oriya
            return (codepoint == 0x0B01) ? POSITION_BEFORE_SUBJOINED : POSITION_MODIFIER;
        }
        return POSITION_END;
    }

    /**
     * Where matras get sorted to. The specification has a table for every script.
     */
    private static int getMatraPosition(int codepoint) {
        if (codepoint == GURMUKHI_UDAAT) {
            return POSITION_BELOW;
        }
        // The blocks of the scripts from Devanagari to Malayalam have 0x80 characters each
        int block = codepoint >> 7;
        return switch (SyllabicData.getPosition(codepoint)) {
            case SyllabicData.POSITION_LEFT -> POSITION_PRE_MATRA;
            case SyllabicData.POSITION_RIGHT, SyllabicData.POSITION_BOTTOM_AND_RIGHT, SyllabicData.POSITION_LEFT_AND_RIGHT, SyllabicData.POSITION_TOP_AND_BOTTOM_AND_RIGHT, SyllabicData.POSITION_TOP_AND_LEFT_AND_RIGHT, SyllabicData.POSITION_TOP_AND_RIGHT -> switch (block) {
                case ScriptBlocks.BENGALI, ScriptBlocks.GURMUKHI, ScriptBlocks.GUJARATI, ScriptBlocks.ORIYA, ScriptBlocks.TAMIL, ScriptBlocks.MALAYALAM -> POSITION_AFTER_POST;
                case ScriptBlocks.TELUGU -> (codepoint <= 0x0C42) ? POSITION_BEFORE_SUBJOINED : POSITION_AFTER_SUBJOINED;
                case ScriptBlocks.KANNADA -> (codepoint < 0x0CC3 || codepoint > 0x0CD6) ? POSITION_BEFORE_SUBJOINED : POSITION_AFTER_SUBJOINED;
                default -> POSITION_AFTER_SUBJOINED;
            };
            case SyllabicData.POSITION_TOP, SyllabicData.POSITION_TOP_AND_LEFT -> switch (block) {
                case ScriptBlocks.GURMUKHI -> POSITION_AFTER_POST;
                case ScriptBlocks.ORIYA -> POSITION_AFTER_MAIN;
                case ScriptBlocks.TELUGU, ScriptBlocks.KANNADA -> POSITION_BEFORE_SUBJOINED;
                default -> POSITION_AFTER_SUBJOINED;
            };
            case SyllabicData.POSITION_BOTTOM, SyllabicData.POSITION_TOP_AND_BOTTOM, SyllabicData.POSITION_TOP_AND_BOTTOM_AND_LEFT -> switch (block) {
                case ScriptBlocks.GURMUKHI, ScriptBlocks.GUJARATI, ScriptBlocks.TAMIL, ScriptBlocks.MALAYALAM -> POSITION_AFTER_POST;
                case ScriptBlocks.TELUGU, ScriptBlocks.KANNADA -> POSITION_BEFORE_SUBJOINED;
                default -> POSITION_AFTER_SUBJOINED;
            };
            default -> POSITION_END;
        };
    }

    /** The numbers of the blocks, which are the codepoints divided by 0x80. */
    private static final class ScriptBlocks {

        private static final int BENGALI = 0x0980 >> 7;
        private static final int GURMUKHI = 0x0A00 >> 7;
        private static final int GUJARATI = 0x0A80 >> 7;
        private static final int ORIYA = 0x0B00 >> 7;
        private static final int TAMIL = 0x0B80 >> 7;
        private static final int TELUGU = 0x0C00 >> 7;
        private static final int KANNADA = 0x0C80 >> 7;
        private static final int MALAYALAM = 0x0D00 >> 7;

    }

}
