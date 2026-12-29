package de.keksuccino.persephone.rendering.font;

import it.unimi.dsi.fastutil.HashCommon;
import net.minecraft.client.gui.TextAlignment;
import net.minecraft.util.ARGB;
import org.jetbrains.annotations.NotNull;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

/**
 * Turns laid out text and icons into textured rectangles, grouped by the texture they need.
 *
 * <p>Without rotation, every glyph gets moved to the closest pixel (or quarter of a pixel horizontally), so every pixel of its texture is exactly one pixel of the screen. That's what keeps text sharp at every GUI scale.
 * Rotated text, and text that is extremely big, uses smoothly scaled textures instead.</p>
 *
 * <p>Gets reused for everything that gets drawn.</p>
 */
final class TextMesh {

    static final int FLOATS_PER_QUAD = 8;

    private static final int MAX_RASTER_SIZE = 256;
    private static final int SUBPIXELS = 4;
    private static final int OUTLINE_STEPS = 4;
    private static final float TRANSFORM_TOLERANCE = 1.0E-4F;
    /** Exactly one pixel for text with the size of Minecraft's font. */
    private static final float TEXT_SHADOW_OFFSET = 0.1F;
    /** One GUI unit for an icon with the size of an item. */
    private static final float ICON_SHADOW_OFFSET = 1.0F / 16.0F;

    private static final int SHADOW_PASS = 0;
    private static final int OUTLINE_PASS = 1;
    private static final int MAIN_PASS = 2;

    private final Random random;
    /** In the order they get drawn in. Batches after {@link #batchCount} are only there to get reused. */
    private final List<Batch> batches = new ArrayList<>();
    private int batchCount;

    private MeshParameters parameters = new MeshParameters();
    private long nowNanos;
    /** The same for all passes, so obfuscated text has the same characters as its shadow. */
    private int obfuscationSeed;
    /** If the pose only moves and scales the text. */
    private boolean aligned;
    /** How many pixels of the screen one unit of the text covers. */
    private float pixelScale;

    // The font of the glyphs that get added right now
    private SmoothFont currentFont;
    private FontFamily currentFamily;

    TextMesh(@NotNull Random random) {
        this.random = random;
    }

    /**
     * Removes everything that got added before.
     */
    void begin(@NotNull MeshParameters parameters, long nowNanos) {
        this.parameters = parameters;
        this.nowNanos = nowNanos;
        this.batchCount = 0;
        this.currentFont = null;
        this.currentFamily = null;
        boolean rotated = (Math.abs(parameters.m01) >= TRANSFORM_TOLERANCE) || (Math.abs(parameters.m10) >= TRANSFORM_TOLERANCE);
        boolean uniform = Math.abs(parameters.m00 - parameters.m11) <= (TRANSFORM_TOLERANCE * Math.max(1.0F, Math.abs(parameters.m00)));
        this.aligned = !rotated && uniform && (parameters.m00 > 0.0F);
        float poseScale = (float)Math.sqrt(Math.abs((parameters.m00 * parameters.m11) - (parameters.m01 * parameters.m10)));
        this.pixelScale = parameters.guiScale * ((Float.isFinite(poseScale) && (poseScale > 0.0F)) ? poseScale : 1.0F);
    }

    // ---------------------------------------- Text ----------------------------------------

    /**
     * @param font the font of the text itself, which defines how thick its lines are
     */
    void addText(@NotNull GlyphLayout layout, @NotNull SmoothFont font) {
        MeshParameters parameters = this.parameters;
        this.obfuscationSeed = this.random.nextInt();
        if (parameters.shadow || (layout.glyphShadowColors != null) || hasShadowColor(layout)) this.addPass(layout, font, SHADOW_PASS);
        if (parameters.outlineWidth > 0.0F) this.addPass(layout, font, OUTLINE_PASS);
        this.addPass(layout, font, MAIN_PASS);
    }

    private static boolean hasShadowColor(@NotNull GlyphLayout layout) {
        for (GlyphLayout.Decoration decoration : layout.decorations) {
            if (decoration.shadowColor() != 0) return true;
        }
        return false;
    }

    private void addPass(@NotNull GlyphLayout layout, @NotNull SmoothFont font, int pass) {
        this.addGlyphs(layout, font.metrics(), pass);
        if (layout.decorations.length > 0) this.addDecorations(layout, font, pass);
    }

