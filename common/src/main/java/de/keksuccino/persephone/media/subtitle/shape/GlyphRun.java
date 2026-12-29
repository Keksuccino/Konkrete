package de.keksuccino.persephone.media.subtitle.shape;

import de.keksuccino.persephone.media.subtitle.shape.opentype.GlyphBuffer;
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

    private void ensureCapacity(int capacity) {
        if (capacity > this.glyph.length) {
            int size = Math.max(capacity, this.glyph.length * 2);
            this.glyph = Arrays.copyOf(this.glyph, size);
            this.cluster = Arrays.copyOf(this.cluster, size);
            this.advanceX = Arrays.copyOf(this.advanceX, size);
            this.offsetX = Arrays.copyOf(this.offsetX, size);
            this.offsetY = Arrays.copyOf(this.offsetY, size);
        }
    }

    /**
     * Adds the finished glyphs of a buffer on the right.
     *
     * @param backwards If the glyphs in the buffer go from right to left.
     * @param spaceGlyph The glyph for invisible characters, or 0 if they have to disappear.
     */
    void append(GlyphBuffer buffer, boolean backwards, int spaceGlyph) {
        int start = this.length;
        int count = buffer.length;
        this.ensureCapacity(start + count);
        this.length += count;
        for (int i = 0; i < count; i++) {
            int source = backwards ? count - 1 - i : i;
            this.glyph[start + i] = buffer.glyphs[source];
            this.cluster[start + i] = buffer.clusters[source];
            this.advanceX[start + i] = buffer.advances[source];
            this.offsetX[start + i] = buffer.offsetsX[source];
            this.offsetY[start + i] = buffer.offsetsY[source];
        }
        if (buffer.hasIgnorables) {
            this.hideIgnorables(buffer, start, backwards, spaceGlyph);
        }
    }

    /**
     * Gives invisible characters the glyph of a space, but without a width. If the font has no space or removed the glyph, they disappear, and {@link #passClusterOn(int, int, int)} decides what
     * happens to their cluster.
     *
     * @param start The first glyph that came out of the buffer.
     */
    private void hideIgnorables(GlyphBuffer buffer, int start, boolean backwards, int spaceGlyph) {
        int end = start;
        for (int i = start; i < this.length; i++) {
            boolean ignorable = buffer.isIgnorable(backwards ? this.length - 1 - i : i - start);
            if (ignorable && (spaceGlyph == 0 || this.glyph[i] == GlyphBuffer.DELETED_GLYPH)) {
                this.passClusterOn(i, start, end);
                continue;
            }
            this.glyph[end] = ignorable ? spaceGlyph : this.glyph[i];
            this.cluster[end] = this.cluster[i];
            this.advanceX[end] = this.advanceX[i];
            this.offsetX[end] = this.offsetX[i];
            this.offsetY[end++] = this.offsetY[i];
        }
        this.length = end;
    }

    /**
     * Gives the cluster of a glyph that disappears to the glyph on its left, or to the one on its right if there is none. Nothing happens if another glyph has the same cluster.<br>
     * The neighbor only gets it if it's lower than its own one, because a cluster has the index of its first character. If it's higher, the index doesn't appear in the run anymore.
     *
     * @param removed The glyph that disappears.
     * @param end The end of the glyphs from start on that are in front of it and stay.
     */
    private void passClusterOn(int removed, int start, int end) {
        int cluster = this.cluster[removed];
        int next = removed + 1;
        if (next < this.length && this.cluster[next] == cluster) {
            return;
        }
        if (end > start) {
            int old = this.cluster[end - 1];
            for (int i = end - 1; i >= start && cluster < old && this.cluster[i] == old; i--) {
                this.cluster[i] = cluster;
            }
        } else if (next < this.length) {
            int old = this.cluster[next];
            for (int i = next; i < this.length && cluster < old && this.cluster[i] == old; i++) {
                this.cluster[i] = cluster;
            }
        }
    }

}
