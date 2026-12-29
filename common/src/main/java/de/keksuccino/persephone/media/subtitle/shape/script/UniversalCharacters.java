package de.keksuccino.persephone.media.subtitle.shape.script;

import de.keksuccino.persephone.media.subtitle.shape.unicode.CharacterData;
import de.keksuccino.persephone.media.subtitle.shape.unicode.SyllabicData;

/**
 * The categories of characters from the specification of the Universal Shaping Engine. It has one set of rules for all complex scripts that don't have rules of their own, with the properties of
 * Unicode as the only description of a script. Words like repha and halant are explained in the docs of the package {@link de.keksuccino.persephone.media.subtitle.shape.script script}.
 */
final class UniversalCharacters {

    static final int OTHER = 0;
    static final int BASE = 1;
    /** Characters like dashes and the non-breaking space that can have marks. */
    static final int GENERIC_BASE = 2;
    /** Digits of Brahmi that can get connected. All other digits are a {@link #BASE}. */
    static final int NUMBER = 3;
    /** Connects two digits of Brahmi. */
    static final int NUMBER_JOINER = 4;
    static final int NON_JOINER = 5;
    /** A consonant at the start of a syllable that stands on top of the next one, without a halant between them. */
    static final int STACKED_CONSONANT = 6;
    /** A consonant that stands below the base, as a character of its own. */
    static final int SUBJOINED = 7;
    /** A visible sign that removes the vowel of a consonant. It can also connect the consonant with the next one. */
    static final int HALANT = 8;
    /** A halant that can also be part of a vowel. */
    static final int HALANT_VOWEL = 9;
    /** An invisible sign that connects two consonants. */
    static final int STACKER = 10;
    /** The {@link #STACKER} of the script Tai Tham. It has other rules, because it can also add consonants behind the vowel signs. */
    static final int SAKOT = 11;
    /** The signs of Batak that remove the vowel of a consonant. They never connect it with the next one, so the syllable ends there. */
    static final int REORDERING_KILLER = 12;
    /** The letter ra, and a few other letters, as a sign at the start of a syllable that has to move behind the base. It's a character of its own, or the font made it, see {@link UniversalShaper}. */
    static final int REPHA = 13;
    /** Marks for musical symbols. */
    static final int SYMBOL_ABOVE = 14;
    static final int SYMBOL_BELOW = 15;
    static final int MODIFIER_ABOVE = 16;
    static final int MODIFIER_BELOW = 17;
    static final int MEDIAL_BEFORE = 18;
    static final int MEDIAL_ABOVE = 19;
    static final int MEDIAL_BELOW = 20;
    static final int MEDIAL_BEHIND = 21;
    static final int VOWEL_BEFORE = 22;
    static final int VOWEL_ABOVE = 23;
    static final int VOWEL_BELOW = 24;
    static final int VOWEL_BEHIND = 25;
    static final int VOWEL_MODIFIER_BEFORE = 26;
    static final int VOWEL_MODIFIER_ABOVE = 27;
    static final int VOWEL_MODIFIER_BELOW = 28;
    static final int VOWEL_MODIFIER_BEHIND = 29;
    static final int FINAL_ABOVE = 30;
    static final int FINAL_BELOW = 31;
    static final int FINAL_BEHIND = 32;
    static final int FINAL_MODIFIER_ABOVE = 33;
    static final int FINAL_MODIFIER_BELOW = 34;
    static final int FINAL_MODIFIER_BEHIND = 35;
    /** Invisible characters that the grammar doesn't get to see. */
    static final int IGNORED = 36;
    /** Spaces, invisible characters and some brackets that end a syllable. Unlike {@link #OTHER}, they can't have marks. */
    static final int SPACE = 37;

    /** The names of the categories in {@link #GRAMMAR}, which are the ones of the specification. */
    private static final String[] NAMES = {
            "O", "B", "GB", "N", "HN", "ZWNJ", "CS", "SUB", "H", "HVM", "IS", "SK", "RK", "R", "SMAbv", "SMBlw", "CMAbv", "CMBlw", "MPre", "MAbv", "MBlw", "MPst", "VPre", "VAbv", "VBlw", "VPst", "VMPre",
            "VMAbv", "VMBlw", "VMPst", "FAbv", "FBlw", "FPst", "FMAbv", "FMBlw", "FMPst", null, null
    };

    /** The kinds of syllables, which are the rules of {@link #GRAMMAR}. */
    static final int SYMBOL_SYLLABLE = 0;
    static final int VIRAMA_SYLLABLE = 1;
    static final int SAKOT_SYLLABLE = 2;
    static final int STANDARD_SYLLABLE = 3;
    static final int NUMBER_JOINER_SYLLABLE = 4;
    static final int NUMERAL_SYLLABLE = 5;
    static final int NO_SYLLABLE = 6;
    /** Starts with something that needs a base. It gets a dotted circle instead. */
    static final int BROKEN_SYLLABLE = 7;

