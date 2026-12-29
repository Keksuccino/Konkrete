package de.keksuccino.persephone.media.subtitle.shape.script;

import de.keksuccino.persephone.media.subtitle.shape.opentype.FeatureMap;
import de.keksuccino.persephone.media.subtitle.shape.opentype.GlyphBuffer;

import static de.keksuccino.persephone.media.subtitle.shape.script.IndicCharacters.*;

/**
 * The second reordering of Indic syllables, after the font made the forms of the consonants. The place of vowel signs in front of the base, of the reph, and of consonants that go in front of the base
 * depends on which consonants the font combined. Words like reph and half form are explained in the docs of the package {@link de.keksuccino.persephone.media.subtitle.shape.script script}.
 */
final class IndicFinalOrder {

    private final IndicScript properties;
    private final int viramaGlyph;
    private final int preBaseMask;
    private final int initialMask;
    private final boolean malayalam;
    /** Malayalam and Tamil have no half forms. What looks like one is a letter without a vowel, and vowel signs go behind it. */
    private final boolean hasHalfForms;

    IndicFinalOrder(Character.UnicodeScript script, IndicScript properties, FeatureMap features, int viramaGlyph) {
        this.properties = properties;
        this.viramaGlyph = viramaGlyph;
        this.preBaseMask = features.getMask("pref");
        this.initialMask = features.getMask("init");
        this.malayalam = script == Character.UnicodeScript.MALAYALAM;
        this.hasHalfForms = !this.malayalam && script != Character.UnicodeScript.TAMIL;
    }

    private static int category(GlyphBuffer buffer, int i) {
        return Syllables.getCategory(buffer, i);
    }

    private static int position(GlyphBuffer buffer, int i) {
        return Syllables.getPosition(buffer, i);
    }

    /**
     * If a glyph is a virama that still is visible. When it got combined with something, it isn't one anymore.
     */
    private static boolean isHalant(GlyphBuffer buffer, int i) {
        return category(buffer, i) == HALANT && !buffer.isLigated(i);
    }

    private static boolean isVisibleJoiner(GlyphBuffer buffer, int i) {
        return isJoiner(category(buffer, i)) && !buffer.isLigated(i);
    }

    private static boolean isVisibleMatraOrHalant(GlyphBuffer buffer, int i) {
        return isMatra(category(buffer, i)) && !buffer.isLigated(i) || isHalant(buffer, i);
    }

    /**
     * If a glyph is the result of a ligature, and didn't get split again.
     */
    private static boolean isCombined(GlyphBuffer buffer, int i) {
        return buffer.isLigated(i) && !buffer.isMultiplied(i);
    }

    void reorder(GlyphBuffer buffer, int start, int end) {
        if (this.viramaGlyph != 0) {
            for (int i = start; i < end; i++) {
                if (buffer.glyphs[i] == this.viramaGlyph && buffer.isLigated(i) && buffer.isMultiplied(i)) {
                    // The font combined it and then split it again, so it's a normal virama
                    Syllables.setCategory(buffer, i, HALANT);
                    buffer.clearHistory(i);
                }
            }
        }
        boolean hasPreBase = this.preBaseMask != 0;
        int base = start;
        while (base < end && position(buffer, base) < POSITION_BASE) {
            base++;
        }
        if (base < end) {
            int candidate = hasPreBase ? this.findPreBase(buffer, base, end) : -1;
            if (candidate >= 0 && !(buffer.isSubstituted(candidate) && isCombined(buffer, candidate))) {
                // The font didn't combine it, so it's part of the consonants around the base
                hasPreBase = false;
                base = candidate;
                while (base < end && isHalant(buffer, base)) {
                    base++;
                }
                if (base < end) {
                    Syllables.setPosition(buffer, base, POSITION_BASE);
                }
            }
            if (base < end && this.malayalam) {
                base = skipUnformedConsonants(buffer, base, end);
            }
            if (base < end && start < base && position(buffer, base) > POSITION_BASE) {
                base--;
            }
        }
        if (base == end && start < base && category(buffer, base - 1) == JOINER && !buffer.isLigated(base - 1)) {
            base--;
        }
        if (base < end) {
            while (start < base && (category(buffer, base) == NUKTA && !buffer.isLigated(base) || isHalant(buffer, base))) {
                base--;
            }
        }
        if (start + 1 < end && start < base) {
            base = this.moveMatras(buffer, start, base, end);
        }
        if (start + 1 < end && position(buffer, start) == POSITION_REPH && (category(buffer, start) == REPHA) != isCombined(buffer, start)) {
            // A reph out of several characters only moves if the font made one, and one that's a character only if the font didn't do anything with it
            int target = this.findRephTarget(buffer, start, base, end);
            buffer.mergeClusters(start, target + 1);
            buffer.rotateForward(start, target);
            if (start < base && base <= target) {
                base--;
            }
        }
        if (hasPreBase && base + 1 < end) {
            this.movePreBase(buffer, start, base, end);
        }
        if (position(buffer, start) == POSITION_PRE_MATRA && isWordStart(buffer, start)) {
            buffer.masks[start] |= this.initialMask;
        }
    }

    private static boolean isWordStart(GlyphBuffer buffer, int i) {
        if (i > 0) {
            return !isPartOfWord(buffer.getCategory(i - 1));
        }
        return buffer.textBeforeLength == 0 || !isPartOfWord(Character.getType(buffer.textBefore[0]));
    }

