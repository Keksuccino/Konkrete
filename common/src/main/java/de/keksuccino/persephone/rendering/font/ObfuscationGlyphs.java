package de.keksuccino.persephone.rendering.font;

import org.jetbrains.annotations.NotNull;
import java.awt.Font;
import java.awt.font.GlyphVector;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * The glyphs that obfuscated text shows instead of its real ones. Every character gets replaced by one with a similar width, because in most fonts nearly no letters have exactly the same width, and the text would stay readable
 * if only those could replace each other. The layout of the text never changes. The other glyphs only get centered in the space of the original one.
 */
final class ObfuscationGlyphs {

    /** Files only use the ones they have, so the last lines are for the Chinese, Japanese and Korean files. Those characters are much wider than all other ones. */
    private static final String CHARACTERS = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789!?#$%&@+="
            + "一二三四五六七八九十上下中大小人口日月山川木水火土石田力目手足金"
            + "あいうえおかきくけこアイウエオカキクケコ"
            + "가나다라마바사아자차카타파하고노도로모보소오조초코토포호";
    /** How much wider or narrower than the original a glyph can be, compared to the text size. More would let letters run into each other. */
    private static final float WIDTH_TOLERANCE = 0.1F;
    /** Some widths are so rare that only a few glyphs are similar enough. The next closest ones get used too then. */
    private static final int MIN_CHOICES = 4;
    /** Accents and other marks have no width of their own. They stay, because a letter in their place would stand on top of another one. */
    private static final float MIN_WIDTH = 0.1F;

    /** Sorted by their width. */
    private final Glyph[] glyphs;

    /**
     * @param font has to have the size {@link LoadedFace#LAYOUT_SIZE}
     */
    ObfuscationGlyphs(@NotNull Font font) {
        List<Glyph> glyphs = new ArrayList<>(CHARACTERS.length());
        for (int i = 0; i < CHARACTERS.length(); i++) {
            if (!font.canDisplay(CHARACTERS.charAt(i))) continue;
            GlyphVector vector = font.createGlyphVector(LoadedFace.RENDER_CONTEXT, CHARACTERS.substring(i, i + 1));
            int id = vector.getGlyphCode(0);
            if (id < LoadedFace.FIRST_INVISIBLE_GLYPH) glyphs.add(new Glyph(id, vector.getGlyphMetrics(0).getAdvanceX() / LoadedFace.LAYOUT_SIZE));
        }
        glyphs.sort(Comparator.comparingDouble(Glyph::width));
        this.glyphs = glyphs.toArray(Glyph[]::new);
    }

    /**
     * @param originalGlyph the ID of the real glyph
     * @param width the space the glyph has in the text, compared to the text size
     * @param randomNumber the same number always picks the same glyph
     */
    @NotNull
    Glyph pick(int originalGlyph, float width, int randomNumber) {
        if ((this.glyphs.length == 0) || (width < MIN_WIDTH)) return new Glyph(originalGlyph, width);
        int start = this.countNarrower(width - WIDTH_TOLERANCE);
        int end = this.countNarrower(width + WIDTH_TOLERANCE);
        int choices = Math.min(MIN_CHOICES, this.glyphs.length);
        while ((end - start) < choices) {
            boolean widerIsCloser = (start == 0) || ((end < this.glyphs.length) && ((this.glyphs[end].width - width) < (width - this.glyphs[start - 1].width)));
            if (widerIsCloser) {
                end++;
            } else {
                start--;
            }
        }
        return this.glyphs[start + Math.floorMod(randomNumber, end - start)];
    }

    private int countNarrower(float width) {
        int low = 0;
        int high = this.glyphs.length;
        while (low < high) {
            int middle = (low + high) >>> 1;
            if (this.glyphs[middle].width < width) {
                low = middle + 1;
            } else {
                high = middle;
            }
        }
        return low;
    }

    /**
     * @param width compared to the text size
     */
    record Glyph(int id, float width) {
    }

}