    static final SyllableGrammar GRAMMAR = new SyllableGrammar(NAMES, new String[] {
            "h", "H | HVM | IS | SK",
            "modifiers", "CMAbv* CMBlw* ((h B | SUB) CMAbv* CMBlw*)*",
            "medials", "MPre? MAbv? MBlw? MPst?",
            "vowels", "VPre* VAbv* VBlw* VPst* | H",
            "vowelModifiers", "HVM? VMPre* VMAbv* VMBlw* VMPst*",
            "finals", "FAbv* FBlw* FPst*",
            "finalModifiers", "FMAbv* FMBlw* | FMPst?",
            "start", "(R | CS)? B",
            "middle", "modifiers medials vowels vowelModifiers (SK B)*",
            "standardTail", "middle finals finalModifiers",
            "sakotTail", "middle SK",
            "viramaTail", "modifiers (IS | RK)",
            "numberJoinerTail", "(HN N)* HN",
            "numeralTail", "HN N (HN N)*",
            "symbolTail", "(SMAbv | SMBlw) (SMAbv | SMBlw)*",
            "tail", "standardTail | sakotTail | symbolTail | viramaTail"
    }, new String[] {
            "(O | (R | CS)? GB) tail? ZWNJ?",
            "start viramaTail ZWNJ?",
            "start sakotTail ZWNJ?",
            "start standardTail ZWNJ?",
            "N numberJoinerTail ZWNJ?",
            "N numeralTail? ZWNJ?",
            "FMPst",
            "R? (tail | numberJoinerTail | numeralTail) ZWNJ?"
    });

    private static final int NON_BREAKING_SPACE = 0xA0;

    private UniversalCharacters() {
    }

    static int getCategory(int codepoint) {
        switch (codepoint) {
            case 0x1A60 -> {
                return SAKOT;
            }
            case 0x0DCA -> {
                return HALANT_VOWEL;
            }
            case ']', '}', 0x27E7, 0x27E9, 0x2E23, 0x2E25 -> {
                return SPACE;
            }
            case 0x1B6B, 0x1B6D, 0x1B6E, 0x1B6F, 0x1B70, 0x1B71, 0x1B72, 0x1B73 -> {
                return SYMBOL_ABOVE;
            }
            case 0x1B6C -> {
                return SYMBOL_BELOW;
            }
            // Fonts depend on it that these are something else than what follows from the specification. The first ones are Tibetan signs, then Vedic marks, and anusvara and visarga of Grantha and Tirhuta
            case 0x0F18, 0x0F19 -> {
                return VOWEL_BELOW;
            }
            case 0x0F3E -> {
                return VOWEL_BEHIND;
            }
            case 0x0F3F -> {
                return VOWEL_BEFORE;
            }
            case 0x1CE2, 0x1CE3, 0x1CE4, 0x1CE5, 0x1CE6, 0x1CE7, 0x1CE8, 0x1CED -> {
                return VOWEL_MODIFIER_BELOW;
            }
            case 0x11302, 0x11303, 0x114C1 -> {
                return VOWEL_MODIFIER_ABOVE;
            }
            // The modifier letter of Tifinagh isn't a letter that marks belong to
            case 0x2D6F -> {
                return OTHER;
            }
            default -> {
            }
        }
        if (codepoint >= 0x0E00 && codepoint < 0x0F00) {
            // Thai and Lao have other rules
            return OTHER;
        }
        int type = Character.getType(codepoint);
        boolean letter = type == Character.OTHER_LETTER;
        if (type == Character.SPACE_SEPARATOR) {
            return (codepoint == NON_BREAKING_SPACE) ? GENERIC_BASE : SPACE;
        }
        return switch (SyllabicData.getUniversalCategory(codepoint)) {
            case SyllabicData.CONSONANT, SyllabicData.CONSONANT_HEAD_LETTER, SyllabicData.NUMBER, SyllabicData.TONE_LETTER, SyllabicData.VOWEL_INDEPENDENT -> BASE;
            case SyllabicData.CONSONANT_PLACEHOLDER -> GENERIC_BASE;
            case SyllabicData.AVAGRAHA -> letter ? BASE : OTHER;
            case SyllabicData.BINDU -> letter ? BASE : getVowelModifier(codepoint);
            case SyllabicData.CANTILLATION_MARK, SyllabicData.REGISTER_SHIFTER, SyllabicData.TONE_MARK, SyllabicData.VISARGA -> getVowelModifier(codepoint);
            case SyllabicData.CONSONANT_FINAL -> letter ? BASE : getFinal(codepoint);
            case SyllabicData.CONSONANT_SUCCEEDING_REPHA -> getFinal(codepoint);
            case SyllabicData.CONSONANT_MEDIAL -> letter ? BASE : getMedial(codepoint);
            case SyllabicData.CONSONANT_INITIAL_POSTFIXED -> getMedial(codepoint);
            case SyllabicData.CONSONANT_SUBJOINED -> letter ? BASE : SUBJOINED;
            case SyllabicData.VOWEL, SyllabicData.VOWEL_DEPENDENT -> letter ? BASE : getVowel(codepoint);
            case SyllabicData.PURE_KILLER -> getVowel(codepoint);
            case SyllabicData.NUKTA, SyllabicData.GEMINATION_MARK, SyllabicData.CONSONANT_KILLER -> (SyllabicData.getUniversalPosition(codepoint) == SyllabicData.POSITION_TOP) ? MODIFIER_ABOVE : MODIFIER_BELOW;
            case SyllabicData.SYLLABLE_MODIFIER -> switch (SyllabicData.getUniversalPosition(codepoint)) {
                case SyllabicData.POSITION_TOP -> FINAL_MODIFIER_ABOVE;
                case SyllabicData.POSITION_BOTTOM -> FINAL_MODIFIER_BELOW;
                default -> FINAL_MODIFIER_BEHIND;
            };
            case SyllabicData.CONSONANT_PRECEDING_REPHA, SyllabicData.CONSONANT_PREFIXED -> REPHA;
            case SyllabicData.CONSONANT_WITH_STACKER -> STACKED_CONSONANT;
            case SyllabicData.VIRAMA -> HALANT;
            case SyllabicData.INVISIBLE_STACKER -> STACKER;
            case SyllabicData.REORDERING_KILLER -> REORDERING_KILLER;
            case SyllabicData.BRAHMI_JOINING_NUMBER -> NUMBER;
            case SyllabicData.NUMBER_JOINER -> NUMBER_JOINER;
            case SyllabicData.JOINER -> IGNORED;
            case SyllabicData.NON_JOINER -> NON_JOINER;
            default -> {
                if (CharacterData.isDefaultIgnorable(codepoint)) {
                    yield CharacterData.isMark(type) ? IGNORED : SPACE;
                }
                yield isJoined(codepoint) ? BASE : OTHER;
            }
        };
    }

