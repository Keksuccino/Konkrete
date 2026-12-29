package de.keksuccino.persephone.media.subtitle.shape.script;

import de.keksuccino.persephone.media.subtitle.font.OpenTypeFont;
import de.keksuccino.persephone.media.subtitle.shape.opentype.FeatureMap;
import de.keksuccino.persephone.media.subtitle.shape.opentype.GlyphBuffer;
import de.keksuccino.persephone.media.subtitle.shape.opentype.LookupEngine;
import org.jetbrains.annotations.NotNull;

import static de.keksuccino.persephone.media.subtitle.shape.script.UniversalCharacters.*;

/**
 * All complex scripts without rules of their own, like Sinhala, Tibetan, Javanese and Mongolian. Follows the specification of the Universal Shaping Engine.
 */
final class UniversalShaper extends SyllabicShaper {

    private static final int OPTIONS = FeatureMap.MANUAL_JOINERS | FeatureMap.PER_SYLLABLE;
    private static final String[] BASIC_FEATURES = {"rkrf", "abvf", "blwf", "half", "pstf", "vatu", "cjct"};
    /** The forms of a syllable, depending on the ones next to it. The index of a feature is the number of its form. */
    private static final String[] FORM_FEATURES = {"isol", "init", "medi", "fina"};
    private static final String[] PRESENTATION_FEATURES = {"abvs", "blws", "haln", "pres", "psts"};
    private static final int ISOLATED = 0;
    private static final int INITIAL = 1;
    private static final int MEDIAL = 2;
    private static final int FINAL = 3;
    private static final int NO_FORM = -1;

    /** Null if the forms belong to syllables instead of letters. */
    private final ArabicJoining joining;
    private final int[] formMasks = new int[FORM_FEATURES.length];
    private int allFormsMask;
    private int rephaMask;
    private int preBaseMask;
    private int syllableStage;
    private int preparationStage;
    private int rephaStage;
    private int preBaseStage;
    private int basicStage;

    /**
     * @param joined If the letters of the script are joined like Arabic ones.
     */
    UniversalShaper(boolean joined) {
        super(GRAMMAR, NO_SYLLABLE);
        this.joining = joined ? new ArabicJoining() : null;
    }

    @Override
    public void collectFeatures(@NotNull FeatureMap.Builder builder) {
        this.syllableStage = builder.endStage();
        builder.enable("locl", FeatureMap.PER_SYLLABLE);
        builder.enable("ccmp", FeatureMap.PER_SYLLABLE);
        builder.enable("nukt", FeatureMap.PER_SYLLABLE);
        builder.enable("akhn", OPTIONS);
        this.preparationStage = builder.endStage();
        builder.add("rphf", OPTIONS);
        this.rephaStage = builder.endStage();
        builder.enable("pref", OPTIONS);
        this.preBaseStage = builder.endStage();
        for (String feature : BASIC_FEATURES) {
            builder.enable(feature, OPTIONS);
        }
        this.basicStage = builder.endStage();
        for (String feature : FORM_FEATURES) {
            builder.add(feature, 0);
        }
        builder.endStage();
        for (String feature : PRESENTATION_FEATURES) {
            builder.enable(feature, FeatureMap.MANUAL_JOINERS);
        }
    }

    @Override
    public void initialize(@NotNull FeatureMap features, @NotNull OpenTypeFont font) {
        super.initialize(features, font);
        this.rephaMask = features.getMask("rphf");
        this.preBaseMask = features.getMask("pref");
        this.allFormsMask = 0;
        for (int i = 0; i < FORM_FEATURES.length; i++) {
            this.formMasks[i] = features.getMask(FORM_FEATURES[i]);
            this.allFormsMask |= this.formMasks[i];
        }
        // Without lookups, the mask can be the one that all glyphs have
        this.allFormsMask &= ~FeatureMap.GLOBAL_MASK;
        if (this.joining != null) {
            this.joining.initialize(features);
        }
    }

    @Override
    @NotNull
    public MarkAdvances getMarkAdvances() {
        return MarkAdvances.CLEAR_BEFORE_POSITIONING;
    }

