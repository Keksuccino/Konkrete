package de.keksuccino.persephone.media.subtitle.shape.script;

import de.keksuccino.persephone.media.subtitle.font.OpenTypeFont;
import de.keksuccino.persephone.media.subtitle.shape.opentype.FeatureMap;
import de.keksuccino.persephone.media.subtitle.shape.opentype.GlyphBuffer;
import de.keksuccino.persephone.media.subtitle.shape.opentype.LookupEngine;
import de.keksuccino.persephone.media.subtitle.shape.unicode.Compositions;
import org.jetbrains.annotations.NotNull;

/**
 * Devanagari, Bengali, Gurmukhi, Gujarati, Oriya, Tamil, Telugu, Kannada and Malayalam. Follows the specifications of Microsoft for these scripts, with the behavior that fonts depend on where they aren't clear.<br><br>
 *
 * A syllable consists of consonants and vowel signs around a base consonant. The text has them in the order in which they get spoken, but some of them stand somewhere else. First, the characters get brought
 * into the order that the font expects ({@link IndicInitialOrder}). Then the font builds the forms of the consonants, one feature after the other. After that, everything whose place depends on the result
 * gets moved ({@link IndicFinalOrder}), and the font applies all other features.
 */
final class IndicShaper extends ScriptShaper {

    /** Features that are only on for some glyphs of a syllable, and the ones that all glyphs get. */
    private static final String[] BASIC_FEATURES = {"nukt", "akhn", "rphf", "rkrf", "pref", "blwf", "abvf", "half", "pstf", "vatu", "cjct"};
    private static final String GLOBAL_BASIC_FEATURES = "nukt akhn rkrf vatu cjct";
    private static final String[] PRESENTATION_FEATURES = {"pres", "abvs", "blws", "psts", "haln"};
    private static final int OPTIONS = FeatureMap.MANUAL_NON_JOINERS | FeatureMap.MANUAL_JOINERS | FeatureMap.PER_SYLLABLE;
    private static final int DOTTED_CIRCLE = 0x25CC;

    private final Character.UnicodeScript script;
    private final boolean oldRules;
    private final SyllableFinder finder = new SyllableFinder(IndicCharacters.GRAMMAR, IndicCharacters.NO_SYLLABLE);
    private IndicInitialOrder initialOrder;
    private IndicFinalOrder finalOrder;
    private int circleGlyph;
    private int syllableStage;
    private int initialOrderStage;
    private int finalOrderStage;
    private int lastStage;

    /**
     * @param oldRules If the font uses the first version of the rules, which has the virama behind the consonant instead of in front of it.
     */
    IndicShaper(Character.UnicodeScript script, boolean oldRules) {
        this.script = script;
        this.oldRules = oldRules;
    }

    @Override
    public void collectFeatures(@NotNull FeatureMap.Builder builder) {
        this.syllableStage = builder.endStage();
        builder.enable("locl", FeatureMap.PER_SYLLABLE);
        builder.enable("ccmp", FeatureMap.PER_SYLLABLE);
        this.initialOrderStage = builder.endStage();
        for (String feature : BASIC_FEATURES) {
            builder.add(feature, OPTIONS | (GLOBAL_BASIC_FEATURES.contains(feature) ? FeatureMap.GLOBAL : 0));
            this.finalOrderStage = builder.endStage();
        }
        builder.add("init", OPTIONS);
        for (String feature : PRESENTATION_FEATURES) {
            builder.enable(feature, OPTIONS);
        }
    }

    @Override
    public void overrideFeatures(@NotNull FeatureMap.Builder builder) {
        builder.disable("liga");
        this.lastStage = builder.endStage();
    }

    @Override
    public void initialize(@NotNull FeatureMap features, @NotNull OpenTypeFont font) {
        IndicScript properties = IndicScript.of(this.script);
        this.circleGlyph = font.getGlyph(DOTTED_CIRCLE);
        this.initialOrder = new IndicInitialOrder(this.script, properties, this.oldRules, features, font);
        this.finalOrder = new IndicFinalOrder(this.script, properties, features, font.getGlyph(properties.virama()));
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
    public void prepareText(@NotNull GlyphBuffer buffer) {
        Syllables.separateDiscouragedVowels(buffer);
    }

    @Override
    public long decompose(@NotNull Compositions compositions, int codepoint) {
        return switch (codepoint) {
            // Fonts want to have these letters as a single glyph
            case 0x0931, 0x09DC, 0x09DD, 0x0B94 -> 0L;
            default -> compositions.decompose(codepoint);
        };
    }

    @Override
    public int compose(@NotNull Compositions compositions, int first, int second) {
        // The parts of split matras have different places, so they must stay apart
        if (Syllables.isMark(first)) {
            return 0;
        }
        // The Bengali letter yya. Unicode never composes it, but fonts have it
        return (first == 0x09AF && second == 0x09BC) ? 0x09DF : compositions.compose(first, second);
    }

    @Override
    public void setMasks(@NotNull GlyphBuffer buffer) {
        for (int i = 0; i < buffer.length; i++) {
            int category = IndicCharacters.getCategory(buffer.codepoints[i]);
            Syllables.set(buffer, i, category, IndicCharacters.getPosition(buffer.codepoints[i], category));
        }
    }

    @Override
    public void finishStage(int stage, @NotNull GlyphBuffer buffer, @NotNull LookupEngine engine) {
        if (stage == this.syllableStage) {
            this.finder.find(buffer);
        } else if (stage == this.initialOrderStage) {
            this.initialOrder.findConsonantPositions(buffer);
            Syllables.insertDottedCircles(buffer, engine, this.circleGlyph, IndicCharacters.BROKEN_SYLLABLE, IndicCharacters.DOTTED_CIRCLE, IndicCharacters.POSITION_BASE, IndicCharacters.REPHA);
            for (int start = 0, end; start < buffer.length; start = end) {
                end = Syllables.getEnd(buffer, start);
                if (Syllables.getKind(buffer, start) != IndicCharacters.SYMBOL_SYLLABLE && Syllables.getKind(buffer, start) != IndicCharacters.NO_SYLLABLE) {
                    this.initialOrder.reorder(buffer, start, end);
                }
            }
        } else if (stage == this.finalOrderStage) {
            for (int start = 0, end; start < buffer.length; start = end) {
                end = Syllables.getEnd(buffer, start);
                this.finalOrder.reorder(buffer, start, end);
            }
        } else if (stage == this.lastStage) {
            Syllables.clear(buffer);
        }
    }

}
