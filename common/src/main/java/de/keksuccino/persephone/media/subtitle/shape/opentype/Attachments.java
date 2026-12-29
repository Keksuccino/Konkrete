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

    static int mark(int distance) {
        return distance * 2;
    }

    static int cursive(int distance) {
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
    static int getHeight(GlyphBuffer buffer, int i) {
        int height = buffer.offsetsY[i];
        for (int remaining = MAX_CHAIN; remaining > 0 && buffer.attachments[i] != 0 && isCursive(buffer.attachments[i]); remaining--) {
            i += getDistance(buffer.attachments[i]);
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
        // The advances between both already moved the mark away from its letter
        if (rightToLeft) {
            for (int j = parent + 1; j <= i; j++) {
                buffer.offsetsX[i] += buffer.advances[j];
            }
        } else {
            for (int j = parent; j < i; j++) {
                buffer.offsetsX[i] -= buffer.advances[j];
            }
        }
    }

    private Attachments() {
    }

}
