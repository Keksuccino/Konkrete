package de.keksuccino.persephone.media.subtitle.shape.opentype;

import org.jetbrains.annotations.NotNull;

/**
 * Glyphs whose position depends on another glyph: marks on letters, and letters that are connected like in handwriting. See {@link GlyphBuffer#attachments}.<br><br>
 *
 * The horizontal offsets of marks and the vertical ones of connected letters are relative to the other glyph until all lookups are done, because that one can still move. But marks take over the height
 * of the other glyph when they get attached, and don't follow it anymore after that. Fonts are made for exactly this.
 */
public final class Attachments {

    /** Longer chains only exist in broken fonts. */
    private static final int MAX_CHAIN = 64;

    public static int mark(int distance) {
        return distance * 2;
    }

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
     * Makes all offsets relative to the normal place of their own glyph.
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
