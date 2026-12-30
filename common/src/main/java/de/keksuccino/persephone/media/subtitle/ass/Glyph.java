package de.keksuccino.persephone.media.subtitle.ass;

import de.keksuccino.persephone.media.subtitle.font.SelectedFont;
import de.keksuccino.persephone.media.subtitle.glyph.ShapeOutline;
import org.jetbrains.annotations.Nullable;

/**
 * A character of a line, or one of several glyphs that belong to the same character. All positions and sizes are 1/64 pixels, with Y going down.<br><br>
 *
 * {@link LineShaper} fills the first group of fields. They don't depend on the size of the text, so they stay the same while it gets animated. {@link LineLayout} fills the others.
 */
final class Glyph {

    /** The code point, {@code '\n'} for a line break. */
    int character;
    /** Index of its {@link TextRun}. */
    int run;
    /** Null for drawings. */
    @Nullable
    SelectedFont font;
    /** Number of the glyph in its font. */
    int id;
    /** If the character lies on its side, because the font is for vertical text. */
    boolean rotated;
    /** If the character has no glyph of its own, for example because it's a part of the ligature before it. */
    boolean unused;
    /** Distances at the fixed size of the shaper. */
    int shapedAdvance;
    int shapedOffsetX;
    int shapedOffsetY;
    /** The next glyph of the same character. Only the first one of them is in the list of the line, and only its fields for spaces, line breaks and segments count. */
    @Nullable
    Glyph next;

    /** Its outline is empty for spaces. */
    ShapeOutline shape;
    /** From units of the shape to 1/64 pixels. */
    double scaleX;
    double scaleY;
    /** Where the Y coordinate 0 of the shape is, in 1/64 pixels below the baseline. 0 for text. Drawings normally have it above the baseline, so it's negative for them. */
    double shapeY;
    /** Position in the text, relative to the left end of the baseline of the first line. While lines get broken, it's the one as if everything were a single line. */
    int x;
    int y;
    int advance;
    int offsetX;
    int offsetY;
    /** The advance of the whole character with all of its glyphs and the additional space after it. */
    int fullAdvance;
    /** The left and right edge of the shape, relative to the position. */
    int left;
    int right;
    /**
     * How much space it needs above and below the baseline, which decides about the height of the line. All glyphs of the same font and size have the same. For drawings, it's the height of the shape.
     */
    int ascent;
    int descent;
    /** If it doesn't get drawn and needs no space. */
    boolean hidden;
    /** If it's a space at the start or end of a line, which counts as if it weren't there. */
    boolean trimmed;
    /** If a new line starts with this character. */
    LineBreak lineBreak;
    /** If it has to get drawn separated from the character before. */
    boolean startsSegment;

    boolean isSpace() {
        return (this.character == ' ') || (this.character == '\n');
    }

    /**
     * How a line starts.
     */
    enum LineBreak {

        /** It doesn't. */
        NONE,
        /** The line before was too long. */
        SOFT,
        /** The script has a line break here. */
        HARD

    }

}
