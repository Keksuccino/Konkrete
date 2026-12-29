package de.keksuccino.persephone.media.subtitle.shape.script;

import de.keksuccino.persephone.media.subtitle.font.OpenTypeFont;
import de.keksuccino.persephone.media.subtitle.shape.opentype.FeatureMap;
import de.keksuccino.persephone.media.subtitle.shape.opentype.GlyphBuffer;
import de.keksuccino.persephone.media.subtitle.shape.opentype.LookupEngine;
import de.keksuccino.persephone.media.subtitle.shape.unicode.Compositions;
import org.jetbrains.annotations.NotNull;

/**
 * Devanagari, Bengali, Gurmukhi, Gujarati, Oriya, Tamil, Telugu, Kannada and Malayalam. Follows the specifications of Microsoft for these scripts, with the behavior that fonts depend on where they
 * aren't clear.<br><br>
 *
 * A syllable consists of consonants and vowel signs around a base consonant. The text has them in the order in which they get spoken, but some of them stand somewhere else. First, the characters get
 * brought into the order that the font expects ({@link IndicInitialOrder}). Then the font builds the forms of the consonants, one feature after the other. After that, everything whose place depends
 * on the result gets moved ({@link IndicFinalOrder}), and the font applies all other features.<br><br>
 *
 * Words like reph, matra and halant are explained in the docs of the package {@link de.keksuccino.persephone.media.subtitle.shape.script script}.
 */
final class IndicShaper extends SyllabicShaper {

    /** The features that build the forms of the consonants. The font has to apply them one after the other in exactly this order, so each one has a stage of its own. */
    private static final String[] BASIC_FEATURES = {"nukt", "akhn", "rphf", "rkrf", "pref", "blwf", "abvf", "half", "pstf", "vatu", "cjct"};
    /** The ones of {@link #BASIC_FEATURES} that are on for all glyphs. The others are only on for the glyphs that {@link IndicInitialOrder} picks. */
    private static final String GLOBAL_BASIC_FEATURES = "nukt akhn rkrf vatu cjct";
    /** The features for the final look of a syllable. They come after the second reordering. */
    private static final String[] PRESENTATION_FEATURES = {"pres", "abvs", "blws", "psts", "haln"};
    private static final int OPTIONS = FeatureMap.MANUAL_NON_JOINERS | FeatureMap.MANUAL_JOINERS | FeatureMap.PER_SYLLABLE;

    private final Character.UnicodeScript script;
    private final boolean oldRules;
    private IndicInitialOrder initialOrder;
    private IndicFinalOrder finalOrder;
    private int syllableStage;
    private int initialOrderStage;
    private int finalOrderStage;
    private int lastStage;

    /**
     * @param oldRules If the characters get the order that fonts with the first version of the rules expect, which has the virama behind the consonant instead of in front of it.
     * {@link ScriptShaper#create(Character.UnicodeScript, int)} decides about it.
     */
    IndicShaper(Character.UnicodeScript script, boolean oldRules) {
        super(IndicCharacters.GRAMMAR, IndicCharacters.NO_SYLLABLE);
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
        super.initialize(features, font);
        IndicScript properties = IndicScript.of(this.script);
        this.initialOrder = new IndicInitialOrder(this.script, properties, this.oldRules, features, font);
        this.finalOrder = new IndicFinalOrder(this.script, properties, features, font.getGlyph(properties.virama()));
    }

    @Override
    @NotNull
    public MarkAdvances getMarkAdvances() {
        return MarkAdvances.KEEP;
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
        // The Bengali letter yya. Unicode never composes it, but fonts have it
        return (first == 0x09AF && second == 0x09BC) ? 0x09DF : super.compose(compositions, first, second);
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
            this.insertDottedCircles(buffer, engine, IndicCharacters.BROKEN_SYLLABLE, IndicCharacters.DOTTED_CIRCLE, IndicCharacters.POSITION_BASE, IndicCharacters.REPHA);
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
