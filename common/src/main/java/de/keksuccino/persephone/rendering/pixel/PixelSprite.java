package de.keksuccino.persephone.rendering.pixel;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.jetbrains.annotations.NotNull;

/**
 * Pixel art written as text. Every character is one pixel, and a {@link PixelPalette} decides about the colors, so the same sprite can get drawn in many colors. All ASCII characters are possible.
 * The ones without a color in the palette are transparent, like the dots in this example:
 *
 * <pre>{@code
 * static final PixelSprite HEART = PixelSprite.of(
 *         ".1.1.",
 *         "11111",
 *         "11111",
 *         "21112",
 *         ".212.");
 *
 * HEART.draw(graphics, RED, x, y);
 * }</pre>
 *
 * <p>Sprites never change, so keep them in constants. The first time a sprite gets drawn with a palette, it goes into a texture that all sprites share. After that, drawing it is as cheap as every
 * other texture, also hundreds of times per frame. Only draw them in the main thread, everything else works in every thread.</p>
 */
public final class PixelSprite {

    private static final PixelAtlas.Entry[] NO_VARIANTS = new PixelAtlas.Entry[0];

    private final int width;
    private final int height;
    /** The ASCII characters, row by row */
    private final byte[] codes;

    /** This sprite with every palette it got drawn with. Belongs to the {@link PixelAtlas}, which only uses it in the main thread. */
    PixelAtlas.Entry[] variants = NO_VARIANTS;
    int variantCount = 0;

    private PixelSprite(int width, int height, byte @NotNull [] codes) {
        this.width = width;
        this.height = height;
        this.codes = codes;
    }

    /**
     * Creates a sprite out of text.
     *
     * @param rows from top to bottom. All rows need the same length.
     * @throws IllegalArgumentException If the rows have different lengths, if they are empty, or if they contain other characters than ASCII.
     */
    @NotNull
    public static PixelSprite of(@NotNull String... rows) {
        if (rows.length == 0) throw new IllegalArgumentException("A sprite needs at least one row");
        int width = rows[0].length();
        if (width == 0) throw new IllegalArgumentException("Sprite rows can't be empty");
        byte[] codes = new byte[width * rows.length];
        for (int y = 0; y < rows.length; y++) {
            String row = rows[y];
            if (row.length() != width) throw new IllegalArgumentException("Sprite row " + y + " is " + row.length() + " characters long, but the first row is " + width);
            for (int x = 0; x < width; x++) codes[y * width + x] = toCode(row.charAt(x));
        }
        return new PixelSprite(width, rows.length, codes);
    }

    /**
     * Creates a sprite out of characters that come from code, for example for QR codes.
     *
     * @param codes the characters, row by row
     * @throws IllegalArgumentException If the size is smaller than 1x1, if there are too many or too few characters, or if they contain others than ASCII.
     */
    @NotNull
    public static PixelSprite of(int width, int height, char @NotNull [] codes) {
        if ((width <= 0) || (height <= 0)) throw new IllegalArgumentException("Sprites need a size of at least 1x1");
        if (codes.length != width * height) throw new IllegalArgumentException("Expected " + (width * height) + " characters, got " + codes.length);
        byte[] bytes = new byte[codes.length];
        for (int i = 0; i < codes.length; i++) bytes[i] = toCode(codes[i]);
        return new PixelSprite(width, height, bytes);
    }

    private static byte toCode(char c) {
        if (c >= PixelPalette.CODE_COUNT) throw new IllegalArgumentException("Sprites can only contain ASCII characters: " + c);
        return (byte)c;
    }

    public int getWidth() {
        return this.width;
    }

    public int getHeight() {
        return this.height;
    }

    public char getCode(int x, int y) {
        return (char)this.codes[y * this.width + x];
    }

    /**
     * Returns a new sprite that is turned to the right by 90 degrees.
     */
    @NotNull
    public PixelSprite rotateClockwise() {
        int w = this.width;
        int h = this.height;
        byte[] rotated = new byte[w * h];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                rotated[x * h + (h - 1 - y)] = this.codes[y * w + x];
            }
        }
        return new PixelSprite(h, w, rotated);
    }

    /**
     * Draws the sprite with its top left corner at the given position.
     */
    public void draw(@NotNull GuiGraphicsExtractor graphics, @NotNull PixelPalette palette, int x, int y) {
        this.draw(graphics, palette, x, y, false, false, 1, -1);
    }

    /**
     * Draws the sprite with its top left corner at the given position.
     *
     * @param scale every pixel gets this many GUI units wide and high. Has to be a whole number, because pixel art with pixels of different sizes looks broken.
     * @param tint all colors get multiplied with this ARGB color. {@code -1} changes nothing, and white with a lower alpha makes the whole sprite transparent.
     */
    public void draw(@NotNull GuiGraphicsExtractor graphics, @NotNull PixelPalette palette, int x, int y, boolean flipX, boolean flipY, int scale, int tint) {
        if (((tint >>> 24) == 0) || (scale < 1)) return;
        PixelAtlas.Entry entry = PixelAtlas.get().resolve(this, palette);
        if ((entry == null) || (entry.page == null)) return;
        entry.page.texture.draw(graphics, x, y, this.width * scale, this.height * scale, entry.u, entry.v, this.width, this.height, flipX, flipY, tint);
    }

    /**
     * Returns the ARGB pixels of the sprite, row by row, for example to write them into an own image.
     */
    public int @NotNull [] toPixels(@NotNull PixelPalette palette) {
        int[] pixels = new int[this.codes.length];
        this.bakeInto(palette, pixels, 0, this.width);
        return pixels;
    }

    /**
     * Writes the ARGB pixels into a bigger image.
     *
     * @param start the index of the top left pixel
     * @param targetWidth how many pixels a whole row of the image has
     * @return if at least one of the pixels is visible
     */
    boolean bakeInto(@NotNull PixelPalette palette, int @NotNull [] target, int start, int targetWidth) {
        boolean visible = false;
        for (int y = 0; y < this.height; y++) {
            int row = y * this.width;
            int out = start + y * targetWidth;
            for (int x = 0; x < this.width; x++) {
                int color = palette.colorAt(this.codes[row + x]);
                target[out + x] = color;
                if ((color >>> 24) != 0) visible = true;
            }
        }
        return visible;
    }

    /**
     * Returns the ARGB color of a single pixel.
     */
    public int getColor(@NotNull PixelPalette palette, int x, int y) {
        return palette.colorAt(this.codes[y * this.width + x]);
    }

}