    @Override
    public void prepareText(@NotNull GlyphBuffer buffer) {
        Syllables.separateDiscouragedVowels(buffer);
    }

    @Override
    public void setMasks(@NotNull GlyphBuffer buffer) {
        if (this.joining != null) {
            this.joining.join(buffer);
            for (int i = 0; i < buffer.length; i++) {
                buffer.masks[i] |= this.joining.getMask(buffer.getScriptData(i));
            }
        }
        for (int i = 0; i < buffer.length; i++) {
            Syllables.set(buffer, i, UniversalCharacters.getCategory(buffer.codepoints[i]), 0);
        }
    }

    @Override
    public void finishStage(int stage, @NotNull GlyphBuffer buffer, @NotNull LookupEngine engine) {
        if (stage == this.syllableStage) {
            this.findSyllables(buffer);
            this.markRephas(buffer);
            if (this.joining == null) {
                this.setForms(buffer);
            }
        } else if (stage == this.preparationStage) {
            buffer.clearSubstituted();
        } else if (stage == this.rephaStage) {
            this.recordRephas(buffer);
            buffer.clearSubstituted();
        } else if (stage == this.preBaseStage) {
            this.recordPreBase(buffer);
        } else if (stage == this.basicStage) {
            this.insertDottedCircles(buffer, engine, BROKEN_SYLLABLE, BASE, 0, REPHA);
            for (int start = 0, end; start < buffer.length; start = end) {
                end = Syllables.getEnd(buffer, start);
                switch (Syllables.getKind(buffer, start)) {
                    case VIRAMA_SYLLABLE, SAKOT_SYLLABLE, STANDARD_SYLLABLE, SYMBOL_SYLLABLE, BROKEN_SYLLABLE -> reorder(buffer, start, end);
                    default -> {
                    }
                }
            }
            Syllables.clear(buffer);
        }
    }

    private void findSyllables(GlyphBuffer buffer) {
        this.finder.start(buffer);
        for (int i = 0; i < buffer.length; i++) {
            int category = Syllables.getCategory(buffer, i);
            if (category != IGNORED && (category != NON_JOINER || !isMarkNext(buffer, i))) {
                this.finder.add(i, category);
            }
        }
        this.finder.finish(buffer);
    }

    /**
     * A non-joiner in front of a mark doesn't end the syllable.
     */
    private static boolean isMarkNext(GlyphBuffer buffer, int i) {
        int next = i + 1;
        while (next < buffer.length && Syllables.getCategory(buffer, next) == IGNORED) {
            next++;
        }
        return next < buffer.length && buffer.isMarkCharacter(next);
    }

    /**
     * Switches the feature <code>rphf</code> on for the characters at the start of every syllable that the font could turn into a repha. That's only the first one if it already is a repha, otherwise
     * it's the first three.
     */
    private void markRephas(GlyphBuffer buffer) {
        if (this.rephaMask == 0) {
            return;
        }
        for (int start = 0, end; start < buffer.length; start = end) {
            end = Syllables.getEnd(buffer, start);
            int limit = (Syllables.getCategory(buffer, start) == REPHA) ? start + 1 : Math.min(start + 3, end);
            for (int i = start; i < limit; i++) {
                buffer.masks[i] |= this.rephaMask;
            }
        }
    }

    private void setForms(GlyphBuffer buffer) {
        if (this.allFormsMask == 0) {
            return;
        }
        int lastStart = 0;
        int lastForm = NO_FORM;
        for (int start = 0, end; start < buffer.length; start = end) {
            end = Syllables.getEnd(buffer, start);
            if (!isJoining(buffer, start)) {
                lastForm = NO_FORM;
                continue;
            }
            if (lastForm != NO_FORM) {
                this.setForm(buffer, lastStart, start, (lastForm == FINAL) ? MEDIAL : INITIAL);
            }
            lastForm = (lastForm == NO_FORM) ? ISOLATED : FINAL;
            this.setForm(buffer, start, end, lastForm);
            if (hasNonJoiner(buffer, start, end)) {
                // The next syllable starts a new group
                lastForm = NO_FORM;
            }
            lastStart = start;
        }
    }