    private static boolean isPartOfWord(int category) {
        return switch (category) {
            case Character.FORMAT, Character.UNASSIGNED, Character.PRIVATE_USE, Character.SURROGATE, Character.LOWERCASE_LETTER, Character.MODIFIER_LETTER, Character.OTHER_LETTER, Character.TITLECASE_LETTER, Character.UPPERCASE_LETTER, Character.COMBINING_SPACING_MARK, Character.ENCLOSING_MARK, Character.NON_SPACING_MARK -> true;
            default -> false;
        };
    }

    private int findPreBase(GlyphBuffer buffer, int base, int end) {
        for (int i = base + 1; i < end; i++) {
            if ((buffer.masks[i] & this.preBaseMask) != 0) {
                return i;
            }
        }
        return -1;
    }

    /**
     * In Malayalam, consonants that could go below the base, but that the font has no form for, become the base themselves.
     */
    private static int skipUnformedConsonants(GlyphBuffer buffer, int base, int end) {
        for (int i = base + 1; i < end; i++) {
            while (i < end && isVisibleJoiner(buffer, i)) {
                i++;
            }
            if (i == end || !isHalant(buffer, i)) {
                break;
            }
            i++;
            while (i < end && isVisibleJoiner(buffer, i)) {
                i++;
            }
            if (i < end && isConsonant(category(buffer, i)) && !buffer.isLigated(i) && position(buffer, i) == POSITION_BELOW) {
                base = i;
                Syllables.setPosition(buffer, base, POSITION_BASE);
            }
        }
        return base;
    }

    /**
     * Vowel signs in front of the base stand at the start of the syllable. They move closer to the base, behind the last visible virama, because everything before it doesn't belong to the same block of consonants.
     *
     * @return The new place of the base.
     */
    private int moveMatras(GlyphBuffer buffer, int start, int base, int end) {
        // Without a base, the last glyph has its place
        int target = (base == end) ? base - 2 : base - 1;
        if (this.hasHalfForms) {
            target = findMatraTarget(buffer, start, target, end);
        }
        if (start < target && position(buffer, target) != POSITION_PRE_MATRA) {
            for (int i = target; i > start; i--) {
                if (position(buffer, i - 1) == POSITION_PRE_MATRA) {
                    int old = i - 1;
                    if (old < base && base <= target) {
                        base--;
                    }
                    buffer.rotateForward(old, target);
                    buffer.mergeClusters(target, Math.min(end, base + 1));
                    target--;
                }
            }
        } else {
            for (int i = start; i < base; i++) {
                if (position(buffer, i) == POSITION_PRE_MATRA) {
                    buffer.mergeClusters(i, Math.min(end, base + 1));
                    break;
                }
            }
        }
        return base;
    }

    private static int findMatraTarget(GlyphBuffer buffer, int start, int from, int end) {
        int target = from;
        while (true) {
            while (target > start && !isVisibleMatraOrHalant(buffer, target)) {
                target--;
            }
            if (!isHalant(buffer, target) || position(buffer, target) == POSITION_PRE_MATRA) {
                // The virama of the vowel sign itself doesn't count
                return start;
            }
            // With a joiner behind it, the virama is part of a half form
            if (target + 1 < end && category(buffer, target + 1) == JOINER && target > start) {
                target--;
                continue;
            }
            return target;
        }
    }

    /**
     * Finds the glyph behind which the reph goes. The steps are the ones of the specification.
     */
    private int findRephTarget(GlyphBuffer buffer, int start, int base, int end) {
        int rephPosition = this.properties.rephPosition();
        // Steps 2 and 5: behind the first visible virama before the base
        int target = start + 1;
        while (target < base && !isHalant(buffer, target)) {
            target++;
        }
        if (target < base) {
            return (target + 1 < base && isVisibleJoiner(buffer, target + 1)) ? target + 1 : target;
        }
        if (rephPosition == POSITION_AFTER_MAIN) {
            // Step 3: behind the base and everything that belongs to it
            target = base;
            while (target + 1 < end && position(buffer, target + 1) <= POSITION_AFTER_MAIN) {
                target++;
            }
            if (target < end) {
                return target;
            }
        }
        if (rephPosition == POSITION_AFTER_SUBJOINED) {
            // Step 4: in front of the consonants and vowel signs behind the base
            target = base;
            while (target + 1 < end && position(buffer, target + 1) != POSITION_POST && position(buffer, target + 1) != POSITION_AFTER_POST && position(buffer, target + 1) != POSITION_MODIFIER) {
                target++;
            }
            if (target < end) {
                return target;
            }
        }
        // Step 6: at the end, but in front of the modifiers
        target = end - 1;
        while (target > start && position(buffer, target) == POSITION_MODIFIER) {
            target--;
        }
        if (isHalant(buffer, target)) {
            // In front of the virama of a vowel sign, so that both still are neighbors of it. Fonts expect that the end of the loop moves, too
            for (int i = base + 1; i < target; i++) {
                if (isMatra(category(buffer, i))) {
                    target--;
                }
            }
        }
        return target;
    }

    /**
     * Moves a ra that the font has a form for in front of the base.
     */
    private void movePreBase(GlyphBuffer buffer, int start, int base, int end) {
        int candidate = this.findPreBase(buffer, base, end);
        if (candidate < 0 || !isCombined(buffer, candidate)) {
            return;
        }
        int target = base;
        if (this.hasHalfForms) {
            while (target > start && !isVisibleMatraOrHalant(buffer, target - 1)) {
                target--;
            }
        }
        if (target > start && isHalant(buffer, target - 1) && target < end && isVisibleJoiner(buffer, target)) {
            target++;
        }
        buffer.mergeClusters(target, candidate + 1);
        buffer.rotate(candidate, target);
    }

}
