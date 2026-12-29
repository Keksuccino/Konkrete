package de.keksuccino.persephone.rendering.font.color;

import de.keksuccino.persephone.media.subtitle.raster.Mask;
import de.keksuccino.persephone.media.subtitle.raster.Outline;
import de.keksuccino.persephone.media.subtitle.raster.Rasterizer;
import de.keksuccino.persephone.media.util.ByteAccess;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import java.util.ArrayDeque;
import java.util.Arrays;

/**
 * Draws a {@link ColorGlyph}. Keeps memory for its calculations, so reuse the same object, but only in one thread.
 */
@ApiStatus.Internal
public final class ColorPainter {

    /** So many pixels get checked together, because most of them are completely inside or outside of a shape. */
    private static final int GROUP_SIZE = 8;

    private final Rasterizer rasterizer = new Rasterizer();
    private final Outline outline = new Outline();
    private final Mask mask = new Mask();
    /** Free images for parts that can't get drawn directly on top of the others. All of them have {@link #imageSize} pixels. */
    private final ArrayDeque<int[]> freeImages = new ArrayDeque<>();
    private int imageSize;
    /** The colors of a row of a gradient. */
    private int[] rowColors = new int[0];

    private int width;
    private int height;
    private double scale;
    private double originX;
    private double originY;

    /**
     * Draws a glyph into a new image. Everything outside of the image gets cut off.
     *
     * @param scale how many pixels a unit of the font has
     * @param originX how far the start of the baseline is away from the left edge of the image, in pixels
     * @param originY how far the baseline is below the top edge of the image, in pixels
     * @param width the width of the image in pixels
     * @param height the height of the image in pixels
     * @return the ARGB pixels of the image, without premultiplied alpha
     */
    public int @NotNull [] paint(@NotNull ColorGlyph glyph, double scale, double originX, double originY, int width, int height) {
        this.scale = scale;
        this.originX = originX;
        this.originY = originY;
        this.width = width;
        this.height = height;
        if (this.imageSize < (width * height)) {
            this.imageSize = width * height;
            this.freeImages.clear();
        }
        if (this.rowColors.length < width) this.rowColors = new int[width];
        int[] image = new int[width * height];
        this.draw(glyph.paint(), image, new Region(0, 0, width, height));
        Pixels.unpremultiply(image);
        return image;
    }

    /**
     * Draws a paint on top of an image.
     */
    private void draw(@NotNull ColorPaint paint, int @NotNull [] image, @NotNull Region region) {
        // A switch over the types would need 20 milliseconds for the very first emoji, because Java creates the code for it at runtime
        if (paint instanceof ColorPaint.Clip clip) {
            this.drawClip(clip, image, region);
        } else if (paint instanceof ColorPaint.Layers layers) {
            for (ColorPaint layer : layers.layers()) {
                this.draw(layer, image, region);
            }
        } else if (paint instanceof ColorPaint.Composite composite) {
            this.drawComposite(composite, image, region);
        } else if (paint instanceof ColorPaint.Fill fill) {
            this.drawFill(fill.brush(), image, region);
        }
    }

    private void drawFill(ColorBrush brush, int[] image, Region region) {
        for (int y = region.top; y < region.bottom; y++) {
            this.fillRow(brush, y, region.left, region.right);
            int row = y * this.width;
            for (int x = region.left; x < region.right; x++) {
                image[row + x] = Pixels.over(this.rowColors[x], image[row + x]);
            }
        }
    }

    private void drawClip(ColorPaint.Clip clip, int[] image, Region region) {
        region = this.limit(region, clip.area());
        if (region.isEmpty()) return;
        if (clip.content() instanceof ColorPaint.Fill fill) {
            ColorBrush brush = fill.brush();
            if (this.isTiny(clip.shape())) {
                this.drawTiny(clip.shape(), brush, image, region);
                return;
            }
            if (!this.rasterize(clip.shape(), region)) return;
            if (brush instanceof ColorBrush.Solid solid) {
                this.drawMask(solid.color(), image);
            } else {
                this.drawMask(brush, image);
            }
            return;
        }
        int[] content = this.acquireImage(region);
        this.draw(clip.content(), content, region);
        // Has to come after the content, because that needs the mask too
        if (this.rasterize(clip.shape(), region)) this.drawMask(content, image);
        this.freeImages.push(content);
    }

    private void drawComposite(ColorPaint.Composite composite, int[] image, Region region) {
        region = this.limit(region, composite.area());
        if (region.isEmpty()) return;
        int[] backdrop = this.acquireImage(region);
        int[] source = this.acquireImage(region);
        this.draw(composite.backdrop(), backdrop, region);
        this.draw(composite.source(), source, region);
        for (int y = region.top; y < region.bottom; y++) {
            int start = (y * this.width) + region.left;
            int end = (y * this.width) + region.right;
            composite.mode().blend(backdrop, source, start, end);
            for (int i = start; i < end; i++) {
                image[i] = Pixels.over(backdrop[i], image[i]);
            }
        }
        this.freeImages.push(source);
        this.freeImages.push(backdrop);
    }

    // ---------------------------------------- Shapes ----------------------------------------

    /**
     * Calculates the {@link #mask} for a shape.
     *
     * @return false if there is nothing to draw
     */
    private boolean rasterize(ColorShape shape, Region region) {
        this.outline.clear();
        shape.addTo(this.outline, this.scale, this.originX, this.originY);
        return this.rasterizer.fill(this.outline, region.left, region.top, region.right, region.bottom, this.mask);
    }

