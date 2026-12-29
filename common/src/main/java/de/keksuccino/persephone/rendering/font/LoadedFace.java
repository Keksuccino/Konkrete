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
import java.awt.font.GlyphVector;
import java.awt.font.TextAttribute;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.Map;

/**
 * A font file that got read and parsed. AWT reads the outlines of the glyphs and shapes the text, but it can't read colored glyphs, so {@link ColorGlyphReader} does that.
 */
final class LoadedFace {

    private static final Logger LOGGER = LogManager.getLogger();

    /** The size text gets shaped at. Everything grows linearly from there, because the layout uses exact metrics without hinting. */
    static final float LAYOUT_SIZE = 64.0F;
    private static final float RASTER_SIZE_STEPS = 16.0F;
    static final FontRenderContext RENDER_CONTEXT = new FontRenderContext(null, true, true);
    /** AWT returns glyphs from this ID on for invisible characters, like zero-width joiners. */
    static final int FIRST_INVISIBLE_GLYPH = 0xFFFE;

    private static final String OBFUSCATION_CHARACTERS = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";
    /** Widths get rounded to steps of this fraction of the text size, so characters with the same width find each other despite rounding errors. */
    private static final float OBFUSCATION_WIDTH_STEPS = 256.0F;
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
    @SuppressWarnings("unchecked")
    private final Int2ObjectOpenHashMap<int[]>[] obfuscationGlyphs = new Int2ObjectOpenHashMap[FontVariant.COUNT];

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
     * Picks a glyph that is as wide as the original one, so obfuscated text keeps its width.
     *
     * @param randomNumber the same number always picks the same glyph
     */
    int obfuscatedGlyph(int variant, int originalGlyph, float advance, int randomNumber) {
        Int2ObjectOpenHashMap<int[]> glyphsByWidth = this.obfuscationGlyphs[variant];
        if (glyphsByWidth == null) {
            glyphsByWidth = this.collectObfuscationGlyphs(variant);
            this.obfuscationGlyphs[variant] = glyphsByWidth;
        }
        int[] glyphs = glyphsByWidth.get(Math.round(advance * OBFUSCATION_WIDTH_STEPS));
        return (glyphs != null) ? glyphs[Math.floorMod(randomNumber, glyphs.length)] : originalGlyph;
    }

    @NotNull
    private Int2ObjectOpenHashMap<int[]> collectObfuscationGlyphs(int variant) {
        Int2ObjectOpenHashMap<int[]> result = new Int2ObjectOpenHashMap<>();
        for (int i = 0; i < OBFUSCATION_CHARACTERS.length(); i++) {
            GlyphVector vector = this.layoutFont(variant).createGlyphVector(RENDER_CONTEXT, OBFUSCATION_CHARACTERS.substring(i, i + 1));
            int glyph = vector.getGlyphCode(0);
            if ((glyph == this.font.getMissingGlyphCode()) || (glyph >= FIRST_INVISIBLE_GLYPH)) continue;
            int width = Math.round((vector.getGlyphMetrics(0).getAdvanceX() / LAYOUT_SIZE) * OBFUSCATION_WIDTH_STEPS);
            int[] glyphs = result.get(width);
            glyphs = (glyphs == null) ? new int[1] : Arrays.copyOf(glyphs, glyphs.length + 1);
            glyphs[glyphs.length - 1] = glyph;
            result.put(width, glyphs);
        }
        return result;
    }

}