    private void addGlyphs(@NotNull GlyphLayout layout, @NotNull FontMetrics metrics, int pass) {
        MeshParameters parameters = this.parameters;
        float pixelSize = parameters.size * this.pixelScale;
        int rasterSize = roundRasterSize(pixelSize);
        boolean aligned = this.aligned && (pixelSize <= MAX_RASTER_SIZE);
        // How many units of the text one pixel of the textures covers
        float unitsPerPixel = aligned ? (1.0F / (parameters.guiScale * parameters.m00)) : (parameters.size / rasterSize);
        int outline = (pass == OUTLINE_PASS) ? Math.clamp(Math.round((parameters.outlineWidth / unitsPerPixel) * OUTLINE_STEPS), 1, GlyphAtlas.MAX_OUTLINE) : 0;
        float shadowOffset = (pass == SHADOW_PASS) ? (parameters.size * TEXT_SHADOW_OFFSET) : 0.0F;
        for (int i = 0; i < layout.glyphCount; i++) {
            int line = layout.glyphLines[i];
            if (line < parameters.firstLine) continue;
            if (line > parameters.lastLine) break;
            boolean colored = (layout.glyphFlags[i] & GlyphLayout.COLORED) != 0;
            // Emojis are pictures in the atlas, so they have no shape an outline could follow
            if (colored && (pass == OUTLINE_PASS)) continue;
            int color = this.getColor(layout.glyphStyles[i], (layout.glyphShadowColors != null) ? layout.glyphShadowColors[i] : 0, colored, layout, pass);
            if ((color >>> 24) == 0) continue;
            int font = layout.glyphFonts[i];
            if (layout.fonts[font] != this.currentFont) {
                this.currentFont = layout.fonts[font];
                this.currentFamily = this.currentFont.family();
            }
            FontFamily family = this.currentFamily;
            int face = layout.glyphFaces[i] & 0xFF;
            LoadedFace loadedFace = (family != null) ? family.face(face) : null;
            if (loadedFace == null) continue;
            int variant = layout.glyphVariants[i];
            int glyphId = layout.glyphs[i];
            float x = this.getLineX(layout, line) + (layout.glyphX[i] * parameters.size) + shadowOffset;
            if ((layout.glyphFlags[i] & GlyphLayout.OBFUSCATED) != 0) {
                float letterScale = family.letterScale(face);
                ObfuscationGlyphs.Glyph replacement = loadedFace.obfuscationGlyphs(variant).pick(glyphId, layout.glyphAdvances[i] / letterScale, HashCommon.mix(this.obfuscationSeed + i));
                glyphId = replacement.id();
                x += (layout.glyphAdvances[i] - (replacement.width() * letterScale)) * parameters.size / 2.0F;
            }
            float baseline = this.getBaseline(line) + (layout.fontOffsets[font] * parameters.size) + shadowOffset;
            float glyphY = (layout.glyphY != null) ? (layout.glyphY[i] * parameters.size) : 0.0F;
            float pixelX = 0.0F;
            int subpixel = 0;
            if (aligned) {
                pixelX = this.toPixelX(x);
                if (colored) {
                    pixelX = Math.round(pixelX);
                } else {
                    int steps = Math.round(pixelX * SUBPIXELS);
                    pixelX = Math.floorDiv(steps, SUBPIXELS);
                    subpixel = Math.floorMod(steps, SUBPIXELS);
                }
            }
            long key = GlyphAtlas.key(face, glyphId, variant, rasterSize, subpixel, outline);
            GlyphAtlas.Glyph glyph = family.atlas().find(key);
            if (glyph == null) {
                // Emojis get centered on the upper case letters of the text, no matter which font they come from
                GlyphRasterizer.GlyphBitmap bitmap = colored
                        ? GlyphRasterizer.rasterizeColored(loadedFace, glyphId, rasterSize * family.emojiScale(), metrics.capHeight(rasterSize) / 2.0F)
                        : GlyphRasterizer.rasterizeText(loadedFace.rasterFont(variant, rasterSize * family.letterScale(face)), glyphId, subpixel / (float)SUBPIXELS, outline / (float)OUTLINE_STEPS);
                glyph = family.atlas().add(key, bitmap, this.nowNanos);
            }
            if (glyph.page() == null) continue;
            if (aligned) {
                // The letters stand on the closest pixel to the baseline, so marks need their exact distance to that instead of the one to the baseline. Otherwise, they would jump up and down between lines.
                int pixelY = Math.round(this.toPixelY(baseline)) + Math.round(glyphY / unitsPerPixel);
                this.addPixelQuad(glyph, pixelX + glyph.left(), pixelY + glyph.top(), color, pass);
            } else {
                this.addScaledQuad(glyph, x + (glyph.left() * unitsPerPixel), baseline + glyphY + (glyph.top() * unitsPerPixel), unitsPerPixel, color, pass);
            }
        }
    }

