package de.keksuccino.persephone.media.subtitle.shape;

import de.keksuccino.persephone.media.subtitle.font.OpenTypeFont;
import de.keksuccino.persephone.media.subtitle.shape.opentype.GlyphBuffer;
import de.keksuccino.persephone.media.subtitle.shape.script.ScriptShaper;
import de.keksuccino.persephone.media.subtitle.shape.unicode.CharacterData;
import de.keksuccino.persephone.media.subtitle.shape.unicode.Compositions;

/**
 * Finds the glyph for every character. The same text can be written with letters that contain their marks, or with letters and marks behind them. The font decides which of both gets used: whatever it
 * has glyphs for. Characters that nobody has a glyph for get the glyph 0. Not thread-safe.
 */
final class GlyphMapper {

    /** The value of {@link GlyphBuffer#getSpaceData(int)} for everything that isn't a replaced space. */
    static final int NO_SPACE = 0;
    /**
     * How wide a space is that the font doesn't have. It got the glyph of the normal space, and {@link GlyphBuffer#setSpaceData(int, int)} remembers this value until {@link #setSpaceWidths()}. Values
     * from 1 to 16 mean one em divided by the value, for example 4 is a quarter of an em. All others have a constant, like this one for 4/18 em.
     */
    private static final int SPACE_4_OF_18_EM = 17;
    private static final int SPACE_LIKE_DIGIT = 18;
    /** As wide as a period, or as a comma if the font has no period. */
    private static final int SPACE_LIKE_PERIOD = 19;
    /** Half as wide as the normal space. */
    private static final int SPACE_NARROW = 20;
    /** As wide as the normal space, so the advance of its glyph is right already. */
    private static final int SPACE_NORMAL = 21;

    /** More marks on one letter are nonsense, and sorting them would be slow. */
    private static final int MAX_MARKS = 32;
    private static final int GRAPHEME_JOINER = 0x34F;
    private static final int HYPHEN = 0x2010;
    private static final int NON_BREAKING_HYPHEN = 0x2011;

    private final Compositions compositions = new Compositions();
    private GlyphBuffer buffer;
    private OpenTypeFont font;
    private ScriptShaper shaper;
    /** If some spaces need a width from {@link GlyphBuffer#getSpaceData(int)}. */
    private boolean hasReplacedSpaces;

    /**
     * Fills in all glyphs of the buffer. The number of characters can change.
     */
    void map(OpenTypeFont font, GlyphBuffer buffer, ScriptShaper shaper) {
        this.font = font;
        this.buffer = buffer;
        this.shaper = shaper;
        this.hasReplacedSpaces = false;
        if (this.mapSimple()) {
            return;
        }
        ScriptShaper.CompositionMode composition = shaper.getCompositionMode();
        boolean hasMarks = this.mapCharacters(composition);
        if (hasMarks) {
            this.sortMarks();
        }
        if (hasMarks && composition == ScriptShaper.CompositionMode.COMPOSED || composition == ScriptShaper.CompositionMode.DECOMPOSED_FIRST) {
            this.composeMarks();
        }
    }

    /**
     * Gives spaces that the font doesn't have their own width, because they got the glyph of the normal space. Has to be called when all glyphs of the buffer have their advances.
     */
    void setSpaceWidths() {
        if (!this.hasReplacedSpaces) {
            return;
        }
        GlyphBuffer buffer = this.buffer;
        int em = this.font.scale(this.font.getUnitsPerEm());
        for (int i = 0; i < buffer.length; i++) {
            int kind = buffer.isLigated(i) ? NO_SPACE : buffer.getSpaceData(i);
            switch (kind) {
                case NO_SPACE, SPACE_NORMAL -> {
                }
                case SPACE_4_OF_18_EM -> buffer.advances[i] = (int) (em * 4L / 18);
                case SPACE_LIKE_DIGIT -> this.setWidthOf(i, "0123456789");
                case SPACE_LIKE_PERIOD -> this.setWidthOf(i, ".,");
                case SPACE_NARROW -> buffer.advances[i] /= 2;
                default -> buffer.advances[i] = (em + kind / 2) / kind;
            }
        }
    }

    /**
     * Gives a space the width of the first of some characters that the font has.
     */
    private void setWidthOf(int i, String characters) {
        for (int j = 0; j < characters.length(); j++) {
            int glyph = this.font.getGlyph(characters.charAt(j));
            if (glyph != 0) {
                this.buffer.advances[i] = this.font.getScaledAdvance(glyph);
                return;
            }
        }
    }

    /**
     * The fast way for most text: gives every character its glyph directly. That only works if the text has no marks, if the font has all characters, and if the shaper doesn't want to take characters
     * apart.
     *
     * @return False if it doesn't work, so that the normal passes have to follow. Then the buffer is unchanged, apart from the glyphs.
     */
    private boolean mapSimple() {
        if (this.shaper.getCompositionMode() == ScriptShaper.CompositionMode.DECOMPOSED_FIRST) {
            return false;
        }
        GlyphBuffer buffer = this.buffer;
        for (int i = 0; i < buffer.length; i++) {
            if (buffer.isMarkCharacter(i)) {
                return false;
            }
            int glyph = this.font.getGlyph(buffer.codepoints[i]);
            if (glyph == 0) {
                return false;
            }
            buffer.glyphs[i] = glyph;
        }
        return true;
    }

