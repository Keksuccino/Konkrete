package de.keksuccino.persephone.media.subtitle.shape.opentype;

import org.jetbrains.annotations.NotNull;

/**
 * Glyphs whose position depends on another glyph: marks on letters, and letters that are connected like in handwriting. {@link GlyphBuffer#attachments} has a value of {@link #mark(int)} or
 * {@link #cursive(int)} for each of them. Whoever stores one also has to set {@link GlyphBuffer#hasAttachments}, otherwise nothing happens with it.<br><br>
 *
 * The horizontal offsets of marks and the vertical ones of connected letters are relative to the other glyph until {@link #resolve(GlyphBuffer, boolean)} gets called, because that one can still move.
 * But marks take over the height of the other glyph when they get attached, and don't follow it anymore after that. Fonts are made for exactly this.
 */
public final class Attachments {

    /** Longer chains only exist in broken fonts. */
    private static final int MAX_CHAIN = 64;

    /**
     * The value for {@link GlyphBuffer#attachments} of a mark that sits on another glyph and follows it horizontally.
     *
     * @param distance The index of the other glyph minus the one of the mark. It's negative if the other glyph is in front of the mark in the buffer.
     */
    public static int mark(int distance) {
        return distance * 2;
    }

    /**
     * The value for {@link GlyphBuffer#attachments} of a letter that is connected to another one like in handwriting and follows it vertically.
     *
     * @param distance The index of the other letter minus the one of this letter. It's negative if the other letter is in front of this one in the buffer.
     */
    public static int cursive(int distance) {
        return distance * 2 + 1;
    }

    static boolean isCursive(int attachment) {
        return (attachment & 1) != 0;
    }

    static int getDistance(int attachment) {
        return attachment >> 1;
    }

    /**
     * The vertical offset that a glyph has right now, together with all glyphs that it's connected with.
     */
    public static int getHeight(@NotNull GlyphBuffer buffer, int i) {
        int height = buffer.offsetsY[i];
        for (int remaining = MAX_CHAIN; remaining > 0 && buffer.attachments[i] != 0 && isCursive(buffer.attachments[i]); remaining--) {
            i += getDistance(buffer.attachments[i]);
            if (i < 0 || i >= buffer.length) {
                break;
            }
            height += buffer.offsetsY[i];
        }
        return height;
    }

    /**
     * Makes all offsets relative to the normal place of their own glyph. Has to be called once, after everything that moves glyphs or changes their advances. All attachments are gone afterwards.
     *
     * @param rightToLeft If the glyphs in the buffer go from right to left. That's not always the direction of the text, see the docs of the package
     * {@link de.keksuccino.persephone.media.subtitle.shape shape}.
     */
    public static void resolve(@NotNull GlyphBuffer buffer, boolean rightToLeft) {
        if (buffer.hasAttachments) {
            for (int i = 0; i < buffer.length; i++) {
                resolve(buffer, i, rightToLeft, MAX_CHAIN);
            }
        }
    }

    private static void resolve(GlyphBuffer buffer, int i, boolean rightToLeft, int remaining) {
        int attachment = buffer.attachments[i];
        if (attachment == 0) {
            return;
        }
        buffer.attachments[i] = 0;
        int parent = i + getDistance(attachment);
        if (parent < 0 || parent >= buffer.length || remaining == 0) {
            return;
        }
        resolve(buffer, parent, rightToLeft, remaining - 1);
        if (isCursive(attachment)) {
            buffer.offsetsY[i] += buffer.offsetsY[parent];
            return;
        }
        buffer.offsetsX[i] += buffer.offsetsX[parent];
        // The advances between both already moved the mark away from its letter. Fonts of Apple can also attach to a letter behind the mark
        int first = Math.min(i, parent) + (rightToLeft ? 1 : 0);
        int end = Math.max(i, parent) + (rightToLeft ? 1 : 0);
        int sign = (rightToLeft == parent < i) ? 1 : -1;
        for (int j = first; j < end; j++) {
            buffer.offsetsX[i] += sign * buffer.advances[j];
        }
    }

    private Attachments() {
    }

}
