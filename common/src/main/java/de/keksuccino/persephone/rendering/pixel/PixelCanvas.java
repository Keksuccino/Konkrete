package de.keksuccino.persephone.rendering.pixel;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Arrays;

/**
 * An image that code paints pixel by pixel and that gets drawn as a single texture. Good for everything that would need too many rectangles or sprites otherwise, like charts, maps or paintings.
 *
 * <pre>{@code
 * private final PixelCanvas canvas = new PixelCanvas("chart");
 *
 * // A new size also clears the canvas
 * if (this.canvas.resize(width, height)) this.canvas.fillRect(0, height - 1, width, 1, 0xFFFFFFFF);
 * this.canvas.setPixel(x, y, 0xFF55FF55);
 * this.canvas.draw(graphics, 0, 0);
 * }</pre>
 *
 * <p>All colors are ARGB, and everything outside of the canvas gets ignored. Only the part that changed gets uploaded to the GPU, the next time the canvas gets drawn. Because Minecraft draws the whole GUI
 * at the end of the frame, a canvas that gets changed and drawn multiple times per frame shows its last content everywhere, so use one canvas per part.</p>
 *
 * <p>Only use it in the main thread. The texture frees itself if the canvas doesn't get drawn for a while, but {@link #close()} does it right away.</p>
 */
public final class PixelCanvas implements AutoCloseable {

    @NotNull
    private final String name;
    @NotNull
    private final PixelTexture.Factory textureFactory;
    private int width;
    private int height;
    private int @NotNull [] pixels = new int[0];
    @Nullable
    private PixelTexture texture;
    /** The area that changed since the last upload. The end is not part of it, so it's empty if start and end are the same. */
    private int dirtyStartX;
    private int dirtyStartY;
    private int dirtyEndX;
    private int dirtyEndY;
    /** If it's certain that all pixels are transparent, which saves clearing and uploading an empty canvas. */
    private boolean blank = true;

    /**
     * Creates a canvas without a size, see {@link #resize(int, int)}.
     *
     * @param name Only for debugging. Doesn't have to be unique.
     */
    public PixelCanvas(@NotNull String name) {
        this(name, PixelTextures::create);
    }

    /**
     * @param name Only for debugging. Doesn't have to be unique.
     */
    public PixelCanvas(@NotNull String name, int width, int height) {
        this(name);
        this.resize(width, height);
    }

    PixelCanvas(@NotNull String name, @NotNull PixelTexture.Factory textureFactory) {
        this.name = name;
        this.textureFactory = textureFactory;
    }

    /**
     * Changes the size and clears the canvas. Does nothing if it already has this size.
     *
     * @return If the size changed.
     */
    public boolean resize(int width, int height) {
        width = Math.max(0, width);
        height = Math.max(0, height);
        if ((width == this.width) && (height == this.height)) return false;
        this.releaseTexture();
        this.width = width;
        this.height = height;
        this.pixels = new int[width * height];
        this.blank = true;
        this.clearDirty();
        return true;
    }

    public int getWidth() {
        return this.width;
    }

    public int getHeight() {
        return this.height;
    }

    /**
     * All pixels as ARGB without premultiplied alpha, row by row, so the index of a pixel is {@code y * getWidth() + x}. Writing into the array is the fastest way to change many pixels, but the canvas
     * only notices that with {@link #markDirty(int, int, int, int)}. A new size creates a new array.
     */
    public int @NotNull [] getPixels() {
        return this.pixels;
    }

    /**
     * Returns 0 for pixels outside of the canvas.
     */
    public int getPixel(int x, int y) {
        return this.contains(x, y) ? this.pixels[(y * this.width) + x] : 0;
    }

    private boolean contains(int x, int y) {
        return (x >= 0) && (y >= 0) && (x < this.width) && (y < this.height);
    }

    /**
     * Replaces a single pixel.
     */
    public void setPixel(int x, int y, int argb) {
        if (!this.contains(x, y)) return;
        this.pixels[(y * this.width) + x] = argb;
        this.addDirty(x, y, x + 1, y + 1);
    }

    /**
     * Paints over a single pixel, so transparent colors mix with it.
     */
    public void blendPixel(int x, int y, int argb) {
        if (((argb >>> 24) == 0) || !this.contains(x, y)) return;
        int index = (y * this.width) + x;
        this.pixels[index] = PixelColors.blendOver(this.pixels[index], argb);
        this.addDirty(x, y, x + 1, y + 1);
    }

    /**
     * Makes all pixels transparent.
     */
    public void clear() {
        if (this.blank) return;
        this.fillRect(0, 0, this.width, this.height, 0);
        this.blank = true;
    }

    /**
     * Replaces all pixels in the area.
     */
    public void fillRect(int x, int y, int width, int height, int argb) {
        int startX = Math.max(0, x);
        int startY = Math.max(0, y);
        int endX = Math.min(this.width, x + width);
        int endY = Math.min(this.height, y + height);
        if ((startX >= endX) || (startY >= endY)) return;
        for (int row = startY; row < endY; row++) {
            int rowStart = row * this.width;
            Arrays.fill(this.pixels, rowStart + startX, rowStart + endX, argb);
        }
        this.addDirty(startX, startY, endX, endY);
    }

    /**
     * Paints over all pixels in the area, so transparent colors mix with them.
     */
    public void blendRect(int x, int y, int width, int height, int argb) {
        int alpha = argb >>> 24;
        if (alpha == 0) return;
        if (alpha == 255) {
            this.fillRect(x, y, width, height, argb);
            return;
        }
        int startX = Math.max(0, x);
        int startY = Math.max(0, y);
        int endX = Math.min(this.width, x + width);
        int endY = Math.min(this.height, y + height);
        if ((startX >= endX) || (startY >= endY)) return;
        for (int row = startY; row < endY; row++) {
            int rowStart = row * this.width;
            for (int i = rowStart + startX; i < (rowStart + endX); i++) {
                this.pixels[i] = PixelColors.blendOver(this.pixels[i], argb);
            }
        }
        this.addDirty(startX, startY, endX, endY);
    }

