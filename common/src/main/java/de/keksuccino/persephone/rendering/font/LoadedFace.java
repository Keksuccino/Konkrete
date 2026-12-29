package de.keksuccino.persephone.rendering.font;

import de.keksuccino.persephone.file.woff2.Woff2Reader;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.awt.Font;
import java.awt.FontFormatException;
import java.awt.Shape;
import java.awt.font.FontRenderContext;
import java.awt.font.TextAttribute;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Map;

/**
 * A font file that got read and parsed. AWT reads the outlines of the glyphs and shapes the text, but it can't read colored glyphs, so {@link ColorGlyphReader} does that.
 */
final class LoadedFace {

    /** The size text gets shaped at. Everything grows linearly from there, because the layout uses exact metrics without hinting. */
    static final float LAYOUT_SIZE = 64.0F;
    /** How far AWT moves the parts of italic glyphs to the right for every unit they are above the baseline, if the file isn't italic itself. */
    static final float ITALIC_SLANT = 0.2126F;
    private static final float RASTER_SIZE_STEPS = 16.0F;
    static final FontRenderContext RENDER_CONTEXT = new FontRenderContext(null, true, true);
    /** AWT returns glyphs from this ID on for invisible characters, like zero-width joiners. */
    static final int FIRST_INVISIBLE_GLYPH = 0xFFFE;

    private final Font font;
    /** NULL if the font has no colored glyphs. Only fonts with them keep a part of their file. */
    @Nullable
    private final ColorGlyphCache colorGlyphs;
    private final Font[] layoutFonts = new Font[FontVariant.COUNT];
    private final Int2ObjectOpenHashMap<Font> rasterFonts = new Int2ObjectOpenHashMap<>();
    private final ObfuscationGlyphs[] obfuscationGlyphs = new ObfuscationGlyphs[FontVariant.COUNT];

    private LoadedFace(@NotNull Font font, @Nullable ColorGlyphReader colorGlyphs) {
        this.font = font;
        this.colorGlyphs = (colorGlyphs != null) ? new ColorGlyphCache(colorGlyphs) : null;
    }

    /**
     * Reads a TTF, OTF or WOFF2 file. Works in every thread, but the result has to stay in one thread.
     */
    @NotNull
    static LoadedFace read(@NotNull InputStream in) throws IOException {
        byte[] file = Woff2Reader.readFont(in);
        Font font;
        try {
            // Also is the right type for OTF files, no matter which kind of outlines they have
            font = Font.createFont(Font.TRUETYPE_FONT, new ByteArrayInputStream(file));
        } catch (FontFormatException ex) {
            throw new IOException("The file is no font that can get read", ex);
        }
        OpenTypeTables tables = OpenTypeTables.parse(file);
        ColorGlyphReader colorGlyphs = null;
        if (tables != null) {
            Font outlineFont = font.deriveFont((float)tables.unitsPerEm());
            colorGlyphs = ColorGlyphReader.create(tables, glyph -> outline(outlineFont, glyph));
        }
        LoadedFace face = new LoadedFace(font, colorGlyphs);
        // AWT only reads most of the file when it shapes the first text, which would freeze the game if it happened later
        face.layoutFont(FontVariant.PLAIN.ordinal()).layoutGlyphVector(RENDER_CONTEXT, new char[]{'A'}, 0, 1, Font.LAYOUT_LEFT_TO_RIGHT).getGlyphPosition(1);
        return face;
    }

    @NotNull
    Font font() {
        return this.font;
    }

    boolean canDisplay(int codepoint) {
        return this.font.canDisplay(codepoint);
    }

    /**
     * For shaping text, with the size {@link #LAYOUT_SIZE} and kerning.
     */
    @NotNull
    Font layoutFont(int variant) {
        Font font = this.layoutFonts[variant];
        if (font == null) {
            font = this.font.deriveFont(FontVariant.awtStyle(variant), LAYOUT_SIZE).deriveFont(Map.of(TextAttribute.KERNING, TextAttribute.KERNING_ON));
            this.layoutFonts[variant] = font;
        }
        return font;
    }

    /**
     * For drawing glyphs with this size in pixels, rounded to a sixteenth of a pixel.
     */
    @NotNull
    Font rasterFont(int variant, float pixelSize) {
        int steps = Math.max(1, Math.round(pixelSize * RASTER_SIZE_STEPS));
        int key = (steps << 2) | variant;
        Font font = this.rasterFonts.get(key);
        if (font == null) {
            font = this.font.deriveFont(FontVariant.awtStyle(variant), steps / RASTER_SIZE_STEPS);
            this.rasterFonts.put(key, font);
        }
        return font;
    }

    int glyphOf(int codepoint) {
        return this.layoutFont(FontVariant.PLAIN.ordinal()).createGlyphVector(RENDER_CONTEXT, Character.toChars(codepoint)).getGlyphCode(0);
    }

    @NotNull
    private static Shape outline(@NotNull Font font, int glyph) {
        return font.createGlyphVector(RENDER_CONTEXT, new int[]{glyph}).getGlyphOutline(0);
    }

    /**
     * If there is something to draw for a glyph. Fonts with colored glyphs often have no other ones, or only parts of the colored ones, so they can't draw everything they have a character for.
     */
    boolean isVisible(int glyph) {
        // The first glyph is the box for missing characters
        return (glyph != 0) && (this.isColorGlyph(glyph) || !outline(this.layoutFont(FontVariant.PLAIN.ordinal()), glyph).getBounds2D().isEmpty());
    }

    boolean hasColorGlyphs() {
        return this.colorGlyphs != null;
    }

    /**
     * If the font has embedded images. Many of these fonts have no outlines at all.
     */
    boolean hasImages() {
        return (this.colorGlyphs != null) && this.colorGlyphs.reader().hasImages();
    }

    boolean isColorGlyph(int glyph) {
        return (this.colorGlyphs != null) && this.colorGlyphs.reader().hasColorGlyph(glyph);
    }

    @Nullable
    ColorGlyphCache colorGlyphs() {
        return this.colorGlyphs;
    }

    /**
     * The width of a glyph compared to the text size. Only works for {@linkplain #hasImages() fonts with images}, which need it because AWT doesn't know the width of glyphs without outlines.
     */
    float tableAdvance(int glyph) {
        if (this.colorGlyphs == null) return 0.0F;
        OpenTypeTables tables = this.colorGlyphs.reader().tables();
        return (float)tables.advanceWidth(glyph) / (float)tables.unitsPerEm();
    }

    void cleanUp(long nowNanos) {
        if (this.colorGlyphs != null) this.colorGlyphs.cleanUp(nowNanos);
    }

    /**
     * The glyphs that can replace the ones of obfuscated text.
     */
    @NotNull
    ObfuscationGlyphs obfuscationGlyphs(int variant) {
        ObfuscationGlyphs glyphs = this.obfuscationGlyphs[variant];
        if (glyphs == null) {
            glyphs = new ObfuscationGlyphs(this.layoutFont(variant));
            this.obfuscationGlyphs[variant] = glyphs;
        }
        return glyphs;
    }

}
