package de.keksuccino.persephone.media.subtitle.vtt.layout;

import de.keksuccino.persephone.media.subtitle.font.SelectedFont;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Arrays;
import java.util.BitSet;

/**
 * A text with the fonts, the glyphs and the widths of all of its characters, before it gets split into lines. {@link ContentShaper} makes it. All sizes are pixels, and X goes in the direction of the line.<br><br>
 *
 * Several characters can share their glyphs, for example in a ligature or if there are marks on a letter. They are a <b>cluster</b>, which can't get split. Its first character has all of the glyphs and the complete width.
 */
final class ShapedText {

    final InlineContent content;
    final int length;
    /** NULL for objects and line breaks. */
    final SelectedFont[] fonts;
    /** If a character stands upright in vertical text. */
    final boolean[] upright;
    /** If a cluster starts with this character. */
    final boolean[] startsCluster;
    /** If a part of the text gets read from right to left. Otherwise, the levels aren't filled. */
    boolean rightToLeft;
    /** The first characters of all lines of the text whose first letter gets read from right to left. Only the line breaks in the text itself count here. */
    final BitSet rightToLeftParagraphs = new BitSet();
    /** The direction of every character for {@link de.keksuccino.persephone.media.subtitle.shape.BidiText}. */
    final byte[] levels;
    /** Where the glyphs of every character start, and how many there are. They are in the order on the screen from left to right. */
    final int[] glyphStarts;
    final int[] glyphCounts;
    /** The sum of the widths of all characters in front of each one, with one more at the end. */
    final double[] positions;

    int glyphCount;
    int[] glyphs;
    /** Distance to the next glyph. */
    double[] advances;
    /** Moves only this glyph, with Y going down. */
    double[] offsetsX;
    double[] offsetsY;

    ShapedText(@NotNull InlineContent content) {
        this.content = content;
        this.length = content.length;
        this.fonts = new SelectedFont[this.length];
        this.upright = new boolean[this.length];
        this.startsCluster = new boolean[this.length];
        this.levels = new byte[this.length];
        this.glyphStarts = new int[this.length];
        this.glyphCounts = new int[this.length];
        this.positions = new double[this.length + 1];
        int capacity = this.length + 8;
        this.glyphs = new int[capacity];
        this.advances = new double[capacity];
        this.offsetsX = new double[capacity];
        this.offsetsY = new double[capacity];
    }

    void addGlyph(int glyph, double advance, double offsetX, double offsetY) {
        if (this.glyphCount == this.glyphs.length) {
            int capacity = this.glyphCount * 2;
            this.glyphs = Arrays.copyOf(this.glyphs, capacity);
            this.advances = Arrays.copyOf(this.advances, capacity);
            this.offsetsX = Arrays.copyOf(this.offsetsX, capacity);
            this.offsetsY = Arrays.copyOf(this.offsetsY, capacity);
        }
        this.glyphs[this.glyphCount] = glyph;
        this.advances[this.glyphCount] = advance;
        this.offsetsX[this.glyphCount] = offsetX;
        this.offsetsY[this.glyphCount] = offsetY;
        this.glyphCount++;
    }

    double getWidth(int start, int end) {
        return this.positions[end] - this.positions[start];
    }

    @Nullable
    InlineObject getObject(int index) {
        return this.content.getObject(index);
    }

}
