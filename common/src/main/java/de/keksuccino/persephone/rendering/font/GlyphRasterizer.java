package de.keksuccino.persephone.rendering.font;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;

/**
 * Draws single glyphs for the {@link GlyphAtlas}.
 *
 * <p>They get drawn at exactly the size they have on the screen, so every pixel of them covers one pixel of the screen. All of them have a transparent border of {@value #PADDING} pixel, so rotated text never
 * blends in the glyphs next to them.</p>
 */
final class GlyphRasterizer {

    static final int PADDING = 1;
    static final GlyphBitmap EMPTY = new GlyphBitmap(0, 0, 0, 0, null, null);
    /** Rounding errors that don't make an icon one pixel bigger. */
    private static final float INK_TOLERANCE = 1.0E-3F;

    private GlyphRasterizer() {
    }

    /**
     * @param subpixel how far the glyph is moved to the right, from 0 to 1 pixel
     * @param outline the thickness of the outline in pixels. The result also contains the inside of the glyph, which is hidden behind the normal glyph later. With 0, it is the normal glyph.
     */
    @NotNull
    static GlyphBitmap rasterizeText(@NotNull Font font, int glyph, float subpixel, float outline) {
        Shape shape = font.createGlyphVector(LoadedFace.RENDER_CONTEXT, new int[]{glyph}).getGlyphOutline(0, subpixel, 0.0F);
        Shape stroke = null;
        Rectangle bounds = shape.getBounds();
        if (bounds.isEmpty()) return EMPTY;
        if (outline > 0.0F) {
            // The stroke is centered on the edge, so only half of it is outside of the glyph
            stroke = new BasicStroke(outline * 2.0F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND).createStrokedShape(shape);
            bounds = bounds.union(stroke.getBounds());
        }
        return fill(shape, stroke, bounds.x - PADDING, bounds.y - PADDING, bounds.width + (PADDING * 2), bounds.height + (PADDING * 2));
    }

    /**
     * Draws a glyph as icon. The top left corner of its visible part is exactly on the corner of a pixel, which keeps its edges sharp. The position of the result is relative to that corner.
     *
     * @param pixelsPerEm doesn't have to be a whole number
     */
    @NotNull
    static GlyphBitmap rasterizeIcon(@NotNull IconGlyph icon, float pixelsPerEm) {
        int width = (int)Math.ceil((icon.width() * pixelsPerEm) - INK_TOLERANCE);
        int height = (int)Math.ceil((icon.height() * pixelsPerEm) - INK_TOLERANCE);
        if ((width <= 0) || (height <= 0)) return EMPTY;
        double scale = pixelsPerEm / LoadedFace.LAYOUT_SIZE;
        AffineTransform transform = AffineTransform.getTranslateInstance(-icon.minX() * pixelsPerEm, -icon.minY() * pixelsPerEm);
        transform.scale(scale, scale);
        return fill(transform.createTransformedShape(icon.shape()), null, -PADDING, -PADDING, width + (PADDING * 2), height + (PADDING * 2));
    }

    @NotNull
    private static GlyphBitmap fill(@NotNull Shape shape, @Nullable Shape stroke, int left, int top, int width, int height) {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = createGraphics(image);
        graphics.setColor(Color.WHITE);
        graphics.translate(-left, -top);
        graphics.fill(shape);
        if (stroke != null) graphics.fill(stroke);
        graphics.dispose();
        int[] pixels = getPixels(image);
        byte[] coverage = new byte[pixels.length];
        for (int i = 0; i < pixels.length; i++) {
            coverage[i] = (byte)(pixels[i] >>> 24);
        }
        return new GlyphBitmap(width, height, left, top, coverage, null);
    }

