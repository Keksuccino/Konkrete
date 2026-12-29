package de.keksuccino.persephone.media.subtitle.shape.script;

import de.keksuccino.persephone.media.subtitle.font.OpenTypeFont;
import de.keksuccino.persephone.media.subtitle.shape.opentype.FeatureMap;
import de.keksuccino.persephone.media.subtitle.shape.opentype.GlyphBuffer;

import static de.keksuccino.persephone.media.subtitle.shape.script.IndicCharacters.*;

/**
 * The first reordering of Indic syllables: finds the base consonant, sorts everything else around it, and decides which consonants may get which forms. The steps have the order of the specification.
 */
final class IndicInitialOrder {

    private final Character.UnicodeScript script;
    private final IndicScript properties;
    private final boolean oldRules;
    private final FeatureMap features;
    private final int viramaGlyph;
    /** Old fonts and the ones for Malayalam have rules with a context that also count when it comes to the question what a font can do. */
    private final boolean withoutContext;
    private final int rephMask;
    private final int preBaseMask;
    private final int belowMask;
    private final int aboveMask;
    private final int halfMask;
    private final int postMask;
    private final int[] sequence = new int[3];
    /** The results of {@link #getConsonantPosition(int)}: glyph + 1 in the upper bits and the position in the lowest 4. The lowest bits of the glyph are its place. */
    private final int[] knownPositions = new int[256];

    IndicInitialOrder(Character.UnicodeScript script, IndicScript properties, boolean oldRules, FeatureMap features, OpenTypeFont font) {
        this.script = script;
        this.properties = properties;
        this.oldRules = oldRules;
        this.features = features;
        this.viramaGlyph = font.getGlyph(properties.virama());
        this.withoutContext = !oldRules && script != Character.UnicodeScript.MALAYALAM;
        this.rephMask = features.getMask("rphf");
        this.preBaseMask = features.getMask("pref");
        this.belowMask = features.getMask("blwf");
        this.aboveMask = features.getMask("abvf");
        this.halfMask = features.getMask("half");
        this.postMask = features.getMask("pstf");
    }

    private boolean wouldSubstitute(String feature, int first, int second) {
        this.sequence[0] = first;
        this.sequence[1] = second;
        return this.features.wouldSubstitute(feature, this.sequence, 2, this.withoutContext);
    }

    /**
     * If a consonant has a form together with the virama. The new rules have the virama in front of it, but many fonts still have the lookups for the old order.
     */
    private boolean hasForm(String feature, int glyph) {
        return this.wouldSubstitute(feature, this.viramaGlyph, glyph) || this.wouldSubstitute(feature, glyph, this.viramaGlyph);
    }

    /**
     * Asks the font which consonants can have a form below or behind the base. All other ones can only be the base.
     */
    void findConsonantPositions(GlyphBuffer buffer) {
        if (this.viramaGlyph == 0) {
            return;
        }
        for (int i = 0; i < buffer.length; i++) {
            if (Syllables.getPosition(buffer, i) == POSITION_BASE) {
                Syllables.setPosition(buffer, i, this.getConsonantPosition(buffer.glyphs[i]));
            }
        }
    }

    private int getConsonantPosition(int glyph) {
        int place = glyph & this.knownPositions.length - 1;
        int known = this.knownPositions[place];
        if (known >> 4 != glyph + 1) {
            known = glyph + 1 << 4 | this.findConsonantPosition(glyph);
            this.knownPositions[place] = known;
        }
        return known & 0x0F;
    }

    private int findConsonantPosition(int glyph) {
        if (this.hasForm("blwf", glyph) || this.hasForm("vatu", glyph)) {
            return POSITION_BELOW;
        }
        // Consonants that move in front of the base get found the same way as the ones behind it
        return (this.hasForm("pstf", glyph) || this.hasForm("pref", glyph)) ? POSITION_POST : POSITION_BASE;
    }

    private static int category(GlyphBuffer buffer, int i) {
        return Syllables.getCategory(buffer, i);
    }

    private static int position(GlyphBuffer buffer, int i) {
        return Syllables.getPosition(buffer, i);
    }

    void reorder(GlyphBuffer buffer, int start, int end) {
        if (this.script == Character.UnicodeScript.KANNADA && start + 3 <= end && category(buffer, start) == RA && category(buffer, start + 1) == HALANT && category(buffer, start + 2) == JOINER) {
            // The joiner prevents a reph. In Kannada, it can stand on both sides of the virama for that
            buffer.mergeClusters(start + 1, start + 3);
            buffer.rotate(start + 2, start + 1);
        }
        int rephEnd = this.getRephEnd(buffer, start, end);
        int base = this.findBase(buffer, start, end, rephEnd);
        // Without any other consonant, ra is the base itself
        boolean hasReph = rephEnd > start && !(base == start && rephEnd - start <= 2);
        for (int i = start; i < base; i++) {
            Syllables.setPosition(buffer, i, Math.min(POSITION_PRE_CONSONANT, position(buffer, i)));
        }
        if (base < end) {
            Syllables.setPosition(buffer, base, POSITION_BASE);
        }
        if (hasReph) {
            Syllables.setPosition(buffer, start, POSITION_REPH);
        }
        if (this.oldRules) {
            this.moveHalant(buffer, base, end);
        }
        attachMarks(buffer, start, end);
        attachToConsonants(buffer, base, end);
        base = this.sort(buffer, start, end);
        this.setMasks(buffer, start, base, end);
    }

