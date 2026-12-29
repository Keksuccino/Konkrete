package de.keksuccino.persephone.media.subtitle.shape.script;

import de.keksuccino.persephone.media.subtitle.shape.opentype.FeatureMap;
import de.keksuccino.persephone.media.subtitle.shape.opentype.GlyphBuffer;
import de.keksuccino.persephone.media.subtitle.shape.opentype.LookupEngine;
import de.keksuccino.persephone.media.subtitle.shape.unicode.CharacterData;
import de.keksuccino.persephone.media.subtitle.shape.unicode.SyllabicData;
import org.jetbrains.annotations.NotNull;

/**
 * Myanmar, for fonts with the second version of the rules. The base is the first consonant. The sign for a medial ra and some vowel signs move in front of it, and a kinzi, which is a small letter on top of
 * the next consonant, behind it.
 */
final class MyanmarShaper extends SyllabicShaper {

    /** Categories. {@link #NAMES} has their abbreviations from the specification. */
    private static final int OTHER = 0;
    private static final int CONSONANT = 1;
    /** Consonants that can be the start of a kinzi. */
    private static final int KINZI_CONSONANT = 2;
    private static final int INDEPENDENT_VOWEL = 3;
    /** Digits, dashes and other characters that can have marks like a consonant. */
    private static final int GENERIC_BASE = 4;
    private static final int DOTTED_CIRCLE_CATEGORY = 5;
    /** A consonant that stands on top of the next one, without a halant between them. */
    private static final int STACKED_CONSONANT = 6;
    /** An invisible sign that puts the next consonant below the one before it. */
    private static final int HALANT = 7;
    /** The visible sign that removes the vowel of a consonant. */
    private static final int ASAT = 8;
    private static final int MEDIAL_YA = 9;
    private static final int MEDIAL_RA = 10;
    private static final int MEDIAL_WA = 11;
    private static final int MEDIAL_HA = 12;
    private static final int MEDIAL_LA = 13;
    private static final int VOWEL_BEFORE = 14;
    private static final int VOWEL_ABOVE = 15;
    private static final int VOWEL_BELOW = 16;
    private static final int VOWEL_BEHIND = 17;
    /** A dot above for a nasal sound, and the vowel sign ai, which has the same rules. They go in front of the vowel signs below. */
    private static final int ANUSVARA = 18;
    private static final int DOT_BELOW = 19;
    /** Tone marks of the Karen languages, like Pwo. */
    private static final int PWO_TONE = 20;
    /** The visarga and other tone marks at the end of a syllable. */
    private static final int SYLLABLE_MODIFIER = 21;
    private static final int VARIATION_SELECTOR = 22;
    private static final int JOINER = 23;
    private static final int SMALL_DIGIT = 24;

    private static final String[] NAMES = {"Other", "C", "Ra", "IV", "GB", "DottedCircle", "CS", "H", "As", "MY", "MR", "MW", "MH", "ML", "VPre", "VAbv", "VBlw", "VPst", "A", "DB", "PT", "SM", "VS", "J", "Digit"};

    /** The kinds of syllables, which are the rules of the grammar. */
    private static final int BROKEN_SYLLABLE = 2;
    private static final int NO_SYLLABLE = 1;

    private static final SyllableGrammar GRAMMAR = new SyllableGrammar(NAMES, new String[] {
            "c", "C | Ra",
            "kinzi", "Ra As H",
            "medials", "MY? As? MR? ((MW MH? ML? | MH ML? | ML) As?)?",
            "vowels", "(VPre VS?)* VAbv* VBlw* A* (DB As?)?",
            "behind", "VPst MH? ML? As* VAbv* A* (DB As?)?",
            "tone", "PT A* DB? As? | SM | Digit",
            "complex", "As* medials vowels behind* tone* J?",
            "tail", "(H (c | IV) VS?)* (H | complex)"
    }, new String[] {
            "(kinzi | CS)? (c | IV | GB | DottedCircle) VS? tail",
            "J | Digit",
            "kinzi? VS? tail"
    });