    /**
     * Draws a colored glyph, like an emoji. They don't fit to the letters next to them if they are on the same baseline, so they get centered on the upper case letters.
     *
     * @param pixelsPerEm the size of the glyph
     * @param centerAboveBaseline the distance from the baseline up to the center of the glyph, in pixels
     */
    @NotNull
    static GlyphBitmap rasterizeColored(@NotNull LoadedFace face, int glyph, float pixelsPerEm, float centerAboveBaseline) {
        ColorGlyphReader reader = face.colorGlyphs();
        if ((reader == null) || (pixelsPerEm <= 0.0F)) return EMPTY;
        int[] layers = reader.findLayers(glyph);
        if (layers != null) return rasterizeLayers(face, layers, pixelsPerEm, centerAboveBaseline);
        ColorGlyphReader.EmbeddedBitmap bitmap = reader.findBitmap(glyph, pixelsPerEm);
        BufferedImage image = (bitmap != null) ? face.decodeBitmap(glyph, bitmap) : null;
        if (image == null) return EMPTY;
        float scale = pixelsPerEm / (float)bitmap.ppem();
        int width = Math.max(1, Math.round(image.getWidth() * scale));
        int height = Math.max(1, Math.round(image.getHeight() * scale));
        int left = Math.round(bitmap.offsetX() * scale) - PADDING;
        int top = Math.round(-centerAboveBaseline - (height / 2.0F)) - PADDING;
        return addBorder(scaleImage(image, width, height), width, height, left, top);
    }

    @NotNull
    private static GlyphBitmap rasterizeLayers(@NotNull LoadedFace face, @NotNull int[] layers, float pixelsPerEm, float centerAboveBaseline) {
        Font font = face.rasterFont(FontVariant.PLAIN.ordinal(), Math.max(1, Math.round(pixelsPerEm)));
        Shape[] shapes = new Shape[layers.length / 2];
        Rectangle2D bounds = null;
        for (int i = 0; i < shapes.length; i++) {
            shapes[i] = font.createGlyphVector(LoadedFace.RENDER_CONTEXT, new int[]{layers[i * 2]}).getGlyphOutline(0);
            Rectangle2D layerBounds = shapes[i].getBounds2D();
            if (!layerBounds.isEmpty()) bounds = (bounds == null) ? layerBounds : bounds.createUnion(layerBounds);
        }
        if (bounds == null) return EMPTY;
        // Centers the whole line of the emoji font instead of the single glyph, so all of its glyphs are on the same baseline
        OpenTypeTables tables = face.tables();
        float ascent = (tables != null) ? (((float)tables.ascender() / tables.unitsPerEm()) * pixelsPerEm) : (pixelsPerEm * 0.8F);
        float descent = (tables != null) ? (((float)-tables.descender() / tables.unitsPerEm()) * pixelsPerEm) : (pixelsPerEm * 0.2F);
        int baseline = Math.round(ascent - centerAboveBaseline - ((ascent + descent) / 2.0F));
        int left = (int)Math.floor(bounds.getMinX());
        int top = (int)Math.floor(bounds.getMinY());
        int width = (int)Math.ceil(bounds.getMaxX()) - left;
        int height = (int)Math.ceil(bounds.getMaxY()) - top;
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = createGraphics(image);
        graphics.translate(-left, -top);
        for (int i = 0; i < shapes.length; i++) {
            graphics.setColor(new Color(layers[(i * 2) + 1], true));
            graphics.fill(shapes[i]);
        }
        graphics.dispose();
        return addBorder(getPixels(image), width, height, left - PADDING, top + baseline - PADDING);
    }

