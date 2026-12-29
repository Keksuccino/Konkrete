package de.keksuccino.persephone.media.subtitle.shape.script;

import de.keksuccino.persephone.media.subtitle.shape.opentype.GlyphBuffer;
import de.keksuccino.persephone.media.subtitle.shape.opentype.LookupEngine;
import de.keksuccino.persephone.media.subtitle.shape.unicode.SyllabicData;

/**
 * What all scripts that get shaped syllable by syllable have in common: how the glyphs store their category, their position and the syllable they belong to.<br><br>
 *
 * {@link GlyphBuffer#getScriptData(int)} has the category in its lowest 6 bits, and the position above. {@link GlyphBuffer#getSyllable(int)} has the kind of the syllable in the lowest 4 bits, and a
 * running number from 1 to 15 above, which only has to be different from the one of the syllable before it.
 */
final class Syllables {

    private static final int CATEGORY_BITS = 6;
    private static final int CATEGORY_MASK = (1 << CATEGORY_BITS) - 1;
    static final int KIND_MASK = 0x0F;
    private static final int DOTTED_CIRCLE = 0x25CC;
    /** Looks like the letter ii. The only sequence of three characters with such a problem. */
    private static final int DEVANAGARI_RA = 0x0930;
    private static final int DEVANAGARI_VIRAMA = 0x094D;
    private static final int DEVANAGARI_I = 0x0907;

    private Syllables() {
    }

    /**
     * If a character needs another one in front of it.
     */
    static boolean isMark(int codepoint) {
        int category = Character.getType(codepoint);
        return category == Character.NON_SPACING_MARK || category == Character.COMBINING_SPACING_MARK || category == Character.ENCLOSING_MARK;
    }

    static int getCategory(GlyphBuffer buffer, int i) {
        return buffer.getScriptData(i) & CATEGORY_MASK;
    }

    static int getPosition(GlyphBuffer buffer, int i) {
        return buffer.getScriptData(i) >> CATEGORY_BITS;
    }

    static void set(GlyphBuffer buffer, int i, int category, int position) {
        buffer.setScriptData(i, position << CATEGORY_BITS | category);
    }

    static void setCategory(GlyphBuffer buffer, int i, int category) {
        set(buffer, i, category, getPosition(buffer, i));
    }

    static void setPosition(GlyphBuffer buffer, int i, int position) {
        set(buffer, i, getCategory(buffer, i), position);
    }

    static int getKind(GlyphBuffer buffer, int i) {
        return buffer.getSyllable(i) & KIND_MASK;
    }

    /**
     * Puts a dotted circle between vowels that shouldn't be written like that, see {@link SyllabicData#isDiscouraged(int, int)}. Has to happen before the characters get mapped to glyphs.
     */
    static void separateDiscouragedVowels(GlyphBuffer buffer) {
        int beforeLast = 0;
        int last = 0;
        buffer.startOutput();
        while (buffer.index < buffer.length) {
            if (!buffer.isIgnorable(buffer.index)) {
                int codepoint = buffer.codepoints[buffer.index];
                if (SyllabicData.isDiscouraged(last, codepoint) || beforeLast == DEVANAGARI_RA && last == DEVANAGARI_VIRAMA && codepoint == DEVANAGARI_I) {
                    buffer.insert(DOTTED_CIRCLE, 0, buffer.clusters[buffer.index], buffer.masks[buffer.index]);
                    // The same character can't be the start of another pair
                    codepoint = 0;
                }
                beforeLast = last;
                last = codepoint;
            }
            buffer.next();
        }
        buffer.finishOutput();
    }

    static int getEnd(GlyphBuffer buffer, int start) {
        int syllable = buffer.getSyllable(start);
        int end = start + 1;
        while (end < buffer.length && buffer.getSyllable(end) == syllable) {
            end++;
        }
        return end;
    }

    static void clear(GlyphBuffer buffer) {
        for (int i = 0; i < buffer.length; i++) {
            buffer.setSyllable(i, 0);
        }
    }

    /**
     * Gives broken syllables a dotted circle, so that their marks have something to sit on.
     *
     * @param circleGlyph The glyph for it. 0 if the font has none, then nothing happens.
     * @param category The category of the circle.
     * @param repha The category of a character that has to stay in front of the circle, or -1.
     */
    static void insertDottedCircles(GlyphBuffer buffer, LookupEngine engine, int circleGlyph, int broken, int category, int position, int repha) {
        if (circleGlyph == 0) {
            return;
        }
        engine.announceGlyph(circleGlyph);
        int last = 0;
        buffer.startOutput();
        while (buffer.index < buffer.length) {
            int syllable = buffer.getSyllable(buffer.index);
            if (syllable != last && (syllable & KIND_MASK) == broken) {
                last = syllable;
                int cluster = buffer.clusters[buffer.index];
                int mask = buffer.masks[buffer.index];
                while (buffer.index < buffer.length && buffer.getSyllable(buffer.index) == syllable && getCategory(buffer, buffer.index) == repha) {
                    buffer.next();
                }
                int circle = buffer.insert(DOTTED_CIRCLE, circleGlyph, cluster, mask);
                if (circle >= 0) {
                    set(buffer, circle, category, position);
                    buffer.setSyllable(circle, syllable);
                }
            } else {
                buffer.next();
            }
        }
        buffer.finishOutput();
    }

    /**
     * Sorts the glyphs of a syllable by their position. Glyphs with the same one keep their order. Merges the clusters of everything that a glyph moves over.
     */
    static void sortByPosition(GlyphBuffer buffer, int start, int end) {
        for (int i = start + 1; i < end; i++) {
            int position = getPosition(buffer, i);
            int target = i;
            while (target > start && getPosition(buffer, target - 1) > position) {
                target--;
            }
            if (target < i) {
                buffer.mergeClusters(target, i + 1);
                buffer.rotate(i, target);
            }
        }
    }

    /**
     * Several vowel signs in front of the base have the opposite order on the screen, but the marks behind each of them stay there. Only for a sorted syllable.
     *
     * @param position The position that all of them have.
     * @param category The category of the vowel signs, without their marks.
     */
    static void reverseVowels(GlyphBuffer buffer, int start, int end, int position, int category) {
        int first = start;
        while (first < end && getPosition(buffer, first) != position) {
            first++;
        }
        int last = first;
        while (last < end && getPosition(buffer, last) == position) {
            last++;
        }
        if (last - first < 2) {
            return;
        }
        buffer.reverse(first, last);
        for (int i = first; i < last; i++) {
            if (getCategory(buffer, i) == category) {
                buffer.reverse(first, i + 1);
                first = i + 1;
            }
        }
    }

}
