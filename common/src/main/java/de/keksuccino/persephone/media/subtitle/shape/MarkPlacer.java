package de.keksuccino.persephone.media.subtitle.shape;

import de.keksuccino.persephone.media.subtitle.font.OpenTypeFont;
import de.keksuccino.persephone.media.subtitle.shape.opentype.GlyphBuffer;
import de.keksuccino.persephone.media.subtitle.shape.unicode.CharacterData;
import java.util.BitSet;

/**
 * Puts marks above, below and next to letters if the font has no <code>GPOS</code> table for that. Uses the sizes of the glyphs, and the combining classes of the characters, which tell where a mark
 * belongs. Not thread-safe.<br><br>
 *
 * It works in two steps, and both have to be done: {@link #generalizeClasses(GlyphBuffer)} before the first substitution, and {@link #place(OpenTypeFont, BitSet, GlyphBuffer, boolean, boolean)} when
 * everything else has its position. Without the first one, the marks of Hebrew, Arabic, Thai and some other scripts end up in the wrong places.<br><br>
 *
 * The coordinates go up here, like in the font. A box has its upper edge as top, and height is negative.
 */
final class MarkPlacer {

    private static final int THAI = 0x0E00;
    private static final int THAI_VIRAMA = 0x0E3A;
    /** The distance between a letter and its marks is this part of the em. */
    private static final int GAP_DIVISOR = 16;

    private final int[] bounds = new int[4];
    private OpenTypeFont font;
    private BitSet uprightGlyphs;
    private GlyphBuffer buffer;
    /**
     * The box that the next mark goes next to: the letter, or one part of a ligature, together with the marks of the same combining class that it already has. For every other class, it starts again
     * with only the letter.
     */
    private int boxLeft;
    private int boxTop;
    private int boxWidth;
    private int boxHeight;
    private int markLeft;
    private int markTop;
    private int markWidth;
    private int markHeight;

    /**
     * Replaces the combining classes that belong to a single script with general ones, which tell the place of the mark. Has to be called after {@link GlyphMapper}, which sorts the marks by their old
     * classes, and before the first substitution, because the characters aren't known anymore after that.
     */
    static void generalizeClasses(GlyphBuffer buffer) {
        for (int i = 0; i < buffer.length; i++) {
            if (buffer.getCategory(i) == Character.NON_SPACING_MARK) {
                buffer.setCombiningClass(i, getGeneralClass(buffer.codepoints[i], buffer.getCombiningClass(i)));
            }
        }
    }

    private static int getGeneralClass(int codepoint, int combiningClass) {
        if (combiningClass >= CharacterData.CLASS_ATTACHED_BELOW_LEFT) {
            return combiningClass;
        }
        // Thai and Lao vowels and tones have no classes in Unicode
        if ((codepoint & ~0xFF) == THAI) {
            if (combiningClass == 0) {
                return switch (codepoint) {
                    case 0x0E31, 0x0E34, 0x0E35, 0x0E36, 0x0E37, 0x0E47, 0x0E4C, 0x0E4D, 0x0E4E -> CharacterData.CLASS_ABOVE_RIGHT;
                    case 0x0EB1, 0x0EB4, 0x0EB5, 0x0EB6, 0x0EB7, 0x0EBB, 0x0ECC, 0x0ECD -> CharacterData.CLASS_ABOVE;
                    case 0x0EBC -> CharacterData.CLASS_BELOW;
                    default -> 0;
                };
            }
            if (codepoint == THAI_VIRAMA) {
                return CharacterData.CLASS_BELOW_RIGHT;
            }
        }
        // These are the changed classes of CharacterData.getCombiningClass
        return switch (combiningClass) {
            // Hebrew: the vowels below the letter and meteg, then rafe, the dot of shin, the dot of sin and holam, varika
            case 15, 16, 17, 18, 19, 20, 21, 22, 23, 24, 25 -> CharacterData.CLASS_BELOW;
            case 13 -> CharacterData.CLASS_ATTACHED_ABOVE;
            case 10 -> CharacterData.CLASS_ABOVE_RIGHT;
            case 11, 14 -> CharacterData.CLASS_ABOVE_LEFT;
            case 26 -> CharacterData.CLASS_ABOVE;
            // Arabic and Syriac: everything is above, except for kasratan and kasra
            case 27, 28, 29, 31, 32, 34, 35, 36 -> CharacterData.CLASS_ABOVE;
            case 30, 33 -> CharacterData.CLASS_BELOW;
            // Thai sara u and sara uu, and the tones
            case 3 -> CharacterData.CLASS_BELOW_RIGHT;
            case 107 -> CharacterData.CLASS_ABOVE_RIGHT;
            // Lao
            case 118 -> CharacterData.CLASS_BELOW;
            case 122 -> CharacterData.CLASS_ABOVE;
            // Tibetan
            case 129, 131 -> CharacterData.CLASS_BELOW;
            case 132 -> CharacterData.CLASS_ABOVE;
            default -> combiningClass;
        };
    }