    /**
     * Scales an image in multiple steps, which keeps more details of big emojis, and with premultiplied colors, because the invisible pixels around it would change the color of its edges otherwise.
     *
     * @return the ARGB pixels, not premultiplied anymore
     */
    @NotNull
    private static int[] scaleImage(@NotNull BufferedImage image, int width, int height) {
        BufferedImage current = copyScaled(image, image.getWidth(), image.getHeight(), RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
        while (((current.getWidth() / 2) >= width) && ((current.getHeight() / 2) >= height)) {
            current = copyScaled(current, current.getWidth() / 2, current.getHeight() / 2, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        }
        if ((current.getWidth() != width) || (current.getHeight() != height)) current = copyScaled(current, width, height, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        int[] pixels = getPixels(current);
        for (int i = 0; i < pixels.length; i++) {
            int alpha = pixels[i] >>> 24;
            if ((alpha == 0) || (alpha == 255)) continue;
            int red = Math.min(255, ((((pixels[i] >> 16) & 0xFF) * 255) + (alpha / 2)) / alpha);
            int green = Math.min(255, ((((pixels[i] >> 8) & 0xFF) * 255) + (alpha / 2)) / alpha);
            int blue = Math.min(255, (((pixels[i] & 0xFF) * 255) + (alpha / 2)) / alpha);
            pixels[i] = (alpha << 24) | (red << 16) | (green << 8) | blue;
        }
        return pixels;
    }

    @NotNull
    private static BufferedImage copyScaled(@NotNull BufferedImage image, int width, int height, @NotNull Object interpolation) {
        BufferedImage target = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB_PRE);
        Graphics2D graphics = target.createGraphics();
        graphics.setComposite(AlphaComposite.Src);
        graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, interpolation);
        graphics.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        graphics.drawImage(image, 0, 0, width, height, null);
        graphics.dispose();
        return target;
    }

    /**
     * Adds the transparent border, and gives invisible pixels the color of the visible ones next to them. Smooth scaling mixes the colors of neighbors, so all emojis would have dark edges otherwise.
     */
    @NotNull
    static GlyphBitmap addBorder(@NotNull int[] pixels, int width, int height, int left, int top) {
        int borderedWidth = width + (PADDING * 2);
        int borderedHeight = height + (PADDING * 2);
        int[] source = new int[borderedWidth * borderedHeight];
        for (int y = 0; y < height; y++) {
            System.arraycopy(pixels, y * width, source, ((y + PADDING) * borderedWidth) + PADDING, width);
        }
        int[] result = source.clone();
        for (int y = 0; y < borderedHeight; y++) {
            for (int x = 0; x < borderedWidth; x++) {
                int index = (y * borderedWidth) + x;
                if ((source[index] >>> 24) == 0) result[index] = averageNeighbors(source, borderedWidth, borderedHeight, x, y);
            }
        }
        return new GlyphBitmap(borderedWidth, borderedHeight, left, top, null, result);
    }

    /**
     * Returns the average color of all visible pixels around a pixel, but completely transparent.
     */
    private static int averageNeighbors(@NotNull int[] pixels, int width, int height, int x, int y) {
        int red = 0;
        int green = 0;
        int blue = 0;
        int count = 0;
        for (int neighborY = Math.max(0, y - 1); neighborY <= Math.min(height - 1, y + 1); neighborY++) {
            for (int neighborX = Math.max(0, x - 1); neighborX <= Math.min(width - 1, x + 1); neighborX++) {
                int neighbor = pixels[(neighborY * width) + neighborX];
                if ((neighbor >>> 24) == 0) continue;
                red += (neighbor >> 16) & 0xFF;
                green += (neighbor >> 8) & 0xFF;
                blue += neighbor & 0xFF;
                count++;
            }
        }
        return (count == 0) ? 0 : (((red / count) << 16) | ((green / count) << 8) | (blue / count));
    }

    @NotNull
    private static Graphics2D createGraphics(@NotNull BufferedImage image) {
        Graphics2D graphics = image.createGraphics();
        graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        graphics.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        graphics.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        return graphics;
    }

    @NotNull
    private static int[] getPixels(@NotNull BufferedImage image) {
        return ((DataBufferInt)image.getRaster().getDataBuffer()).getData();
    }

    /**
     * A drawn glyph. The position is relative to the position on the baseline, and goes down on the Y axis.
     *
     * @param coverage how much of every pixel is covered, for normal glyphs that get drawn in the color of the text
     * @param argb the pixels of colored glyphs
     */
    record GlyphBitmap(int width, int height, int left, int top, @Nullable byte[] coverage, @Nullable int[] argb) {

        boolean isEmpty() {
            return (this.width <= 0) || (this.height <= 0);
        }

    }

}
