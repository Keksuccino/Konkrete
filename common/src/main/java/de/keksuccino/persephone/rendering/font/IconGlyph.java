package de.keksuccino.persephone.rendering.font;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.awt.Shape;
import java.awt.geom.Rectangle2D;

/**
 * A glyph that gets drawn as icon. Icons fill their area with the visible part of the glyph, so its exact size matters instead of the size of the text.
 */
final class IconGlyph {

    private final int face;
    private final int glyph;
    private final Shape shape;
    private final float minX;
    private final float minY;
    private final float width;
    private final float height;
    /** Where the icon got rendered lately. */
    @Nullable
    MeshCache cache;

    private IconGlyph(int face, int glyph, @NotNull Shape shape, @NotNull Rectangle2D bounds) {
        this.face = face;
        this.glyph = glyph;
        this.shape = shape;
        this.minX = (float)bounds.getX() / LoadedFace.LAYOUT_SIZE;
        this.minY = (float)bounds.getY() / LoadedFace.LAYOUT_SIZE;
        this.width = (float)bounds.getWidth() / LoadedFace.LAYOUT_SIZE;
        this.height = (float)bounds.getHeight() / LoadedFace.LAYOUT_SIZE;
    }

    /**
     * @return NULL if the character is invisible
     */
    @Nullable
    static IconGlyph load(@NotNull LoadedFace loadedFace, int face, int codepoint) {
        int glyph = loadedFace.glyphOf(codepoint);
        Shape shape = loadedFace.layoutFont(FontVariant.PLAIN.ordinal()).createGlyphVector(LoadedFace.RENDER_CONTEXT, new int[]{glyph}).getGlyphOutline(0);
        Rectangle2D bounds = shape.getBounds2D();
        return ((bounds.getWidth() > 0.0D) && (bounds.getHeight() > 0.0D)) ? new IconGlyph(face, glyph, shape, bounds) : null;
    }

    int face() {
        return this.face;
    }

    int glyph() {
        return this.glyph;
    }

    /** The outline of the glyph at the size {@link LoadedFace#LAYOUT_SIZE}. */
    @NotNull
    Shape shape() {
        return this.shape;
    }

    /** The left edge of the visible part, compared to the text size and relative to the position on the baseline. */
    float minX() {
        return this.minX;
    }

    /** The top edge of the visible part, compared to the text size and relative to the baseline. */
    float minY() {
        return this.minY;
    }

    /** The width of the visible part, compared to the text size. */
    float width() {
        return this.width;
    }

    /** The height of the visible part, compared to the text size. */
    float height() {
        return this.height;
    }

}