    /**
     * If a shape isn't larger than a pixel. Some flags have thousands of them at normal text sizes.
     */
    private boolean isTiny(ColorShape shape) {
        Area area = shape.area();
        return (((area.right() - area.left()) * this.scale) <= 1.0) && (((area.top() - area.bottom()) * this.scale) <= 1.0);
    }

    /**
     * Draws a tiny shape as if it was a rectangle with the same size, but more transparent. Nobody can see the difference, and it's many times faster than calculating the exact mask.
     */
    private void drawTiny(ColorShape shape, ColorBrush brush, int[] image, Region region) {
        Area area = shape.area();
        double left = this.originX + (area.left() * this.scale);
        double right = this.originX + (area.right() * this.scale);
        double top = this.originY - (area.top() * this.scale);
        double bottom = this.originY - (area.bottom() * this.scale);
        double opacity = shape.density() * 255.0;
        // The region already ends at the area, so these are up to 2 pixels in both directions
        for (int y = region.top; y < region.bottom; y++) {
            double height = Math.min(bottom, y + 1) - Math.max(top, y);
            this.fillRow(brush, y, region.left, region.right);
            for (int x = region.left; x < region.right; x++) {
                double width = Math.min(right, x + 1) - Math.max(left, x);
                int coverage = (int) ((width * height * opacity) + 0.5);
                int index = (y * this.width) + x;
                if (coverage > 0) image[index] = Pixels.over(Pixels.scale(this.rowColors[x], coverage), image[index]);
            }
        }
    }

    private void drawMask(int color, int[] image) {
        byte[] coverage = this.mask.getData();
        boolean opaque = (color >>> 24) == 255;
        for (int y = 0; y < this.mask.getHeight(); y++) {
            int source = y * this.mask.getStride();
            int target = ((this.mask.getY() + y) * this.width) + this.mask.getX();
            // Rows of the mask always have a multiple of 8 bytes, and the ones behind its width are 0
            for (int x = 0; x < this.mask.getWidth(); x += GROUP_SIZE) {
                long group = (long) ByteAccess.LONGS.get(coverage, source + x);
                if (group == 0L) continue;
                if ((group == -1L) && opaque) {
                    Arrays.fill(image, target + x, target + x + GROUP_SIZE, color);
                    continue;
                }
                for (int i = x; group != 0L; i++, group >>>= 8) {
                    int opacity = (int) group & 0xFF;
                    if (opacity != 0) image[target + i] = Pixels.over(Pixels.scale(color, opacity), image[target + i]);
                }
            }
        }
    }

    private void drawMask(ColorBrush brush, int[] image) {
        byte[] coverage = this.mask.getData();
        for (int y = 0; y < this.mask.getHeight(); y++) {
            int source = y * this.mask.getStride();
            int start = 0;
            int end = this.mask.getWidth();
            // Colors of gradients take longer than checking if they are necessary
            while ((start < end) && (coverage[source + start] == 0)) start++;
            while ((end > start) && (coverage[source + end - 1] == 0)) end--;
            if (start == end) continue;
            this.fillRow(brush, this.mask.getY() + y, this.mask.getX() + start, this.mask.getX() + end);
            this.drawRow(coverage, source + start, this.rowColors, this.mask.getX() + start, image, ((this.mask.getY() + y) * this.width) + this.mask.getX() + start, end - start);
        }
    }

    private void drawMask(int[] content, int[] image) {
        for (int y = 0; y < this.mask.getHeight(); y++) {
            int target = ((this.mask.getY() + y) * this.width) + this.mask.getX();
            this.drawRow(this.mask.getData(), y * this.mask.getStride(), content, target, image, target, this.mask.getWidth());
        }
    }

    private void drawRow(byte[] coverage, int coverageStart, int[] colors, int colorStart, int[] image, int imageStart, int count) {
        for (int i = 0; i < count; i++) {
            int opacity = coverage[coverageStart + i] & 0xFF;
            if (opacity == 0) continue;
            int color = colors[colorStart + i];
            image[imageStart + i] = Pixels.over((opacity == 255) ? color : Pixels.scale(color, opacity), image[imageStart + i]);
        }
    }

    // ---------------------------------------- Helpers ----------------------------------------

    /**
     * Writes the colors for the centers of some pixels to {@link #rowColors}.
     */
    private void fillRow(ColorBrush brush, int y, int start, int end) {
        brush.fillRow((start + 0.5 - this.originX) / this.scale, (this.originY - y - 0.5) / this.scale, 1.0 / this.scale, this.rowColors, start, end);
    }

    /**
     * Returns an image that is empty inside of a region, and has anything outside of it.
     */
    private int[] acquireImage(Region region) {
        int[] image = this.freeImages.poll();
        if (image == null) return new int[this.imageSize];
        for (int y = region.top; y < region.bottom; y++) {
            Arrays.fill(image, (y * this.width) + region.left, (y * this.width) + region.right, 0);
        }
        return image;
    }

    /**
     * Limits a region to all pixels that an area touches.
     */
    private Region limit(Region region, Area area) {
        return new Region(Math.max(region.left, (int) Math.floor(this.originX + (area.left() * this.scale))), Math.max(region.top, (int) Math.floor(this.originY - (area.top() * this.scale))),
                Math.min(region.right, (int) Math.ceil(this.originX + (area.right() * this.scale))), Math.min(region.bottom, (int) Math.ceil(this.originY - (area.bottom() * this.scale))));
    }

    /**
     * Some pixels of the image. The right and bottom ones don't belong to it anymore.
     */
    private record Region(int left, int top, int right, int bottom) {

        private boolean isEmpty() {
            return (this.left >= this.right) || (this.top >= this.bottom);
        }

    }

}
