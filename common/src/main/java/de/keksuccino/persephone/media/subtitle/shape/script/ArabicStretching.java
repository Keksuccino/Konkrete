package de.keksuccino.persephone.media.subtitle.shape.script;

import de.keksuccino.persephone.media.subtitle.font.OpenTypeFont;
import de.keksuccino.persephone.media.subtitle.shape.opentype.GlyphBuffer;

/**
 * The feature <code>stch</code>: signs that are as wide as the word behind them, like the Syriac abbreviation mark, which is a line above it. The font splits the sign into tiles. Every second tile,
 * starting with the second one, can get repeated to fill the space. All others are there once.
 */
final class ArabicStretching {

    /** Values for {@link GlyphBuffer#setScriptData(int, int)}. The numbers below belong to {@link ArabicJoining}. */
    private static final int FIXED = ArabicJoining.NONE + 1;
    private static final int REPEATING = ArabicJoining.NONE + 2;

    private ArabicStretching() {
    }

    /**
     * Has to be called directly after the substitutions of the feature.
     *
     * @return If there are any tiles.
     */
    static boolean markTiles(GlyphBuffer buffer) {
        boolean found = false;
        for (int i = 0; i < buffer.length; i++) {
            if (buffer.isMultiplied(i)) {
                buffer.setScriptData(i, (buffer.getLigatureComponent(i) % 2 == 0) ? FIXED : REPEATING);
                found = true;
            }
        }
        return found;
    }

    private static boolean isTile(GlyphBuffer buffer, int i) {
        int data = buffer.getScriptData(i);
        return data == FIXED || data == REPEATING;
    }

    /**
     * Repeats the tiles until they are as wide as the word behind them, and moves them above it. Has to be called when all glyphs have their final positions.
     */
    static void stretch(GlyphBuffer buffer, OpenTypeFont font) {
        for (int i = 0; i < buffer.length; i++) {
            if (isTile(buffer, i)) {
                int end = i + 1;
                while (end < buffer.length && isTile(buffer, end)) {
                    end++;
                }
                i = stretch(buffer, font, i, end) - 1;
            }
        }
    }

    /**
     * @param start The first tile. The order of the glyphs is the one of the text, so the first tile is the one on the right.
     * @param end Behind the last tile. The word follows there.
     * @return The end of the tiles after repeating them.
     */
    private static int stretch(GlyphBuffer buffer, OpenTypeFont font, int start, int end) {
        int fixedWidth = 0;
        int repeatingWidth = 0;
        int repeatingCount = 0;
        for (int i = start; i < end; i++) {
            int width = font.getScaledAdvance(buffer.glyphs[i]);
            if (buffer.getScriptData(i) == FIXED) {
                fixedWidth += width;
            } else {
                repeatingWidth += width;
                repeatingCount++;
            }
        }
        int remaining = -fixedWidth;
        for (int i = end; i < buffer.length && !isTile(buffer, i) && (buffer.isIgnorable(i) || isWordCategory(buffer.getCategory(i))); i++) {
            remaining += buffer.advances[i];
        }
        int copies = 0;
        int overlap = 0;
        // Tiles that are wider than the word stand out on both sides by the same amount
        int offset = Math.max(0, repeatingWidth - remaining) / 2;
        if (remaining > repeatingWidth && repeatingWidth > 0) {
            // As many copies that they are at least as wide as the word. What's too much makes them overlap
            copies = (remaining - 1) / repeatingWidth;
            overlap = (repeatingWidth * (copies + 1) - remaining) / (copies * repeatingCount);
        }
        for (int i = start; i < end; i++) {
            int width = font.getScaledAdvance(buffer.glyphs[i]);
            int added = (buffer.getScriptData(i) == REPEATING) ? buffer.repeat(i, copies) : 0;
            end += added;
            for (int last = i + added; i <= last; i++) {
                offset -= width;
                buffer.advances[i] = 0;
                buffer.offsetsX[i] = offset;
                if (i < last) {
                    offset += overlap;
                }
            }
            i--;
        }
        return end;
    }

    private static boolean isWordCategory(int category) {
        return switch (category) {
            case Character.UNASSIGNED, Character.PRIVATE_USE, Character.MODIFIER_LETTER, Character.OTHER_LETTER, Character.COMBINING_SPACING_MARK, Character.ENCLOSING_MARK, Character.NON_SPACING_MARK, Character.DECIMAL_DIGIT_NUMBER, Character.LETTER_NUMBER, Character.OTHER_NUMBER, Character.CURRENCY_SYMBOL, Character.MODIFIER_SYMBOL, Character.MATH_SYMBOL, Character.OTHER_SYMBOL -> true;
            default -> false;
        };
    }

}
