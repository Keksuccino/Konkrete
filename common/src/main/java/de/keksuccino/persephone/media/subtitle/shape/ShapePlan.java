package de.keksuccino.persephone.media.subtitle.shape;

import de.keksuccino.persephone.media.subtitle.shape.aat.AppleKerning;
import de.keksuccino.persephone.media.subtitle.shape.opentype.FeatureMap;
import de.keksuccino.persephone.media.subtitle.shape.opentype.OpenTypeTags;
import de.keksuccino.persephone.media.subtitle.shape.script.ScriptShaper;
import java.util.Objects;

/**
 * Everything about shaping that only depends on the font, the script, the language and the options, but not on the text. Doesn't change after creating it.
 */
final class ShapePlan {

    /** Bits of the options. This one is the direction of the text, and not the one of the glyphs in the buffer. */
    static final int RIGHT_TO_LEFT = 1;
    static final int VERTICAL = 1 << 1;
    static final int KERNING = 1 << 2;
    static final int LIGATURES = 1 << 3;

    private final Character.UnicodeScript script;
    private final String language;
    private final int options;
    /** The special rules for the script. If the font has a <code>morx</code> table, it's a {@link ScriptShaper} without any rules, because this table does everything itself. */
    final ScriptShaper shaper;
    final FeatureMap features;
    /** If the text goes in the direction that fonts expect for the script. */
    final boolean hasNaturalDirection;
    /** Masks of features that are only on for some glyphs. */
    final int mirrorMask;
    final int numeratorMask;
    final int fractionMask;
    final int denominatorMask;
    final int kerningMask;
    /** If the positions come from <code>GPOS</code>. */
    final boolean usesPositions;
    /** If the distances between letters come from the <code>kern</code> table. */
    final boolean usesKerningTable;
    /** Distances and places of marks out of the tables of Apple, or null. */
    final AppleKerning appleKerning;
    /** If the shaper has to place marks itself. */
    final boolean placesMarks;
    final ScriptShaper.MarkAdvances markAdvances;
    /** What <code>morx</code> has to do, or null if the font doesn't have it. */
    final int[] metamorphosisFlags;

    ShapePlan(ShapingFont font, Character.UnicodeScript script, String language, int options) {
        this.script = script;
        this.language = language;
        this.options = options;
        this.hasNaturalDirection = ScriptProperties.hasBothDirections(script) || ScriptProperties.isRightToLeft(script) == this.has(RIGHT_TO_LEFT);
        int[] languages = OpenTypeTags.getLanguages((language == null) ? ScriptProperties.getLanguage(script) : language);
        FeatureMap.Builder builder = new FeatureMap.Builder(font.substitutions, font.positions, OpenTypeTags.getScripts(script), languages);
        ScriptShaper shaper = ScriptShaper.create(script, builder.getSubstitutionScript());
        // Fonts with morx do everything themselves. The script only decides about the marks then
        this.shaper = (font.metamorphosis == null) ? shaper : new ScriptShaper();
        this.collectFeatures(builder);
        this.features = builder.build();
        this.shaper.initialize(this.features, font.font);
        this.mirrorMask = this.features.getMask("rtlm");
        this.numeratorMask = this.features.getMask("numr");
        this.fractionMask = this.features.getMask("frac");
        this.denominatorMask = this.features.getMask("dnom");
        this.kerningMask = this.features.getMask("kern");
        int requiredScript = this.shaper.getRequiredPositionScript();
        // Fonts with the tables of both sides are only complete if the ones that belong together get used
        boolean prefersApple = font.extendedKerning != null && (font.metamorphosis != null || font.substitutions == null);
        this.usesPositions = font.positions != null && !prefersApple && (requiredScript == 0 || requiredScript == this.features.getPositionScript());
        boolean hasFallback = shaper.hasFallbackPositions();
        boolean needsKerning = !this.usesPositions || !this.features.hasPositionFeature("kern");
        this.usesKerningTable = font.kerning != null && font.extendedKerning == null && hasFallback && needsKerning;
        this.appleKerning = this.usesKerningTable ? font.stateKerning : needsKerning ? font.extendedKerning : null;
        this.placesMarks = !this.usesPositions && hasFallback && (this.appleKerning == null || this.usesKerningTable && !this.appleKerning.hasCrossStream());
        boolean keepsMarks = font.metamorphosis != null && shaper.getClass() != ScriptShaper.class || this.appleKerning != null && (this.usesKerningTable || !this.usesPositions);
        this.markAdvances = keepsMarks ? ScriptShaper.MarkAdvances.KEEP : this.shaper.getMarkAdvances();
        this.metamorphosisFlags = (font.metamorphosis == null) ? null : font.metamorphosis.getFlags(this.has(VERTICAL), this.has(LIGATURES), (language == null) ? ScriptProperties.getLanguage(script) : language);
    }

    private void collectFeatures(FeatureMap.Builder builder) {
        builder.enable("rvrn", 0);
        builder.endStage();
        if (this.has(RIGHT_TO_LEFT)) {
            builder.enable("rtla", 0);
            builder.add("rtlm", 0);
        } else {
            builder.enable("ltra", 0);
            builder.enable("ltrm", 0);
        }
        builder.add("frac", 0);
        builder.add("numr", 0);
        builder.add("dnom", 0);
        builder.add("rand", FeatureMap.GLOBAL | FeatureMap.RANDOM, FeatureMap.MAX_VALUE);
        this.shaper.collectFeatures(builder);
        builder.enable("abvm", 0);
        builder.enable("blwm", 0);
        builder.enable("ccmp", 0);
        builder.enable("locl", 0);
        builder.enable("mark", FeatureMap.MANUAL_NON_JOINERS | FeatureMap.MANUAL_JOINERS);
        builder.enable("mkmk", FeatureMap.MANUAL_NON_JOINERS | FeatureMap.MANUAL_JOINERS);
        builder.enable("rlig", 0);
        builder.enable("calt", 0);
        builder.enable("clig", 0);
        builder.enable("curs", 0);
        builder.enable("dist", 0);
        builder.enable("kern", FeatureMap.HAS_FALLBACK);
        builder.enable("liga", 0);
        builder.enable("rclt", 0);
        if (this.has(VERTICAL)) {
            builder.enable("vert", 0);
            builder.enable("vkna", 0);
        }
        if (!this.has(KERNING)) {
            builder.disable("kern");
        }
        if (!this.has(LIGATURES)) {
            builder.disable("liga");
            builder.disable("clig");
        }
        this.shaper.overrideFeatures(builder);
    }

    boolean has(int option) {
        return (this.options & option) != 0;
    }

    boolean matches(Character.UnicodeScript script, String language, int options) {
        return this.script == script && this.options == options && Objects.equals(this.language, language);
    }

    /**
     * If fractions like 1⁄2 get special digits.
     */
    boolean hasFractions() {
        return this.fractionMask != 0 || this.numeratorMask != 0 && this.denominatorMask != 0;
    }

}