    private void addDecorations(@NotNull GlyphLayout layout, @NotNull SmoothFont font, int pass) {
        FontFamily family = font.family();
        if (family == null) return;
        MeshParameters parameters = this.parameters;
        FontMetrics metrics = family.metrics();
        float shadowOffset = (pass == SHADOW_PASS) ? (parameters.size * TEXT_SHADOW_OFFSET) : 0.0F;
        float outline = (pass == OUTLINE_PASS) ? parameters.outlineWidth : 0.0F;
        // The page of the glyphs also contains the white pixels for lines, so this doesn't need another texture most of the time
        GlyphAtlas.Page page = (this.batchCount > 0) ? this.batches.get(this.batchCount - 1).page : family.atlas().anyPage(this.nowNanos);
        for (GlyphLayout.Decoration decoration : layout.decorations) {
            if ((decoration.line() < parameters.firstLine) || (decoration.line() > parameters.lastLine)) continue;
            int color = this.getColor(decoration.style(), decoration.shadowColor(), false, layout, pass);
            if ((color >>> 24) == 0) continue;
            float lineX = this.getLineX(layout, decoration.line()) + shadowOffset;
            float x0 = lineX + (decoration.start() * parameters.size);
            float x1 = lineX + (decoration.end() * parameters.size);
            float baseline = this.getBaseline(decoration.line()) + shadowOffset;
            float offset = decoration.underline() ? metrics.underlineOffset(parameters.size) : metrics.strikethroughOffset(parameters.size);
            float y0 = baseline + offset;
            float y1 = y0 + (decoration.underline() ? metrics.underlineThickness(parameters.size) : metrics.strikethroughThickness(parameters.size));
            if (this.aligned) {
                // The letters stand on the closest pixel to the baseline, so the distance to it gets rounded instead of the position. The same goes for the thickness. Otherwise, both would be different in every line.
                float pixelsPerUnit = parameters.guiScale * parameters.m11;
                float pixelY = Math.round(this.toPixelY(baseline)) + Math.round(offset * pixelsPerUnit);
                float pixelHeight = Math.max(1.0F, Math.round((y1 - y0) * pixelsPerUnit));
                x0 = this.toLocalX(Math.round(this.toPixelX(x0)));
                x1 = this.toLocalX(Math.round(this.toPixelX(x1)));
                y0 = this.toLocalY(pixelY);
                y1 = this.toLocalY(pixelY + pixelHeight);
            }
            if (x1 <= x0) continue;
            page.markUsed(this.nowNanos);
            this.batch(page, pass).add(x0 - outline, y0 - outline, x1 + outline, y1 + outline, page.whiteUv(), page.whiteUv(), page.whiteUv(), page.whiteUv(), color);
        }
    }

    private int getColor(int style, int shadowColor, boolean colored, @NotNull GlyphLayout layout, int pass) {
        MeshParameters parameters = this.parameters;
        if (pass == OUTLINE_PASS) return parameters.outlineColor;
        // Emojis have their own colors, and only take the transparency of the text
        int color = colored ? (parameters.color | 0xFFFFFF) : TextContent.resolveColor(style, parameters.color, layout.dynamicColors);
        return (pass == SHADOW_PASS) ? TextContent.resolveShadowColor(style, color, shadowColor, parameters.shadow) : color;
    }

    private float getLineX(@NotNull GlyphLayout layout, int line) {
        return this.parameters.x + getAlignmentOffset(this.parameters.alignment, layout.lineWidths[line] * this.parameters.size);
    }

    private float getBaseline(int line) {
        return this.parameters.y + this.parameters.baseline + (line * this.parameters.lineHeight);
    }

    /**
     * Returns where a line starts, relative to the X position of the text.
     */
    static float getAlignmentOffset(@NotNull TextAlignment alignment, float lineWidth) {
        return switch (alignment) {
            case LEFT -> 0.0F;
            case CENTER -> -lineWidth / 2.0F;
            case RIGHT -> -lineWidth;
        };
    }

    // ---------------------------------------- Icons ----------------------------------------