    /**
     * Finds out if the syllable starts with a reph.
     *
     * @return The first character behind it, or the start if there is none.
     */
    private int getRephEnd(GlyphBuffer buffer, int start, int end) {
        int rephEnd = start;
        if (this.properties.reph() == IndicScript.Reph.CHARACTER) {
            if (category(buffer, start) != REPHA) {
                return start;
            }
            rephEnd = start + 1;
        } else {
            boolean explicit = this.properties.reph() == IndicScript.Reph.EXPLICIT;
            if (this.rephMask == 0 || start + 3 > end || (explicit ? category(buffer, start + 2) != JOINER : isJoiner(category(buffer, start + 2)))) {
                return start;
            }
            boolean found = this.wouldSubstitute("rphf", buffer.glyphs[start], buffer.glyphs[start + 1]);
            if (!found && explicit) {
                this.sequence[2] = buffer.glyphs[start + 2];
                found = this.features.wouldSubstitute("rphf", this.sequence, 3, this.withoutContext);
            }
            if (!found) {
                return start;
            }
            rephEnd = start + 2;
        }
        while (rephEnd < end && isJoiner(category(buffer, rephEnd))) {
            rephEnd++;
        }
        return rephEnd;
    }

    /**
     * Step 1: goes back from the end of the syllable to a consonant that has no form below or behind the base, or to the first one. Forms behind the base have to follow the ones below it.
     */
    private int findBase(GlyphBuffer buffer, int start, int end, int rephEnd) {
        int base = (rephEnd > start) ? start : end;
        boolean seenBelow = false;
        for (int i = end - 1; i >= rephEnd; i--) {
            if (isConsonant(category(buffer, i))) {
                base = i;
                int position = position(buffer, i);
                if (position != POSITION_BELOW && (position != POSITION_POST || seenBelow)) {
                    break;
                }
                seenBelow |= position == POSITION_BELOW;
            } else if (i > start && category(buffer, i) == JOINER && category(buffer, i - 1) == HALANT) {
                // A joiner behind the virama asks for a half form, so the consonant behind it is the base
                break;
            }
        }
        return base;
    }

    /**
     * Fonts with the old rules expect the first virama behind the base after the last consonant.
     */
    private void moveHalant(GlyphBuffer buffer, int base, int end) {
        // In Kannada, only if there isn't one already
        boolean onlyOne = this.script == Character.UnicodeScript.KANNADA;
        for (int i = base + 1; i < end; i++) {
            if (category(buffer, i) != HALANT) {
                continue;
            }
            int target = end - 1;
            while (target > i && !isConsonant(category(buffer, target)) && !(onlyOne && category(buffer, target) == HALANT)) {
                target--;
            }
            if (target > i && category(buffer, target) != HALANT) {
                buffer.rotateForward(i, target);
            }
            break;
        }
    }

    /**
     * Everything that belongs to the character in front of it has to move together with it.
     */
    private static void attachMarks(GlyphBuffer buffer, int start, int end) {
        int last = 0;
        for (int i = start; i < end; i++) {
            int category = category(buffer, i);
            switch (category) {
                case JOINER, NON_JOINER, NUKTA, MEDIAL_CONSONANT, HALANT -> {
                    int position = last;
                    if (category == HALANT && position == POSITION_PRE_MATRA) {
                        // Only the vowel sign goes to the front, and the virama behind it stays with what was there before
                        for (int j = i; j > start; j--) {
                            if (position(buffer, j - 1) != POSITION_PRE_MATRA) {
                                position = position(buffer, j - 1);
                                break;
                            }
                        }
                    }
                    Syllables.setPosition(buffer, i, position);
                }
                default -> {
                    int position = position(buffer, i);
                    if (position != POSITION_MODIFIER) {
                        if (category == LATE_MATRA && i > start && category(buffer, i - 1) == SYLLABLE_MODIFIER) {
                            Syllables.setPosition(buffer, i - 1, position);
                        }
                        last = position;
                    }
                }
            }
        }
    }