    /** Positions, in the order in which the parts of a syllable get sorted. */
    private static final int POSITION_VOWEL_BEFORE = 0;
    private static final int POSITION_BEFORE_BASE = 1;
    private static final int POSITION_BASE = 2;
    private static final int POSITION_AFTER_BASE = 3;
    private static final int POSITION_BEFORE_BELOW = 4;
    private static final int POSITION_BELOW = 5;
    private static final int POSITION_AFTER_BELOW = 6;

    private static final String[] BASIC_FEATURES = {"rphf", "pref", "blwf", "pstf"};
    private static final int KINZI_LENGTH = 3;

    private int syllableStage;
    private int orderStage;
    private int formStage;

    MyanmarShaper() {
        super(GRAMMAR, NO_SYLLABLE);
    }

    @Override
    public void collectFeatures(@NotNull FeatureMap.Builder builder) {
        this.syllableStage = builder.endStage();
        builder.enable("locl", FeatureMap.PER_SYLLABLE);
        builder.enable("ccmp", FeatureMap.PER_SYLLABLE);
        this.orderStage = builder.endStage();
        for (String feature : BASIC_FEATURES) {
            builder.enable(feature, FeatureMap.MANUAL_JOINERS | FeatureMap.PER_SYLLABLE);
            this.formStage = builder.endStage();
        }
        builder.enable("pres", FeatureMap.MANUAL_JOINERS);
        builder.enable("abvs", FeatureMap.MANUAL_JOINERS);
        builder.enable("blws", FeatureMap.MANUAL_JOINERS);
        builder.enable("psts", FeatureMap.MANUAL_JOINERS);
    }

    @Override
    @NotNull
    public MarkAdvances getMarkAdvances() {
        return MarkAdvances.CLEAR_BEFORE_POSITIONING;
    }

    private static int getCategory(int codepoint) {
        switch (codepoint) {
            case 0x1004, 0x101B, 0x105A -> {
                return KINZI_CONSONANT;
            }
            case 0x1032, 0x1036 -> {
                return ANUSVARA;
            }
            case 0x1037, 0xAA7C, 0xAA7D -> {
                return DOT_BELOW;
            }
            case 0x103A -> {
                return ASAT;
            }
            case 0x103B, 0x105E, 0x105F -> {
                return MEDIAL_YA;
            }
            case 0x103C -> {
                return MEDIAL_RA;
            }
            case 0x103D, 0x1082 -> {
                return MEDIAL_WA;
            }
            case 0x103E -> {
                return MEDIAL_HA;
            }
            case 0x1060 -> {
                return MEDIAL_LA;
            }
            case 0x1063, 0x1064, 0x1069, 0x106A, 0x106B, 0x106C, 0x106D, 0xAA7B -> {
                return PWO_TONE;
            }
            case 0x104E -> {
                return CONSONANT;
            }
            case 0x104A -> {
                return GENERIC_BASE;
            }
            case 0x109C -> {
                return SYLLABLE_MODIFIER;
            }
            case 0x00B2, 0x00B3 -> {
                return SMALL_DIGIT;
            }
            case CharacterData.DOTTED_CIRCLE -> {
                return DOTTED_CIRCLE_CATEGORY;
            }
            default -> {
            }
        }
        if (CharacterData.isVariationSelector(codepoint)) {
            return VARIATION_SELECTOR;
        }
        boolean hasRules = codepoint < 0x0100 || codepoint >= 0x1000 && codepoint < 0x10A0 || codepoint >= 0x2000 && codepoint < 0x2070 || codepoint >= 0xA9E0 && codepoint < 0xAA00 || codepoint >= 0xAA60 && codepoint < 0xAA80;
        if (!hasRules) {
            return OTHER;
        }
        return switch (SyllabicData.getCategory(codepoint)) {
            case SyllabicData.CONSONANT -> CONSONANT;
            case SyllabicData.VOWEL_INDEPENDENT -> INDEPENDENT_VOWEL;
            case SyllabicData.CONSONANT_PLACEHOLDER, SyllabicData.NUMBER -> GENERIC_BASE;
            case SyllabicData.CONSONANT_WITH_STACKER -> STACKED_CONSONANT;
            case SyllabicData.INVISIBLE_STACKER -> HALANT;
            case SyllabicData.VISARGA, SyllabicData.TONE_MARK -> SYLLABLE_MODIFIER;
            case SyllabicData.JOINER, SyllabicData.NON_JOINER -> JOINER;
            case SyllabicData.VOWEL_DEPENDENT -> switch (SyllabicData.getPosition(codepoint)) {
                case SyllabicData.POSITION_LEFT -> VOWEL_BEFORE;
                case SyllabicData.POSITION_TOP -> VOWEL_ABOVE;
                case SyllabicData.POSITION_BOTTOM -> VOWEL_BELOW;
                default -> VOWEL_BEHIND;
            };
            default -> OTHER;
        };
    }

