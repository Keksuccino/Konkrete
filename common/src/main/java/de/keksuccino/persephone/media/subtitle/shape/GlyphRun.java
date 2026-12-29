package de.keksuccino.persephone.media.subtitle.shape;

import java.util.Arrays;

/**
 * The positioned glyphs of a piece of text, from left to right, also for text that gets read from right to left. Gets reused, so its arrays only grow and are normally longer than {@link #length}.<br><br>
 *
 * All positions have the unit of {@link de.keksuccino.persephone.media.subtitle.font.OpenTypeFont#scale(int)}. There is no vertical advance, because vertical text is horizontal text that gets rotated later.
 */
public final class GlyphRun {

    /** Number of glyphs. */
    public int length;
    public int[] glyph = new int[64];
    /**
     * The character that the glyph belongs to, as an index of the array that got shaped. Characters that got combined all have the index of the first one of them, and characters without a glyph
     * don't appear at all. The indices never go down for text from left to right, and never up for text from right to left.
     */
    public int[] cluster = new int[64];
    /** Distance to the next glyph. */
    public int[] advanceX = new int[64];
    /** Moves only this glyph to the right. */
    public int[] offsetX = new int[64];
    /** Moves only this glyph up. */
    public int[] offsetY = new int[64];

    void ensureCapacity(int capacity) {
        if (capacity > this.glyph.length) {
            int size = Math.max(capacity, this.glyph.length * 2);
            this.glyph = Arrays.copyOf(this.glyph, size);
            this.cluster = Arrays.copyOf(this.cluster, size);
            this.advanceX = Arrays.copyOf(this.advanceX, size);
            this.offsetX = Arrays.copyOf(this.offsetX, size);
            this.offsetY = Arrays.copyOf(this.offsetY, size);
        }
    }

}