    /**
     * Consonants behind the base own everything between them and the consonant or vowel sign before them, for example the virama.
     */
    private static void attachToConsonants(GlyphBuffer buffer, int base, int end) {
        int last = base;
        for (int i = base + 1; i < end; i++) {
            if (isConsonant(category(buffer, i))) {
                for (int j = last + 1; j < i; j++) {
                    if (position(buffer, j) < POSITION_MODIFIER) {
                        Syllables.setPosition(buffer, j, position(buffer, i));
                    }
                }
                last = i;
            } else if (isMatra(category(buffer, i))) {
                last = i;
            }
        }
    }

    /**
     * Sorts the syllable by the positions.
     *
     * @return The new place of the base.
     */
    private int sort(GlyphBuffer buffer, int start, int end) {
        // The clusters get merged after the sorting, when it's clear which characters changed their places
        int syllable = buffer.getSyllable(start);
        for (int i = start; i < end; i++) {
            buffer.setSyllable(i, Math.min(i - start, 255));
        }
        for (int i = start + 1; i < end; i++) {
            int position = position(buffer, i);
            int target = i;
            while (target > start && position(buffer, target - 1) > position) {
                target--;
            }
            if (target < i) {
                buffer.rotate(i, target);
            }
        }
        int base = start;
        int firstMatra = -1;
        int lastMatra = -1;
        while (base < end && position(buffer, base) != POSITION_BASE) {
            if (position(buffer, base) == POSITION_PRE_MATRA) {
                firstMatra = (firstMatra < 0) ? base : firstMatra;
                lastMatra = base;
            }
            base++;
        }
        if (firstMatra < lastMatra) {
            reverseMatras(buffer, firstMatra, lastMatra + 1);
        }
        if (this.oldRules || end - start > 127) {
            buffer.mergeClusters(base, end);
        } else {
            mergeMoved(buffer, start, base, end);
        }
        for (int i = start; i < end; i++) {
            buffer.setSyllable(i, syllable);
        }
        return base;
    }

    /**
     * Several vowel signs in front of the base have the opposite order. Marks stay behind their sign.
     */
    private static void reverseMatras(GlyphBuffer buffer, int start, int end) {
        buffer.reverse(start, end);
        int first = start;
        for (int i = start; i < end; i++) {
            if (isMatra(category(buffer, i))) {
                buffer.reverse(first, i + 1);
                first = i + 1;
            }
        }
    }

    /**
     * Merges the clusters of all glyphs from the base on that swapped their places. The syllable numbers are the old places. Every glyph is part of a circle: at the place where it came from is another one, and
     * so on, until it gets back to the first one.
     */
    private static void mergeMoved(GlyphBuffer buffer, int start, int base, int end) {
        for (int i = base; i < end; i++) {
            if (buffer.getSyllable(i) == 255) {
                continue;
            }
            int first = i;
            int last = i;
            int j = start + buffer.getSyllable(i);
            while (j != i) {
                first = Math.min(first, j);
                last = Math.max(last, j);
                int next = start + buffer.getSyllable(j);
                buffer.setSyllable(j, 255);
                j = next;
            }
            buffer.mergeClusters(Math.max(base, first), last + 1);
        }
    }

    private void setMasks(GlyphBuffer buffer, int start, int base, int end) {
        for (int i = start; i < end && position(buffer, i) == POSITION_REPH; i++) {
            buffer.masks[i] |= this.rephMask;
        }
        int beforeMask = this.halfMask | ((!this.oldRules && this.properties.subjoinsBeforeBase()) ? this.belowMask : 0);
        for (int i = start; i < base; i++) {
            buffer.masks[i] |= beforeMask;
        }
        int behindMask = this.belowMask | this.aboveMask | this.postMask;
        for (int i = base + 1; i < end; i++) {
            buffer.masks[i] |= behindMask;
        }
        if (this.oldRules && this.script == Character.UnicodeScript.DEVANAGARI) {
            // With the old rules, only ra can be below a half form
            for (int i = start; i + 1 < base; i++) {
                if (category(buffer, i) == RA && category(buffer, i + 1) == HALANT && (i + 2 == base || category(buffer, i + 2) != JOINER)) {
                    buffer.masks[i] |= this.belowMask;
                    buffer.masks[i + 1] |= this.belowMask;
                }
            }
        }
        if (this.preBaseMask != 0) {
            // The first virama and ra behind the base that the font would put in front of it
            for (int i = base + 1; i + 1 < end; i++) {
                if (this.wouldSubstitute("pref", buffer.glyphs[i], buffer.glyphs[i + 1])) {
                    buffer.masks[i] |= this.preBaseMask;
                    buffer.masks[i + 1] |= this.preBaseMask;
                    break;
                }
            }
        }
        for (int i = start + 1; i < end; i++) {
            if (category(buffer, i) == NON_JOINER) {
                // Prevents the half form of the consonant in front of it
                int j = i;
                do {
                    j--;
                    buffer.masks[j] &= ~this.halfMask;
                } while (j > start && !isConsonant(category(buffer, j)));
            }
        }
    }

}