    /**
     * Paints a line from one pixel to another one, including both.
     */
    public void blendLine(int x0, int y0, int x1, int y1, int argb) {
        PixelLine.split(x0, y0, x1, y1, (x, y, width, height) -> this.blendRect(x, y, width, height, argb));
    }

    public void blendSprite(@NotNull PixelSprite sprite, @NotNull PixelPalette palette, int x, int y) {
        this.blendSprite(sprite, palette, x, y, false, false, 1);
    }

    /**
     * Paints a sprite, for example to build up something that barely changes afterwards. See {@link PixelSprite#draw} for the parameters.
     */
    public void blendSprite(@NotNull PixelSprite sprite, @NotNull PixelPalette palette, int x, int y, boolean flipX, boolean flipY, int scale) {
        if (scale < 1) return;
        int startX = Math.max(0, x);
        int startY = Math.max(0, y);
        int endX = Math.min(this.width, x + (sprite.getWidth() * scale));
        int endY = Math.min(this.height, y + (sprite.getHeight() * scale));
        if ((startX >= endX) || (startY >= endY)) return;
        boolean painted = false;
        for (int canvasY = startY; canvasY < endY; canvasY++) {
            int spriteY = (canvasY - y) / scale;
            if (flipY) spriteY = sprite.getHeight() - 1 - spriteY;
            int rowStart = canvasY * this.width;
            for (int canvasX = startX; canvasX < endX; canvasX++) {
                int spriteX = (canvasX - x) / scale;
                if (flipX) spriteX = sprite.getWidth() - 1 - spriteX;
                int color = sprite.getColor(palette, spriteX, spriteY);
                if ((color >>> 24) == 0) continue;
                this.pixels[rowStart + canvasX] = PixelColors.blendOver(this.pixels[rowStart + canvasX], color);
                painted = true;
            }
        }
        if (painted) this.addDirty(startX, startY, endX, endY);
    }

    /**
     * Has to get called after writing into {@link #getPixels()}, with the area that changed.
     */
    public void markDirty(int x, int y, int width, int height) {
        this.addDirty(Math.max(0, x), Math.max(0, y), Math.min(this.width, x + width), Math.min(this.height, y + height));
    }

    /**
     * Same as {@link #markDirty(int, int, int, int)}, if everything changed.
     */
    public void markDirty() {
        this.addDirty(0, 0, this.width, this.height);
    }

    private void addDirty(int startX, int startY, int endX, int endY) {
        if ((startX >= endX) || (startY >= endY)) return;
        this.blank = false;
        if (this.isDirty()) {
            startX = Math.min(startX, this.dirtyStartX);
            startY = Math.min(startY, this.dirtyStartY);
            endX = Math.max(endX, this.dirtyEndX);
            endY = Math.max(endY, this.dirtyEndY);
        }
        this.dirtyStartX = startX;
        this.dirtyStartY = startY;
        this.dirtyEndX = endX;
        this.dirtyEndY = endY;
    }

    boolean isDirty() {
        return this.dirtyStartX < this.dirtyEndX;
    }

    private void clearDirty() {
        this.dirtyStartX = 0;
        this.dirtyStartY = 0;
        this.dirtyEndX = 0;
        this.dirtyEndY = 0;
    }

    /**
     * Draws the canvas with its top left corner at the given position. Every pixel is as big as one GUI unit.
     */
    public void draw(@NotNull GuiGraphicsExtractor graphics, int x, int y) {
        this.draw(graphics, x, y, 1, -1);
    }

    /**
     * Draws the canvas with its top left corner at the given position.
     *
     * @param scale every pixel gets this many GUI units wide and high.
     * @param tint all colors get multiplied with this ARGB color. {@code -1} changes nothing, and white with a lower alpha makes the whole canvas transparent.
     */
    public void draw(@NotNull GuiGraphicsExtractor graphics, int x, int y, int scale, int tint) {
        if (((tint >>> 24) == 0) || (scale < 1)) return;
        PixelTexture texture = this.updateTexture();
        if (texture != null) texture.draw(graphics, x, y, this.width * scale, this.height * scale, 0, 0, this.width, this.height, false, false, tint);
    }

    /**
     * Uploads everything that changed.
     *
     * @return NULL if there is nothing to draw.
     */
    @Nullable
    PixelTexture updateTexture() {
        if ((this.width == 0) || (this.height == 0)) return null;
        PixelTexture texture = this.texture;
        if ((texture == null) || texture.isClosed()) {
            // A canvas that was always blank needs no texture
            if (this.blank) return null;
            texture = this.textureFactory.create("canvas_" + this.name, this.width, this.height);
            this.texture = texture;
            this.markDirty();
        }
        if (this.isDirty()) {
            int start = (this.dirtyStartY * this.width) + this.dirtyStartX;
            texture.upload(this.pixels, start, this.width, this.dirtyStartX, this.dirtyStartY, this.dirtyEndX - this.dirtyStartX, this.dirtyEndY - this.dirtyStartY);
            this.clearDirty();
        }
        return this.blank ? null : texture;
    }

    /**
     * Frees the texture, but keeps the pixels, so the canvas can still get drawn later.
     */
    public void releaseTexture() {
        if (this.texture == null) return;
        this.texture.close();
        this.texture = null;
    }

    /**
     * Frees the texture and all pixels. To use the canvas again, it needs a new size with {@link #resize(int, int)}.
     */
    @Override
    public void close() {
        this.resize(0, 0);
    }

}