    /**
     * If a syllable has a form. Symbols and characters of other scripts have none, but invisible characters at the start of the text do.
     */
    private static boolean isJoining(GlyphBuffer buffer, int start) {
        int kind = Syllables.getKind(buffer, start);
        return kind != NO_SYLLABLE && kind != SYMBOL_SYLLABLE || start == 0 && Syllables.getCategory(buffer, start) == IGNORED;
    }

    private static boolean hasNonJoiner(GlyphBuffer buffer, int start, int end) {
        for (int i = start; i < end; i++) {
            if (Syllables.getCategory(buffer, i) == NON_JOINER) {
                return true;
            }
        }
        return false;
    }

    private void setForm(GlyphBuffer buffer, int start, int end, int form) {
        for (int i = start; i < end; i++) {
            buffer.masks[i] = buffer.masks[i] & ~this.allFormsMask | this.formMasks[form];
        }
    }

    /**
     * Gives the first glyph of every syllable that the font replaced with the feature <code>rphf</code> the category {@link UniversalCharacters#REPHA}, so that it moves behind the base later. Has to
     * be called directly after the stage with this feature, and {@link GlyphBuffer#clearSubstituted()} directly before the stage, otherwise it would also find glyphs that other features replaced.
     */
    private void recordRephas(GlyphBuffer buffer) {
        if (this.rephaMask == 0) {
            return;
        }
        for (int start = 0, end; start < buffer.length; start = end) {
            end = Syllables.getEnd(buffer, start);
            for (int i = start; i < end && (buffer.masks[i] & this.rephaMask) != 0; i++) {
                if (buffer.isSubstituted(i)) {
                    Syllables.setCategory(buffer, i, REPHA);
                    break;
                }
            }
        }
    }

    /**
     * Gives the first glyph of every syllable that the font replaced with the feature <code>pref</code> the category {@link UniversalCharacters#VOWEL_BEFORE}, so that it moves in front of the base
     * later. Has to be called directly after the stage with this feature, and {@link GlyphBuffer#clearSubstituted()} directly before the stage, otherwise it would also find glyphs that other features
     * replaced.
     */
    private void recordPreBase(GlyphBuffer buffer) {
        if (this.preBaseMask == 0) {
            return;
        }
        for (int start = 0, end; start < buffer.length; start = end) {
            end = Syllables.getEnd(buffer, start);
            for (int i = start; i < end; i++) {
                if (buffer.isSubstituted(i)) {
                    Syllables.setCategory(buffer, i, VOWEL_BEFORE);
                    break;
                }
            }
        }
    }

    private static boolean isHalant(GlyphBuffer buffer, int i) {
        int category = Syllables.getCategory(buffer, i);
        return (category == HALANT || category == HALANT_VOWEL || category == STACKER) && !buffer.isLigated(i);
    }

    private static boolean isBehindBase(int category) {
        return category >= MEDIAL_BEFORE && category <= FINAL_MODIFIER_BEHIND;
    }

    private static void reorder(GlyphBuffer buffer, int start, int end) {
        if (Syllables.getCategory(buffer, start) == REPHA && end - start > 1) {
            // To the end of the syllable, but in front of the first glyph that isn't part of the base
            int target = start + 1;
            while (target < end && !isBehindBase(Syllables.getCategory(buffer, target)) && !isHalant(buffer, target)) {
                target++;
            }
            target--;
            buffer.mergeClusters(start, target + 1);
            buffer.rotateForward(start, target);
        }
        // Vowel signs in front of the base go to the start, or behind the last visible halant
        int target = start;
        for (int i = start; i < end; i++) {
            int category = Syllables.getCategory(buffer, i);
            if (isHalant(buffer, i)) {
                target = i + 1;
            } else if ((category == VOWEL_BEFORE || category == VOWEL_MODIFIER_BEFORE) && buffer.getLigatureComponent(i) == 0 && target < i) {
                buffer.mergeClusters(target, i + 1);
                buffer.rotate(i, target);
            }
        }
    }

}