    /**
     * Letters of scripts that are written like Arabic. Unicode has no syllabic category for them.
     */
    private static boolean isJoined(int codepoint) {
        int type = CharacterData.getJoiningType(codepoint);
        return type != CharacterData.JOINS_NEVER && type != CharacterData.JOINS_TRANSPARENT;
    }

    private static int getVowel(int codepoint) {
        return switch (SyllabicData.getUniversalPosition(codepoint)) {
            case SyllabicData.POSITION_TOP, SyllabicData.POSITION_TOP_AND_BOTTOM, SyllabicData.POSITION_TOP_AND_BOTTOM_AND_RIGHT, SyllabicData.POSITION_TOP_AND_RIGHT -> VOWEL_ABOVE;
            case SyllabicData.POSITION_BOTTOM, SyllabicData.POSITION_OVERSTRUCK, SyllabicData.POSITION_BOTTOM_AND_RIGHT -> VOWEL_BELOW;
            case SyllabicData.POSITION_LEFT, SyllabicData.POSITION_TOP_AND_LEFT, SyllabicData.POSITION_TOP_AND_LEFT_AND_RIGHT, SyllabicData.POSITION_LEFT_AND_RIGHT -> VOWEL_BEFORE;
            default -> VOWEL_BEHIND;
        };
    }

    private static int getVowelModifier(int codepoint) {
        return switch (SyllabicData.getUniversalPosition(codepoint)) {
            case SyllabicData.POSITION_TOP -> VOWEL_MODIFIER_ABOVE;
            case SyllabicData.POSITION_BOTTOM, SyllabicData.POSITION_OVERSTRUCK -> VOWEL_MODIFIER_BELOW;
            case SyllabicData.POSITION_LEFT -> VOWEL_MODIFIER_BEFORE;
            default -> VOWEL_MODIFIER_BEHIND;
        };
    }

    private static int getMedial(int codepoint) {
        return switch (SyllabicData.getUniversalPosition(codepoint)) {
            case SyllabicData.POSITION_TOP -> MEDIAL_ABOVE;
            case SyllabicData.POSITION_BOTTOM, SyllabicData.POSITION_BOTTOM_AND_LEFT, SyllabicData.POSITION_BOTTOM_AND_RIGHT -> MEDIAL_BELOW;
            case SyllabicData.POSITION_LEFT, SyllabicData.POSITION_TOP_AND_BOTTOM_AND_LEFT -> MEDIAL_BEFORE;
            default -> MEDIAL_BEHIND;
        };
    }

    private static int getFinal(int codepoint) {
        return switch (SyllabicData.getUniversalPosition(codepoint)) {
            case SyllabicData.POSITION_TOP -> FINAL_ABOVE;
            case SyllabicData.POSITION_BOTTOM -> FINAL_BELOW;
            default -> FINAL_BEHIND;
        };
    }

}