    /**
     * Adds an icon that fills its area with its visible part, without changing its aspect ratio.
     *
     * <p>Without rotation, the longer side of the icon has a whole number of pixels and its top left corner is on the corner of a pixel, so its edges are sharp. It can be half a pixel away from the center for that.</p>
     */
    void addIcon(@NotNull FontFamily family, @NotNull IconGlyph icon) {
        MeshParameters parameters = this.parameters;
        float width = parameters.size;
        float height = parameters.lineHeight;
        float scale = Math.min(width / icon.width(), height / icon.height());
        if (!(scale > 0.0F) || !Float.isFinite(scale)) return;
        float longerSide = Math.max(icon.width(), icon.height());
        float pixelSize = longerSide * scale * this.pixelScale;
        int rasterSize = roundRasterSize(pixelSize);
        float pixelsPerEm = rasterSize / longerSide;
        long key = GlyphAtlas.iconKey(icon.face(), icon.glyph(), rasterSize);
        GlyphAtlas.Glyph glyph = family.atlas().find(key);
        if (glyph == null) glyph = family.atlas().add(key, GlyphRasterizer.rasterizeIcon(icon, pixelsPerEm), this.nowNanos);
        if (glyph.page() == null) return;
        boolean aligned = this.aligned && (pixelSize <= MAX_RASTER_SIZE);
        if (parameters.shadow) this.addIcon(icon, glyph, scale, pixelsPerEm, aligned, Math.min(width, height) * ICON_SHADOW_OFFSET, ARGB.scaleRGB(parameters.color, 0.25F), SHADOW_PASS);
        this.addIcon(icon, glyph, scale, pixelsPerEm, aligned, 0.0F, parameters.color, MAIN_PASS);
    }

    private void addIcon(@NotNull IconGlyph icon, @NotNull GlyphAtlas.Glyph glyph, float scale, float pixelsPerEm, boolean aligned, float offset, int color, int pass) {
        float centerX = this.parameters.x + (this.parameters.size / 2.0F) + offset;
        float centerY = this.parameters.y + (this.parameters.lineHeight / 2.0F) + offset;
        if (aligned) {
            float left = Math.round(this.toPixelX(centerX) - ((icon.width() * pixelsPerEm) / 2.0F));
            float top = Math.round(this.toPixelY(centerY) - ((icon.height() * pixelsPerEm) / 2.0F));
            this.addPixelQuad(glyph, left + glyph.left(), top + glyph.top(), color, pass);
        } else {
            float unitsPerPixel = scale / pixelsPerEm;
            float x = centerX - ((icon.width() * scale) / 2.0F) + (glyph.left() * unitsPerPixel);
            float y = centerY - ((icon.height() * scale) / 2.0F) + (glyph.top() * unitsPerPixel);
            this.addScaledQuad(glyph, x, y, unitsPerPixel, color, pass);
        }
    }

    // ---------------------------------------- Rectangles ----------------------------------------

    /**
     * Adds a glyph at an exact position on the screen.
     */
    private void addPixelQuad(@NotNull GlyphAtlas.Glyph glyph, float left, float top, int color, int pass) {
        this.addQuad(glyph, this.toLocalX(left), this.toLocalY(top), this.toLocalX(left + glyph.width()), this.toLocalY(top + glyph.height()), color, pass);
    }

    private void addScaledQuad(@NotNull GlyphAtlas.Glyph glyph, float x, float y, float unitsPerPixel, int color, int pass) {
        this.addQuad(glyph, x, y, x + (glyph.width() * unitsPerPixel), y + (glyph.height() * unitsPerPixel), color, pass);
    }

    private void addQuad(@NotNull GlyphAtlas.Glyph glyph, float x0, float y0, float x1, float y1, int color, int pass) {
        GlyphAtlas.Page page = glyph.page();
        if (page == null) return;
        page.markUsed(this.nowNanos);
        this.batch(page, pass).add(x0, y0, x1, y1, glyph.u0(), glyph.v0(), glyph.u1(), glyph.v1(), color);
    }

    private float toPixelX(float x) {
        return ((this.parameters.m00 * x) + this.parameters.m20) * this.parameters.guiScale;
    }

    private float toPixelY(float y) {
        return ((this.parameters.m11 * y) + this.parameters.m21) * this.parameters.guiScale;
    }

    private float toLocalX(float pixelX) {
        return ((pixelX / this.parameters.guiScale) - this.parameters.m20) / this.parameters.m00;
    }

