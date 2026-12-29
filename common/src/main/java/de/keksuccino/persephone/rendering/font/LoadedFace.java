package de.keksuccino.persephone.rendering.font;

import it.unimi.dsi.fastutil.ints.Int2ObjectLinkedOpenHashMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import javax.imageio.ImageIO;
import java.awt.Font;
import java.awt.FontFormatException;
import java.awt.font.FontRenderContext;
import java.awt.font.TextAttribute;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Map;

/**
 * A font file that got read and parsed. AWT reads the outlines of the glyphs and shapes the text, but it can't read colored glyphs, so {@link ColorGlyphReader} does that.
 */
final class LoadedFace {

    private static final Logger LOGGER = LogManager.getLogger();

    /** The size text gets shaped at. Everything grows linearly from there, because the layout uses exact metrics without hinting. */
    static final float LAYOUT_SIZE = 64.0F;
    /** How far AWT moves the parts of italic glyphs to the right for every unit they are above the baseline, if the file isn't italic itself. */
    static final float ITALIC_SLANT = 0.2126F;
    private static final float RASTER_SIZE_STEPS = 16.0F;
    static final FontRenderContext RENDER_CONTEXT = new FontRenderContext(null, true, true);
    /** AWT returns glyphs from this ID on for invisible characters, like zero-width joiners. */
    static final int FIRST_INVISIBLE_GLYPH = 0xFFFE;

    /** Zooming draws the same emojis at a new size in nearly every frame, and decoding them takes much longer than scaling them. */
    private static final int MAX_DECODED_BITMAPS = 64;

    private final Font font;
    /** Only fonts with colored glyphs keep their tables, and with them the whole file. */
    @Nullable
    private final OpenTypeTables tables;
    @Nullable
    private final ColorGlyphReader colorGlyphs;
    private final boolean outlines;
    private final Font[] layoutFonts = new Font[FontVariant.COUNT];
    private final Int2ObjectOpenHashMap<Font> rasterFonts = new Int2ObjectOpenHashMap<>();
    private final Int2ObjectLinkedOpenHashMap<BufferedImage> decodedBitmaps = new Int2ObjectLinkedOpenHashMap<>();
    private final ObfuscationGlyphs[] obfuscationGlyphs = new ObfuscationGlyphs[FontVariant.COUNT];

    private LoadedFace(@NotNull Font font, @Nullable OpenTypeTables tables, @Nullable ColorGlyphReader colorGlyphs, boolean outlines) {
        this.font = font;
        this.tables = tables;
        this.colorGlyphs = colorGlyphs;
        this.outlines = outlines;
    }

    /**
     * Works in every thread, but the result has to stay in one thread.
     */
    @NotNull
    static LoadedFace read(@NotNull byte[] file) throws IOException {
        Font font;
        try {
            // Also is the right type for OTF files, no matter which kind of outlines they have
            font = Font.createFont(Font.TRUETYPE_FONT, new ByteArrayInputStream(file));
        } catch (FontFormatException ex) {
            throw new IOException("The file is no font that can get read", ex);
        }
        OpenTypeTables tables = OpenTypeTables.parse(file);
        ColorGlyphReader colorGlyphs = (tables != null) ? ColorGlyphReader.create(tables) : null;
        boolean outlines = (tables == null) || tables.has("glyf") || tables.has("CFF ") || tables.has("CFF2");
        LoadedFace face = new LoadedFace(font, (colorGlyphs != null) ? tables : null, colorGlyphs, outlines);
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

    /**
     * False if the font only consists of colored images.
     */
    boolean hasOutlines() {
        return this.outlines;
    }

    boolean hasColorGlyphs() {
        return this.colorGlyphs != null;
    }

    boolean isColorGlyph(int glyph) {
        return (this.colorGlyphs != null) && this.colorGlyphs.hasColorGlyph(glyph);
    }

    @Nullable
    ColorGlyphReader colorGlyphs() {
        return this.colorGlyphs;
    }

    @Nullable
    OpenTypeTables tables() {
        return this.tables;
    }

    /**
     * The width of a glyph compared to the text size. Only works for fonts with colored glyphs, which need it because AWT doesn't know the width of glyphs without outlines.
     */
    float tableAdvance(int glyph) {
        return (this.tables != null) ? ((float)this.tables.advanceWidth(glyph) / (float)this.tables.unitsPerEm()) : 0.0F;
    }

    /**
     * Returns the decoded image of a colored glyph.
     *
     * @return NULL if the image is broken
     */
    @Nullable
    BufferedImage decodeBitmap(int glyph, @NotNull ColorGlyphReader.EmbeddedBitmap bitmap) {
        // Fonts can have the same glyph in multiple sizes
        int key = (bitmap.ppem() << 16) | glyph;
        BufferedImage image = this.decodedBitmaps.getAndMoveToFirst(key);
        if (image != null) return image;
        try {
            image = ImageIO.read(new ByteArrayInputStream(bitmap.imageData()));
        } catch (IOException | RuntimeException ex) {
            LOGGER.warn("[PERSEPHONE] Failed to read the image of a colored character!", ex);
        }
        if (image == null) return null;
        if (this.decodedBitmaps.size() >= MAX_DECODED_BITMAPS) this.decodedBitmaps.removeLast();
        this.decodedBitmaps.putAndMoveToFirst(key, image);
        return image;
    }

    void clearDecodedBitmaps() {
        this.decodedBitmaps.clear();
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