    private static boolean isBase(int category) {
        return switch (category) {
            case CONSONANT, KINZI_CONSONANT, INDEPENDENT_VOWEL, GENERIC_BASE, DOTTED_CIRCLE_CATEGORY, STACKED_CONSONANT -> true;
            default -> false;
        };
    }

    @Override
    public void setMasks(@NotNull GlyphBuffer buffer) {
        for (int i = 0; i < buffer.length; i++) {
            Syllables.set(buffer, i, getCategory(buffer.codepoints[i]), 0);
        }
    }

    @Override
    public void finishStage(int stage, @NotNull GlyphBuffer buffer, @NotNull LookupEngine engine) {
        if (stage == this.syllableStage) {
            this.finder.find(buffer);
        } else if (stage == this.orderStage) {
            this.insertDottedCircles(buffer, engine, BROKEN_SYLLABLE, DOTTED_CIRCLE_CATEGORY, 0, -1);
            for (int start = 0, end; start < buffer.length; start = end) {
                end = Syllables.getEnd(buffer, start);
                if (Syllables.getKind(buffer, start) != NO_SYLLABLE) {
                    reorder(buffer, start, end);
                }
            }
        } else if (stage == this.formStage) {
            Syllables.clear(buffer);
        }
    }

    private static void reorder(GlyphBuffer buffer, int start, int end) {
        boolean hasKinzi = start + KINZI_LENGTH <= end && Syllables.getCategory(buffer, start) == KINZI_CONSONANT && Syllables.getCategory(buffer, start + 1) == ASAT && Syllables.getCategory(buffer, start + 2) == HALANT;
        int baseLimit = hasKinzi ? start + KINZI_LENGTH : start;
        int base = baseLimit;
        while (base < end && !isBase(Syllables.getCategory(buffer, base))) {
            base++;
        }
        if (base == end) {
            base = baseLimit;
        }
        for (int i = start; i < base; i++) {
            Syllables.setPosition(buffer, i, (i < baseLimit) ? POSITION_AFTER_BASE : POSITION_BEFORE_BASE);
        }
        if (base < end) {
            Syllables.setPosition(buffer, base, POSITION_BASE);
        }
        int position = POSITION_AFTER_BASE;
        for (int i = base + 1; i < end; i++) {
            int category = Syllables.getCategory(buffer, i);
            if (category == MEDIAL_RA) {
                Syllables.setPosition(buffer, i, POSITION_BEFORE_BASE);
            } else if (category == VOWEL_BEFORE) {
                Syllables.setPosition(buffer, i, POSITION_VOWEL_BEFORE);
            } else if (category == VARIATION_SELECTOR) {
                Syllables.setPosition(buffer, i, Syllables.getPosition(buffer, i - 1));
            } else if (position == POSITION_BELOW && category == ANUSVARA) {
                // An anusvara goes in front of the vowel signs below
                Syllables.setPosition(buffer, i, POSITION_BEFORE_BELOW);
            } else {
                if (category == VOWEL_BELOW && position == POSITION_AFTER_BASE) {
                    position = POSITION_BELOW;
                } else if (category != VOWEL_BELOW && position == POSITION_BELOW) {
                    position = POSITION_AFTER_BELOW;
                }
                Syllables.setPosition(buffer, i, position);
            }
        }
        Syllables.sortByPosition(buffer, start, end);
        Syllables.reverseVowels(buffer, start, end, POSITION_VOWEL_BEFORE, VOWEL_BEFORE);
    }

}