    private float toLocalY(float pixelY) {
        return ((pixelY / this.parameters.guiScale) - this.parameters.m21) / this.parameters.m11;
    }

    /**
     * Rounds the size of text to the ones that glyphs get drawn at. Big sizes have bigger steps, so smooth zoom animations don't have to draw every glyph again in every frame.
     */
    static int roundRasterSize(float pixelSize) {
        if (!Float.isFinite(pixelSize) || (pixelSize <= 1.0F)) return 1;
        if (pixelSize >= MAX_RASTER_SIZE) return MAX_RASTER_SIZE;
        int step = (pixelSize <= 48.0F) ? 1 : ((pixelSize <= 96.0F) ? 2 : 4);
        return Math.clamp(Math.round(pixelSize / step) * step, 1, MAX_RASTER_SIZE);
    }

    // ---------------------------------------- Batches ----------------------------------------

    int batchCount() {
        return this.batchCount;
    }

    @NotNull
    Batch batch(int index) {
        return this.batches.get(index);
    }

    /**
     * Shadows must never cover the text of another texture, so every pass needs its own batches. If the whole text only uses one texture, a single batch is enough, because it draws everything in the order it got added in.
     */
    @NotNull
    private Batch batch(@NotNull GlyphAtlas.Page page, int pass) {
        if ((this.batchCount == 1) && (this.batches.getFirst().page == page)) {
            this.batches.getFirst().pass = pass;
            return this.batches.getFirst();
        }
        for (int i = this.batchCount - 1; (i >= 0) && (this.batches.get(i).pass == pass); i--) {
            if (this.batches.get(i).page == page) return this.batches.get(i);
        }
        if (this.batchCount == this.batches.size()) this.batches.add(new Batch());
        Batch batch = this.batches.get(this.batchCount++);
        batch.reset(page, pass);
        return batch;
    }

    /**
     * Rectangles that use the same page. Each of them has {@value #FLOATS_PER_QUAD} numbers (x0, y0, x1, y1, u0, v0, u1, v1) and an ARGB color. The coordinates are in units of the text, before the pose.
     */
    static final class Batch {

        private GlyphAtlas.Page page;
        private int pass;
        private float[] quads = new float[FLOATS_PER_QUAD * 32];
        private int[] colors = new int[32];
        private int quadCount;
        private float minX;
        private float minY;
        private float maxX;
        private float maxY;

        private void reset(@NotNull GlyphAtlas.Page page, int pass) {
            this.page = page;
            this.pass = pass;
            this.quadCount = 0;
            this.minX = Float.POSITIVE_INFINITY;
            this.minY = Float.POSITIVE_INFINITY;
            this.maxX = Float.NEGATIVE_INFINITY;
            this.maxY = Float.NEGATIVE_INFINITY;
        }

        private void add(float x0, float y0, float x1, float y1, float u0, float v0, float u1, float v1, int color) {
            if (this.quadCount == this.colors.length) {
                this.quads = Arrays.copyOf(this.quads, this.quads.length * 2);
                this.colors = Arrays.copyOf(this.colors, this.colors.length * 2);
            }
            int offset = this.quadCount * FLOATS_PER_QUAD;
            this.quads[offset] = x0;
            this.quads[offset + 1] = y0;
            this.quads[offset + 2] = x1;
            this.quads[offset + 3] = y1;
            this.quads[offset + 4] = u0;
            this.quads[offset + 5] = v0;
            this.quads[offset + 6] = u1;
            this.quads[offset + 7] = v1;
            this.colors[this.quadCount++] = color;
            this.minX = Math.min(this.minX, Math.min(x0, x1));
            this.minY = Math.min(this.minY, Math.min(y0, y1));
            this.maxX = Math.max(this.maxX, Math.max(x0, x1));
            this.maxY = Math.max(this.maxY, Math.max(y0, y1));
        }

        @NotNull
        GlyphAtlas.Page page() {
            return this.page;
        }

        @NotNull
        float[] copyQuads() {
            return Arrays.copyOf(this.quads, this.quadCount * FLOATS_PER_QUAD);
        }

        @NotNull
        int[] copyColors() {
            return Arrays.copyOf(this.colors, this.quadCount);
        }

        float minX() {
            return this.minX;
        }

        float minY() {
            return this.minY;
        }

        float maxX() {
            return this.maxX;
        }

        float maxY() {
            return this.maxY;
        }

    }

}
