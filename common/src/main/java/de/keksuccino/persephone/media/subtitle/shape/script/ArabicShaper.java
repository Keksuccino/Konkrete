package de.keksuccino.persephone.media.subtitle.shape.script;

import de.keksuccino.persephone.media.subtitle.font.OpenTypeFont;
import de.keksuccino.persephone.media.subtitle.shape.opentype.FeatureMap;
import de.keksuccino.persephone.media.subtitle.shape.opentype.GlyphBuffer;
import de.keksuccino.persephone.media.subtitle.shape.opentype.LookupEngine;
import de.keksuccino.persephone.media.subtitle.shape.unicode.CharacterData;
import org.jetbrains.annotations.NotNull;

/**
 * Arabic and Syriac. Letters have different forms, depending on if they are joined with the letters next to them.
 */
final class ArabicShaper extends ScriptShaper {

    /** Combining classes for marks that change the letter and so have to come before all others. They are lower than the ones of all vowels. */
    private static final int CLASS_MODIFIER_BELOW = 25;
    private static final int CLASS_MODIFIER_ABOVE = 26;

    private final boolean arabic;
    private final ArabicJoining joining = new ArabicJoining();
    /** Replaces letters if the font has no features for it, otherwise null. */
    private ArabicFallback fallback;
    /** The stage after which {@link #fallback} works. */
    private int fallbackStage = -1;
    private int stretchingStage;
    private boolean hasTiles;

    /**
     * @param arabic If it's Arabic and not Syriac.
     */
    ArabicShaper(boolean arabic) {
        this.arabic = arabic;
    }

    @Override
    public void collectFeatures(@NotNull FeatureMap.Builder builder) {
        builder.enable("stch", 0);
        this.stretchingStage = builder.endStage();
        builder.enable("ccmp", FeatureMap.MANUAL_JOINERS);
        builder.enable("locl", FeatureMap.MANUAL_JOINERS);
        builder.endStage();
        for (int i = 0; i < ArabicJoining.FEATURES.length; i++) {
            boolean hasFallback = this.arabic && ArabicFallback.supports(ArabicJoining.FEATURES[i]);
            builder.add(ArabicJoining.FEATURES[i], FeatureMap.MANUAL_JOINERS | (hasFallback ? FeatureMap.HAS_FALLBACK : 0));
            // Every form has a stage of its own, because lookups of one form must not see the letters of the others before they are done
            builder.endStage();
        }
        // Ligatures that are required come before all other ones, no matter in which order the font has them
        builder.enable("rlig", FeatureMap.MANUAL_JOINERS | FeatureMap.HAS_FALLBACK);
        if (this.arabic) {
            this.fallbackStage = builder.endStage();
        }
        builder.enable("calt", FeatureMap.MANUAL_JOINERS);
        if (!builder.fontHas("rclt")) {
            // Fonts with this feature expect it together with the other ones. All others need calt before the ligatures
            builder.endStage();
        }
        builder.enable("liga", FeatureMap.MANUAL_JOINERS);
        builder.enable("clig", FeatureMap.MANUAL_JOINERS);
        builder.enable("mset", FeatureMap.MANUAL_JOINERS);
    }

    @Override
    public void initialize(@NotNull FeatureMap features, @NotNull OpenTypeFont font) {
        this.joining.initialize(features);
        if (this.arabic && ArabicFallback.isNeeded(features)) {
            this.fallback = new ArabicFallback(features, font);
        }
    }

    @Override
    public void reorderMarks(@NotNull GlyphBuffer buffer, int start, int end) {
        int position = start;
        int i = start;
        for (int combiningClass = CharacterData.CLASS_BELOW; combiningClass <= CharacterData.CLASS_ABOVE; combiningClass += CharacterData.CLASS_ABOVE - CharacterData.CLASS_BELOW) {
            while (i < end && buffer.getCombiningClass(i) < combiningClass) {
                i++;
            }
            int modifiersEnd = i;
            while (modifiersEnd < end && buffer.getCombiningClass(modifiersEnd) == combiningClass && isModifier(buffer.codepoints[modifiersEnd])) {
                modifiersEnd++;
            }
            if (modifiersEnd == i) {
                continue;
            }
            buffer.mergeClusters(position, modifiersEnd);
            for (; i < modifiersEnd; i++) {
                buffer.rotate(i, position);
                // The marks have to stay sorted
                buffer.setCombiningClass(position++, (combiningClass == CharacterData.CLASS_BELOW) ? CLASS_MODIFIER_BELOW : CLASS_MODIFIER_ABOVE);
            }
        }
    }

    /**
     * The modifier combining marks of UTR #53, like hamza above and below.
     */
    private static boolean isModifier(int codepoint) {
        return switch (codepoint) {
            case 0x0654, 0x0655, 0x0658, 0x06DC, 0x06E3, 0x06E7, 0x06E8, 0x08CA, 0x08CB, 0x08CD, 0x08CE, 0x08CF, 0x08D3, 0x08F3 -> true;
            default -> false;
        };
    }

    @Override
    public void setMasks(@NotNull GlyphBuffer buffer) {
        this.joining.join(buffer);
        for (int i = 0; i < buffer.length; i++) {
            buffer.masks[i] |= this.joining.getMask(buffer.getScriptData(i));
        }
    }

    @Override
    public void finishStage(int stage, @NotNull GlyphBuffer buffer, @NotNull LookupEngine engine) {
        if (stage == this.stretchingStage) {
            this.hasTiles = ArabicStretching.markTiles(buffer);
        } else if (this.fallback != null && stage == this.fallbackStage) {
            this.fallback.apply(engine);
        }
    }

    @Override
    public void finish(@NotNull GlyphBuffer buffer, @NotNull OpenTypeFont font) {
        if (this.hasTiles) {
            ArabicStretching.stretch(buffer, font);
        }
    }

}
