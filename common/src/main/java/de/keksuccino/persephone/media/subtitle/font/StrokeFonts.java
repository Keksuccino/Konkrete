package de.keksuccino.persephone.media.subtitle.font;

import de.keksuccino.persephone.media.subtitle.font.hinting.GlyphFitter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;

/**
 * Finds the fonts whose Chinese characters are a pile of loose strokes until their instructions put them together. That's how some fonts for Taiwan and Japan from the 1990s saved space, for example DFKai-SB and MingLiU, which
 * came with Windows.<br><br>
 *
 * Nothing in a font tells that, and names don't help, because tools that cut down fonts change them. So this compares a few Chinese characters with and without their instructions. Normal instructions only fit the edges
 * to the pixels, so at a size of 256 pixels, they move points by a pixel or two. Here, strokes move and grow by many pixels. All other fonts never run instructions again after this check, and the ones without instructions or
 * Chinese characters don't even get checked.
 */
final class StrokeFonts {

    private static final int FIRST_CHARACTER = 0x4E00;
    private static final int LAST_CHARACTER = 0x9FFF;
    private static final int CHECKED_CHARACTERS = 16;
    /** From which part of the em square on a movement is more than fitting to pixels. That's 8 pixels here. */
    private static final double LARGE_MOVEMENT = 1.0D / 32.0D;

    private StrokeFonts() {
    }

    /**
     * Turns on the instructions of a font if it needs them.
     */
    static void prepare(@NotNull TrueTypeGlyphs glyphs, @NotNull CharacterMap characters, @NotNull FontDirectory directory, @NotNull FontMetrics metrics) throws IOException {
        if (directory.getLength(OpenTypeFont.FPGM) == 0) return;
        int[] checked = new int[CHECKED_CHARACTERS];
        int count = 0;
        for (int codepoint = FIRST_CHARACTER; codepoint <= LAST_CHARACTER && count < CHECKED_CHARACTERS; codepoint++) {
            int glyph = characters.find(codepoint);
            if (glyph != 0) checked[count++] = glyph;
        }
        if (count == 0) return;
        GlyphFitter fitter = createFitter(directory, metrics);
        if (fitter == null) return;
        useFitter(glyphs, fitter, metrics);
        int changed = 0;
        for (int i = 0; i < count; i++) {
            if (isChanged(glyphs, checked[i], metrics.unitsPerEm() * LARGE_MOVEMENT)) changed++;
        }
        // Very simple characters can look the same
        if (changed * 4 < count) glyphs.removeFitter();
    }

    private static void useFitter(@NotNull TrueTypeGlyphs glyphs, @NotNull GlyphFitter fitter, @NotNull FontMetrics metrics) {
        glyphs.setFitter(fitter, 65536.0D / metrics.getScale(), metrics.typoDescender() + metrics.verticalAdvance(), metrics.typoDescender());
    }

    @Nullable
    private static GlyphFitter createFitter(@NotNull FontDirectory directory, @NotNull FontMetrics metrics) throws IOException {
        FontTable maxp = directory.read(OpenTypeFont.MAXP);
        return GlyphFitter.create(maxp, directory.read(OpenTypeFont.CVT), directory.read(OpenTypeFont.FPGM), directory.read(OpenTypeFont.PREP), (int) metrics.getHintedScale(), metrics.getPixelsPerEm());
    }

    private static boolean isChanged(@NotNull TrueTypeGlyphs glyphs, int glyph, double distance) throws IOException {
        if (!glyphs.loadGlyph(glyph, false)) return false;
        GlyphPoints points = glyphs.getPoints();
        int count = points.count;
        double[] x = points.x.clone();
        double[] y = points.y.clone();
        if (!glyphs.loadGlyph(glyph, true)) return false;
        for (int i = 0; i < count; i++) {
            if (Math.abs(points.x[i] - x[i]) > distance || Math.abs(points.y[i] - y[i]) > distance) return true;
        }
        return false;
    }

}
