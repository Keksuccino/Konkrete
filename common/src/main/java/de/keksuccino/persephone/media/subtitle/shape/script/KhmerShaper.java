package de.keksuccino.persephone.media.subtitle.shape.script;

import de.keksuccino.persephone.media.subtitle.font.OpenTypeFont;
import de.keksuccino.persephone.media.subtitle.shape.opentype.FeatureMap;
import de.keksuccino.persephone.media.subtitle.shape.opentype.GlyphBuffer;
import de.keksuccino.persephone.media.subtitle.shape.opentype.LookupEngine;
import de.keksuccino.persephone.media.subtitle.shape.unicode.Compositions;
import de.keksuccino.persephone.media.subtitle.shape.unicode.SyllabicData;
import org.jetbrains.annotations.NotNull;

/**
 * Khmer. The base always is the first consonant. All others follow behind a sign called coeng and go below it. Only the letter ro and some vowel signs move to the start of the syllable.
 */
final class KhmerShaper extends ScriptShaper {

    /** Categories. */
    private static final int OTHER = 0;
    private static final int CONSONANT = 1;
    private static final int RO = 2;
    private static final int COENG = 3;
    private static final int NON_JOINER = 4;
    private static final int JOINER = 5;
    private static final int PLACEHOLDER = 6;
    private static final int DOTTED_CIRCLE_CATEGORY = 7;
    /** Signs that change the sound of a consonant. */
    private static final int REGISTER_SHIFTER = 8;
    private static final int VOWEL_ABOVE = 9;
    private static final int VOWEL_BELOW = 10;
    private static final int VOWEL_BEFORE = 11;
    private static final int VOWEL_BEHIND = 12;
    /** Signs that can be between the vowel signs. */
    private static final int MIDDLE_SIGN = 13;
    /** Signs that are always at the end. */
    private static final int FINAL_SIGN = 14;

    private static final String[] NAMES = {"Other", "C", "Ro", "Coeng", "ZWNJ", "ZWJ", "Placeholder", "DottedCircle", "Shifter", "Above", "Below", "Before", "Behind", "Middle", "Final"};

    /** The kinds of syllables, which are the rules of the grammar. The one for a normal syllable is 0. */
    private static final int BROKEN_SYLLABLE = 1;
    private static final int NO_SYLLABLE = 2;

    private static final SyllableGrammar GRAMMAR = new SyllableGrammar(NAMES, new String[] {
            "c", "C | Ro",
            "joiner", "ZWJ | ZWNJ",
            "cn", "c (joiner? Shifter)?",
            "middle", "(joiner* Middle)*",
            "vowels", "Before? middle Below? middle (joiner? Above)? middle Behind?",
            "tail", "middle vowels middle (Coeng c)? Final*",
            "rest", "Shifter? (Coeng cn)* (Coeng | tail)"
    }, new String[] {
            "(cn | Placeholder | DottedCircle) rest",
            "rest"
    });

    private static final int PER_SYLLABLE = FeatureMap.MANUAL_NON_JOINERS | FeatureMap.MANUAL_JOINERS | FeatureMap.PER_SYLLABLE;
    private static final int GLOBAL = FeatureMap.MANUAL_NON_JOINERS | FeatureMap.MANUAL_JOINERS;
    private static final int DOTTED_CIRCLE = 0x25CC;
    private static final int VOWEL_SIGN_E = 0x17C1;

    private final SyllableFinder finder = new SyllableFinder(GRAMMAR, NO_SYLLABLE);
    private int circleGlyph;
    private int syllableStage;
    private int orderStage;
    private int formStage;
    private int preBaseMask;
    private int behindMask;
    private int afterRoMask;

    @Override
    public void collectFeatures(@NotNull FeatureMap.Builder builder) {
        this.syllableStage = builder.endStage();
        this.orderStage = builder.endStage();
        builder.enable("locl", FeatureMap.PER_SYLLABLE);
        builder.enable("ccmp", FeatureMap.PER_SYLLABLE);
        builder.add("pref", PER_SYLLABLE);
        builder.add("blwf", PER_SYLLABLE);
        builder.add("abvf", PER_SYLLABLE);
        builder.add("pstf", PER_SYLLABLE);
        builder.add("cfar", PER_SYLLABLE);
        this.formStage = builder.endStage();
        builder.enable("pres", GLOBAL);
        builder.enable("abvs", GLOBAL);
        builder.enable("blws", GLOBAL);
        builder.enable("psts", GLOBAL);
    }

    @Override
    public void overrideFeatures(@NotNull FeatureMap.Builder builder) {
        // Fonts need it for the normal look of the script, so it stays on with letter spacing
        builder.enable("clig", 0);
        builder.disable("liga");
    }