    /**
     * Places all marks. Has to be the last step, because it needs the final advances and offsets of the letters. {@link #generalizeClasses(GlyphBuffer)} must have been called for the same text.
     *
     * @param uprightGlyphs See {@link TextShaper#getAdvance(OpenTypeFont, BitSet, int)}.
     * @param backwards If the glyphs in the buffer go from right to left.
     * @param rightToLeft If the text does. That's the direction in which the parts of a ligature are next to each other.
     */
    void place(OpenTypeFont font, BitSet uprightGlyphs, GlyphBuffer buffer, boolean backwards, boolean rightToLeft) {
        this.font = font;
        this.uprightGlyphs = uprightGlyphs;
        this.buffer = buffer;
        for (int i = 0; i < buffer.length; i++) {
            if (buffer.isMarkCharacter(i)) {
                continue;
            }
            int end = i + 1;
            while (end < buffer.length && (buffer.isMarkCharacter(end) || buffer.isIgnorable(end))) {
                end++;
            }
            if (end - i > 1) {
                this.placeAround(i, end, backwards, rightToLeft);
            }
            i = end - 1;
        }
    }

    private void placeAround(int base, int end, boolean backwards, boolean rightToLeft) {
        GlyphBuffer buffer = this.buffer;
        if (buffer.glyphs[base] == GlyphBuffer.DELETED_GLYPH) {
            for (int i = base + 1; i < end; i++) {
                if (buffer.getCategory(i) == Character.NON_SPACING_MARK) {
                    buffer.advances[i] = 0;
                }
            }
            return;
        }
        this.readBounds(buffer.glyphs[base]);
        int top = this.font.scale(this.bounds[3]);
        int height = this.font.scale(this.bounds[1]) - top;
        top += buffer.offsetsY[base];
        // The advance is a better measure than the shape, because marks look right in the middle of it, and it also exists for letters without a shape
        int width = TextShaper.getAdvance(this.font, this.uprightGlyphs, buffer.glyphs[base]);
        int componentCount = buffer.getComponentCount(base);
        int ligature = buffer.getLigatureId(base);
        int lastComponent = -1;
        int lastClass = 255;
        int left = 0;
        int partWidth = width;
        int offsetX = buffer.offsetsX[base] - (backwards ? 0 : buffer.advances[base]);
        for (int i = base + 1; i < end; i++) {
            int combiningClass = buffer.getCombiningClass(i);
            if (combiningClass == 0) {
                offsetX += backwards ? buffer.advances[i] : -buffer.advances[i];
                continue;
            }
            if (componentCount > 1) {
                // Marks on ligatures go to the part that they belong to, as if all parts had the same width
                int component = buffer.getLigatureComponent(i) - 1;
                if (ligature == 0 || ligature != buffer.getLigatureId(i) || component < 0 || component >= componentCount) {
                    component = componentCount - 1;
                }
                if (component != lastComponent) {
                    lastComponent = component;
                    lastClass = 255;
                    left = (rightToLeft ? componentCount - 1 - component : component) * width / componentCount;
                    partWidth = width / componentCount;
                }
            }
            if (combiningClass != lastClass) {
                lastClass = combiningClass;
                this.boxLeft = left;
                this.boxTop = top;
                this.boxWidth = partWidth;
                this.boxHeight = height;
            }
            this.placeMark(i, combiningClass, backwards);
            buffer.advances[i] = 0;
            buffer.offsetsX[i] += offsetX;
        }
    }

