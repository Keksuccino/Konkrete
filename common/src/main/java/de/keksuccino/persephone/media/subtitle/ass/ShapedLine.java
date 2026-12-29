package de.keksuccino.persephone.media.subtitle.ass;

import org.jetbrains.annotations.NotNull;
import java.util.Arrays;

/**
 * The characters of an event in the order of the text, with their glyphs. {@link LineShaper} makes it, {@link LineLayout} gives the glyphs a size and a position. Gets reused.
 */
final class ShapedLine {

    int[] characters = {};
    /** One for every character. */
    Glyph[] glyphs = {};
    int length;
    /** If a part of the text goes from right to left. Otherwise nothing has to be reordered and {@link #levels} isn't filled. */
    boolean rightToLeft;
    /** The direction of every character for {@link de.keksuccino.persephone.media.subtitle.shape.BidiText}. */
    byte[] levels = {};
    /** The level of the paragraph for its last character. Paragraphs are the parts of the text that got ordered on their own. */
    byte[] paragraphLevels = {};
    /** If the character is the last one of its paragraph. */
    boolean[] paragraphEnds = {};
    /** Glyphs for characters that have more than one. */
    private Glyph[] spares = {};
    private int usedSpares;

    /**
     * Starts with a new text.
     */
    void reset(int @NotNull [] characters) {
        this.characters = characters;
        this.length = characters.length;
        this.usedSpares = 0;
        this.rightToLeft = false;
        if (this.glyphs.length < this.length) {
            int old = this.glyphs.length;
            this.glyphs = Arrays.copyOf(this.glyphs, Math.max(this.length, old * 2));
            for (int i = old; i < this.glyphs.length; i++) this.glyphs[i] = new Glyph();
        }
    }

    void prepareLevels() {
        if (this.levels.length >= this.length) return;
        this.levels = new byte[this.length];
        this.paragraphLevels = new byte[this.length];
        this.paragraphEnds = new boolean[this.length];
    }

    /**
     * Gives a glyph for a character that already has one.
     */
    @NotNull
    Glyph addGlyph() {
        if (this.usedSpares == this.spares.length) {
            this.spares = Arrays.copyOf(this.spares, Math.max(8, this.usedSpares * 2));
            for (int i = this.usedSpares; i < this.spares.length; i++) this.spares[i] = new Glyph();
        }
        return this.spares[this.usedSpares++];
    }

}