    /**
     * The first pass: gives every character its glyph, and takes some of them apart into a letter and its marks. Which ones that are depends on the mode:
     * <ul>
     *     <li><code>COMPOSED</code>: only characters with marks behind them.</li>
     *     <li><code>DECOMPOSED_FIRST</code>: all characters.</li>
     *     <li><code>NONE</code>: no characters.</li>
     * </ul>
     *
     * In all modes, this also happens to characters that the font doesn't have, and it only happens if the font has glyphs for the parts.
     *
     * @return If any character has marks behind it. A mark without a character in front of it doesn't count.
     */
    private boolean mapCharacters(ScriptShaper.CompositionMode composition) {
        GlyphBuffer buffer = this.buffer;
        boolean keepSimple = composition != ScriptShaper.CompositionMode.DECOMPOSED_FIRST;
        boolean keepMarked = composition == ScriptShaper.CompositionMode.NONE;
        boolean hasMarks = false;
        buffer.startOutput();
        while (buffer.index < buffer.length) {
            // The last character in front of a mark belongs to it
            int end = buffer.index + 1;
            while (end < buffer.length && !buffer.isMarkCharacter(end)) {
                end++;
            }
            if (end < buffer.length) {
                end--;
            }
            int count = end - buffer.index;
            for (int i = 0; i < count; i++) {
                this.mapCharacter(keepSimple);
            }
            if (buffer.index == buffer.length) {
                break;
            }
            hasMarks = true;
            end = buffer.index + 1;
            while (end < buffer.length && buffer.isMarkCharacter(end)) {
                end++;
            }
            this.mapCluster(end - buffer.index, keepMarked);
        }
        buffer.finishOutput();
        return hasMarks;
    }

    /**
     * Maps a character together with the marks behind it.
     *
     * @param count The number of characters, including the first one.
     * @param keepSimple See {@link #mapCharacter(boolean)}.
     */
    private void mapCluster(int count, boolean keepSimple) {
        GlyphBuffer buffer = this.buffer;
        for (int i = 0; i < count; i++) {
            if (CharacterData.isVariationSelector(buffer.codepoints[buffer.index + i])) {
                this.mapVariations(count);
                return;
            }
        }
        for (int i = 0; i < count; i++) {
            this.mapCharacter(keepSimple);
        }
    }

    /**
     * Maps characters with variation selectors, which ask for a special form of the character in front of them.
     */
    private void mapVariations(int count) {
        GlyphBuffer buffer = this.buffer;
        // The number of characters that are left, because adding glyphs moves the end of the cluster
        int remaining = count;
        while (remaining > 1) {
            int codepoint = buffer.codepoints[buffer.index];
            int selector = buffer.codepoints[buffer.index + 1];
            if (!CharacterData.isVariationSelector(selector)) {
                this.keep();
                remaining--;
                continue;
            }
            int glyph = this.font.getGlyph(codepoint, selector);
            if (glyph != 0) {
                // They normally have one cluster already, but not in reversed text where the selector was the first character
                buffer.mergeClusters(buffer.index, buffer.index + 2);
                buffer.glyphs[buffer.index] = glyph;
                buffer.next();
                buffer.index++;
            } else {
                // The font can still have a lookup for both. The selector isn't a mark anymore then, which decides about the marks behind it
                this.keep();
                buffer.setCategory(buffer.index, Character.FORMAT);
                this.keep();
            }
            remaining -= 2;
            while (remaining > 0 && CharacterData.isVariationSelector(buffer.codepoints[buffer.index])) {
                this.keep();
                remaining--;
            }
        }
        if (remaining > 0) {
            this.keep();
        }
    }

    /**
     * Takes the next character as it is.
     */
    private void keep() {
        this.buffer.glyphs[this.buffer.index] = this.font.getGlyph(this.buffer.codepoints[this.buffer.index]);
        this.buffer.next();
    }

    private void keepAs(int glyph) {
        this.buffer.glyphs[this.buffer.index] = glyph;
        this.buffer.next();
    }

    /**
     * Maps the next character, and takes it apart if necessary.
     *
     * @param keepSimple If the character stays as it is when the font has it. Otherwise it only stays when it can't be taken apart.
     */
    private void mapCharacter(boolean keepSimple) {
        GlyphBuffer buffer = this.buffer;
        int codepoint = buffer.codepoints[buffer.index];
        int glyph = this.font.getGlyph(codepoint);
        if (keepSimple && glyph != 0) {
            this.keepAs(glyph);
            return;
        }
        if (this.insertDecomposition(codepoint, keepSimple)) {
            buffer.index++;
            return;
        }
        if (glyph == 0) {
            int space = (buffer.getCategory(buffer.index) == Character.SPACE_SEPARATOR) ? getSpaceKind(codepoint) : NO_SPACE;
            if (space != NO_SPACE) {
                glyph = this.font.getGlyph(' ');
                if (glyph != 0) {
                    buffer.setSpaceData(buffer.index, space);
                    this.hasReplacedSpaces = true;
                }
            } else if (codepoint == NON_BREAKING_HYPHEN) {
                glyph = this.font.getGlyph(HYPHEN);
            }
        }
        this.keepAs(glyph);
    }