    @Override
    public void initialize(@NotNull FeatureMap features, @NotNull OpenTypeFont font) {
        this.circleGlyph = font.getGlyph(DOTTED_CIRCLE);
        this.preBaseMask = features.getMask("pref");
        this.behindMask = features.getMask("blwf") | features.getMask("abvf") | features.getMask("pstf");
        this.afterRoMask = features.getMask("cfar");
    }

    @Override
    @NotNull
    public MarkAdvances getMarkAdvances() {
        return MarkAdvances.KEEP;
    }

    @Override
    @NotNull
    public CompositionMode getCompositionMode() {
        return CompositionMode.DECOMPOSED_FIRST;
    }

    @Override
    public boolean hasFallbackPositions() {
        return false;
    }

    @Override
    public long decompose(@NotNull Compositions compositions, int codepoint) {
        return switch (codepoint) {
            // These vowel signs have a part in front of the base. Fonts have the rest at the character itself
            case 0x17BE, 0x17BF, 0x17C0, 0x17C4, 0x17C5 -> (long) VOWEL_SIGN_E << 32 | codepoint;
            default -> compositions.decompose(codepoint);
        };
    }

    @Override
    public int compose(@NotNull Compositions compositions, int first, int second) {
        return Syllables.isMark(first) ? 0 : compositions.compose(first, second);
    }

    private static int getCategory(int codepoint) {
        switch (codepoint) {
            case 0x179A -> {
                return RO;
            }
            case 0x17C9, 0x17CA, 0x17CC -> {
                return REGISTER_SHIFTER;
            }
            case 0x17C6, 0x17CB, 0x17CD, 0x17CE, 0x17CF, 0x17D0, 0x17D1 -> {
                return MIDDLE_SIGN;
            }
            case 0x17C7, 0x17C8, 0x17D3, 0x17DD -> {
                return FINAL_SIGN;
            }
            case 0x17BE -> {
                return VOWEL_ABOVE;
            }
            case 0x17D9 -> {
                return PLACEHOLDER;
            }
            case DOTTED_CIRCLE -> {
                return DOTTED_CIRCLE_CATEGORY;
            }
            default -> {
            }
        }
        boolean hasRules = codepoint < 0x0100 || codepoint >= 0x1780 && codepoint < 0x1800 || codepoint >= 0x2000 && codepoint < 0x2070;
        if (!hasRules) {
            return OTHER;
        }
        return switch (SyllabicData.getCategory(codepoint)) {
            case SyllabicData.CONSONANT, SyllabicData.VOWEL_INDEPENDENT -> CONSONANT;
            case SyllabicData.INVISIBLE_STACKER -> COENG;
            case SyllabicData.NON_JOINER -> NON_JOINER;
            case SyllabicData.JOINER -> JOINER;
            case SyllabicData.CONSONANT_PLACEHOLDER, SyllabicData.NUMBER -> PLACEHOLDER;
            case SyllabicData.VOWEL_DEPENDENT -> switch (SyllabicData.getPosition(codepoint)) {
                case SyllabicData.POSITION_LEFT -> VOWEL_BEFORE;
                case SyllabicData.POSITION_TOP -> VOWEL_ABOVE;
                case SyllabicData.POSITION_BOTTOM -> VOWEL_BELOW;
                default -> VOWEL_BEHIND;
            };
            default -> OTHER;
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
            Syllables.insertDottedCircles(buffer, engine, this.circleGlyph, BROKEN_SYLLABLE, DOTTED_CIRCLE_CATEGORY, 0, -1);
            for (int start = 0, end; start < buffer.length; start = end) {
                end = Syllables.getEnd(buffer, start);
                if (Syllables.getKind(buffer, start) != NO_SYLLABLE) {
                    this.reorder(buffer, start, end);
                }
            }
        } else if (stage == this.formStage) {
            Syllables.clear(buffer);
        }
    }

    private void reorder(GlyphBuffer buffer, int start, int end) {
        for (int i = start + 1; i < end; i++) {
            buffer.masks[i] |= this.behindMask;
        }
        int coengCount = 0;
        for (int i = start + 1; i < end; i++) {
            int category = Syllables.getCategory(buffer, i);
            if (category == COENG && coengCount < 2 && i + 1 < end) {
                coengCount++;
                if (Syllables.getCategory(buffer, i + 1) == RO) {
                    // Both together move to the start. Everything behind them gets its own feature, because it can look different then
                    buffer.masks[i] |= this.preBaseMask;
                    buffer.masks[i + 1] |= this.preBaseMask;
                    buffer.mergeClusters(start, i + 2);
                    buffer.rotate(i, start);
                    buffer.rotate(i + 1, start + 1);
                    for (int j = i + 2; j < end; j++) {
                        buffer.masks[j] |= this.afterRoMask;
                    }
                    coengCount = 2;
                }
            } else if (category == VOWEL_BEFORE) {
                buffer.mergeClusters(start, i + 1);
                buffer.rotate(i, start);
            }
        }
    }

}