    /**
     * Places a mark next to the current box, and makes the box larger, so that the next mark at the same side has its place behind this one.
     */
    private void placeMark(int i, int combiningClass, boolean backwards) {
        if (this.buffer.glyphs[i] == GlyphBuffer.DELETED_GLYPH) {
            return;
        }
        this.readBounds(this.buffer.glyphs[i]);
        this.markLeft = this.font.scale(this.bounds[0]);
        this.markTop = this.font.scale(this.bounds[3]);
        this.markWidth = this.font.scale(this.bounds[2]) - this.markLeft;
        this.markHeight = this.font.scale(this.bounds[1]) - this.markTop;
        this.buffer.offsetsX[i] = this.getX(combiningClass, backwards);
        this.buffer.offsetsY[i] = this.getY(combiningClass);
    }

    private void readBounds(int glyph) {
        if (!this.font.getBounds(glyph, this.bounds)) {
            this.bounds[0] = this.bounds[1] = this.bounds[2] = this.bounds[3] = 0;
        }
    }

    private int getX(int combiningClass, boolean backwards) {
        return switch (combiningClass) {
            // These connect two letters, so they are in the middle between them
            case CharacterData.CLASS_DOUBLE_BELOW, CharacterData.CLASS_DOUBLE_ABOVE -> this.boxLeft + (backwards ? 0 : this.boxWidth) - this.markWidth / 2 - this.markLeft;
            case CharacterData.CLASS_ATTACHED_BELOW_LEFT, CharacterData.CLASS_BELOW_LEFT, CharacterData.CLASS_ABOVE_LEFT -> this.boxLeft - this.markLeft;
            case CharacterData.CLASS_ATTACHED_ABOVE_RIGHT, CharacterData.CLASS_BELOW_RIGHT, CharacterData.CLASS_ABOVE_RIGHT -> this.boxLeft + this.boxWidth - this.markWidth - this.markLeft;
            default -> this.boxLeft + (this.boxWidth - this.markWidth) / 2 - this.markLeft;
        };
    }

    private int getY(int combiningClass) {
        int gap = this.font.scale(this.font.getUnitsPerEm()) / GAP_DIVISOR;
        switch (combiningClass) {
            case CharacterData.CLASS_DOUBLE_BELOW, CharacterData.CLASS_BELOW_LEFT, CharacterData.CLASS_BELOW, CharacterData.CLASS_BELOW_RIGHT, CharacterData.CLASS_ATTACHED_BELOW_LEFT, CharacterData.CLASS_ATTACHED_BELOW -> {
                if (combiningClass != CharacterData.CLASS_ATTACHED_BELOW_LEFT && combiningClass != CharacterData.CLASS_ATTACHED_BELOW) {
                    this.boxHeight -= gap;
                }
                int y = this.boxTop + this.boxHeight - this.markTop;
                if (y > 0) {
                    // Marks below never move up
                    this.boxHeight -= y;
                    y = 0;
                }
                this.boxHeight += this.markHeight;
                return y;
            }
            case CharacterData.CLASS_DOUBLE_ABOVE, CharacterData.CLASS_ABOVE_LEFT, CharacterData.CLASS_ABOVE, CharacterData.CLASS_ABOVE_RIGHT, CharacterData.CLASS_ATTACHED_ABOVE, CharacterData.CLASS_ATTACHED_ABOVE_RIGHT -> {
                if (combiningClass != CharacterData.CLASS_ATTACHED_ABOVE && combiningClass != CharacterData.CLASS_ATTACHED_ABOVE_RIGHT) {
                    this.boxTop += gap;
                    this.boxHeight -= gap;
                }
                int y = this.boxTop - (this.markTop + this.markHeight);
                if (y <= 0) {
                    // Fonts often draw marks at the right place for capital letters, so they only move down half of the way
                    int correction = -y / 2;
                    this.boxTop += correction;
                    this.boxHeight -= correction;
                    y += correction;
                }
                this.boxTop -= this.markHeight;
                this.boxHeight += this.markHeight;
                return y;
            }
            default -> {
                return 0;
            }
        }
    }

}
