package de.keksuccino.persephone.media.subtitle.font;

import de.keksuccino.persephone.media.subtitle.raster.Outline;
import org.jetbrains.annotations.NotNull;
import java.io.IOException;

/**
 * The shapes of all glyphs of a font, in one of the formats for them. Only used by one thread at a time.
 */
interface GlyphShapes {

    /**
     * How many glyphs really are there. In broken fonts, other tables contain wrong numbers.
     */
    int getGlyphCount();

    /**
     * Adds the shape of a glyph to an outline, with Y going down.
     *
     * @return False if there is nothing to draw. Then nothing got added.
     */
    boolean getOutline(int glyph, @NotNull Outline target) throws IOException;

    /**
     * The box around a glyph with Y going up.
     *
     * @param target Gets the smallest X and Y, then the largest X and Y.
     * @return False if there is nothing to draw.
     */
    boolean getBounds(int glyph, int @NotNull [] target) throws IOException;

    /**
     * Which glyph has the advance for this one. Normally it's the same.
     */
    default int getAdvanceGlyph(int glyph) throws IOException {
        return glyph;
    }

}
