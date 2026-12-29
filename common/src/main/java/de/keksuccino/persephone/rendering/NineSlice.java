package de.keksuccino.persephone.rendering;

import org.jetbrains.annotations.NotNull;

/**
 * Describes how to cut a texture into nine pieces, so it can fill areas of every size without distorting its corners. Draw it with {@link GuiTextures#blitNineSliced}.
 *
 * <pre>{@code
 * private static final NineSlice PANEL_SLICE = NineSlice.tiled(32, 32, 5, 5, 5, 5);
 *
 * GuiTextures.blitNineSliced(graphics, PANEL_TEXTURE, PANEL_SLICE, x, y, width, height, -1);
 * }</pre>
 *
 * <p>One pixel of the texture is one GUI unit on the screen, for the borders and for repeated parts. For textures with a higher resolution, use the size they should have in GUI units, and borders
 * that belong to that size. So if a texture with 128x128 pixels should look like one with 32x32, only with more details, the example stays the same.</p>
 *
 * <p>Borders that don't leave anything for the center of the texture get smaller, and borders that don't fit into the drawn area get cut off.</p>
 *
 * @param textureWidth the size of the whole texture
 * @param textureHeight the size of the whole texture
 * @param top how thick the top border is, in the same unit as the size
 * @param right how thick the right border is
 * @param bottom how thick the bottom border is
 * @param left how thick the left border is
 * @param stretched true to stretch the edges and the center, false to repeat them
 */
public record NineSlice(int textureWidth, int textureHeight, int top, int right, int bottom, int left, boolean stretched) {

    /** The fields of a piece: where it starts and ends on the screen, and where it starts and ends in the texture, from 0 to 1. */
    static final int VALUES_PER_PIECE = 4;

    public NineSlice {
        textureWidth = Math.max(1, textureWidth);
        textureHeight = Math.max(1, textureHeight);
        float horizontalScale = getBorderScale(textureWidth, Math.max(0, left), Math.max(0, right));
        float verticalScale = getBorderScale(textureHeight, Math.max(0, top), Math.max(0, bottom));
        left = (int)(Math.max(0, left) * horizontalScale);
        right = (int)(Math.max(0, right) * horizontalScale);
        top = (int)(Math.max(0, top) * verticalScale);
        bottom = (int)(Math.max(0, bottom) * verticalScale);
    }

    /**
     * Repeats the edges and the center to fill the area, which keeps patterns sharp. Textures with a big center are faster, because every repetition is a piece of its own.
     *
     * @param textureWidth the size of the whole texture. One pixel is one GUI unit on the screen, so for textures with a higher resolution, this is the size they should have in GUI units.
     * @param textureHeight the size of the whole texture, in the same unit
     * @param top how thick the top border is, in the same unit
     * @param right how thick the right border is
     * @param bottom how thick the bottom border is
     * @param left how thick the left border is
     */
    @NotNull
    public static NineSlice tiled(int textureWidth, int textureHeight, int top, int right, int bottom, int left) {
        return new NineSlice(textureWidth, textureHeight, top, right, bottom, left, false);
    }

    /**
     * Stretches the edges and the center to fill the area. This distorts patterns, so use {@link #tiled(int, int, int, int, int, int)} for textures that have one.
     *
     * @param textureWidth the size of the whole texture. One pixel is one GUI unit on the screen, so for textures with a higher resolution, this is the size they should have in GUI units.
     * @param textureHeight the size of the whole texture, in the same unit
     * @param top how thick the top border is, in the same unit
     * @param right how thick the right border is
     * @param bottom how thick the bottom border is
     * @param left how thick the left border is
     */
    @NotNull
    public static NineSlice stretched(int textureWidth, int textureHeight, int top, int right, int bottom, int left) {
        return new NineSlice(textureWidth, textureHeight, top, right, bottom, left, true);
    }

    private static float getBorderScale(int textureSize, int start, int end) {
        // At least two pixels stay for the center
        return ((start + end) < textureSize) ? 1.0F : (Math.max(0, textureSize - 2) / (float)(start + end));
    }

    /**
     * All pieces next to each other, with {@link #VALUES_PER_PIECE} values for each one. Combined with all rows, they are the pieces of the whole texture.
     */
    float @NotNull [] getColumns(float x, float width) {
        return cut(x, width, this.textureWidth, this.left, this.right, this.stretched);
    }

    /**
     * Same as {@link #getColumns(float, float)}, but from top to bottom.
     */
    float @NotNull [] getRows(float y, float height) {
        return cut(y, height, this.textureHeight, this.top, this.bottom, this.stretched);
    }

    private static float @NotNull [] cut(float start, float size, int textureSize, int startBorder, int endBorder, boolean stretched) {
        int borders = startBorder + endBorder;
        float shownBorders = ((borders > 0) && (size < borders)) ? (size / borders) : 1.0F;
        float startSize = startBorder * shownBorders;
        float endSize = endBorder * shownBorders;
        float innerSize = Math.max(0.0F, size - startSize - endSize);
        int tileSize = textureSize - borders;
        // Repeating a single pixel looks the same as stretching it
        float shownTileSize = (stretched || (tileSize == 1)) ? innerSize : tileSize;
        int tiles = (innerSize > 0.0F) ? (int)Math.ceil(innerSize / shownTileSize) : 0;

        float[] pieces = new float[(tiles + 2) * VALUES_PER_PIECE];
        put(pieces, 0, start, start + startSize, 0.0F, startSize / textureSize);
        float innerStart = start + startSize;
        for (int i = 0; i < tiles; i++) {
            float shownSize = Math.min(shownTileSize, innerSize - (i * shownTileSize));
            float tileStart = innerStart + (i * shownTileSize);
            put(pieces, i + 1, tileStart, tileStart + shownSize, startBorder / (float)textureSize, (startBorder + (tileSize * (shownSize / shownTileSize))) / textureSize);
        }
        put(pieces, tiles + 1, start + size - endSize, start + size, (textureSize - endSize) / textureSize, 1.0F);
        return pieces;
    }

    private static void put(float @NotNull [] pieces, int index, float start, float end, float textureStart, float textureEnd) {
        int offset = index * VALUES_PER_PIECE;
        pieces[offset] = start;
        pieces[offset + 1] = end;
        pieces[offset + 2] = textureStart;
        pieces[offset + 3] = textureEnd;
    }

}