    /**
     * Adds the parts of a character to the output, if the font has all of them. The first part can have parts again.
     *
     * @param shortest If it stops as soon as the font has all parts. Otherwise the parts are as small as possible.
     */
    private boolean insertDecomposition(int codepoint, boolean shortest) {
        long decomposition = this.shaper.decompose(this.compositions, codepoint);
        int first = (int) (decomposition >>> 32);
        int second = (int) decomposition;
        if (decomposition == 0L) {
            return false;
        }
        int secondGlyph = (second == 0) ? 0 : this.font.getGlyph(second);
        if (second != 0 && secondGlyph == 0) {
            return false;
        }
        int firstGlyph = this.font.getGlyph(first);
        if (shortest && firstGlyph != 0 || !this.insertDecomposition(first, shortest)) {
            if (firstGlyph == 0) {
                return false;
            }
            this.insert(first, firstGlyph);
        }
        if (second != 0) {
            this.insert(second, secondGlyph);
        }
        return true;
    }

    private void insert(int codepoint, int glyph) {
        int i = this.buffer.insert();
        if (i >= 0) {
            this.buffer.setCharacter(i, codepoint);
            this.buffer.glyphs[i] = glyph;
        }
    }

    private static int getSpaceKind(int codepoint) {
        return switch (codepoint) {
            case ' ', 0xA0 -> SPACE_NORMAL;
            case 0x2000, 0x2002 -> 2;
            case 0x2001, 0x2003, 0x3000 -> 1;
            case 0x2004 -> 3;
            case 0x2005 -> 4;
            case 0x2006 -> 6;
            case 0x2007 -> SPACE_LIKE_DIGIT;
            case 0x2008 -> SPACE_LIKE_PERIOD;
            case 0x2009 -> 5;
            case 0x200A -> 16;
            case 0x202F -> SPACE_NARROW;
            case 0x205F -> SPACE_4_OF_18_EM;
            default -> NO_SPACE;
        };
    }

    /**
     * The second pass: brings the marks behind every letter into a defined order.
     */
    private void sortMarks() {
        GlyphBuffer buffer = this.buffer;
        boolean hasJoiners = false;
        for (int i = 0; i < buffer.length; i++) {
            hasJoiners |= buffer.codepoints[i] == GRAPHEME_JOINER;
            if (buffer.getCombiningClass(i) == 0) {
                continue;
            }
            int end = i + 1;
            while (end < buffer.length && buffer.getCombiningClass(end) != 0) {
                end++;
            }
            if (end - i <= MAX_MARKS) {
                buffer.sortByCombiningClass(i, end);
                this.shaper.reorderMarks(buffer, i, end);
            }
            i = end - 1;
        }
        if (hasJoiners) {
            // A grapheme joiner prevents that marks get sorted. If it didn't change anything, lookups may ignore it
            for (int i = 1; i < buffer.length - 1; i++) {
                if (buffer.codepoints[i] == GRAPHEME_JOINER && (buffer.getCombiningClass(i + 1) == 0 || buffer.getCombiningClass(i - 1) <= buffer.getCombiningClass(i + 1))) {
                    buffer.unhide(i);
                }
            }
        }
    }

    /**
     * The third pass: combines letters and marks again if the font has a glyph for both together.
     */
    private void composeMarks() {
        GlyphBuffer buffer = this.buffer;
        if (buffer.length == 0) {
            return;
        }
        buffer.startOutput();
        buffer.next();
        int starter = 0;
        while (buffer.index < buffer.length) {
            int last = buffer.outputLength - 1;
            // Something between the letter and the mark blocks it, except for marks that sit somewhere else
            if (buffer.isMarkCharacter(buffer.index) && (starter == last || buffer.getCombiningClass(last) < buffer.getCombiningClass(buffer.index))) {
                int composed = this.shaper.compose(this.compositions, buffer.codepoints[starter], buffer.codepoints[buffer.index]);
                int glyph = (composed == 0) ? 0 : this.font.getGlyph(composed);
                if (glyph != 0) {
                    buffer.next();
                    buffer.mergeOutputClusters(starter, buffer.outputLength);
                    buffer.outputLength--;
                    buffer.setCharacter(starter, composed);
                    buffer.glyphs[starter] = glyph;
                    continue;
                }
            }
            buffer.next();
            if (buffer.getCombiningClass(buffer.outputLength - 1) == 0) {
                starter = buffer.outputLength - 1;
            }
        }
        buffer.finishOutput();
    }

}
