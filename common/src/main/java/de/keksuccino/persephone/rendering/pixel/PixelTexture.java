package de.keksuccino.persephone.rendering.pixel;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.jetbrains.annotations.NotNull;

/**
 * A texture for pixel art, which stays sharp when it gets scaled. Starts with only transparent pixels.
 *
 * <p>{@link PixelTextures} closes textures that nobody drew for a while, so everything that keeps one has to check {@link #isClosed()} first and create a new one if needed.</p>
 */
interface PixelTexture {

    /**
     * Replaces a rectangle of pixels.
     *
     * @param source ARGB pixels, row by row
     * @param sourceStart the index of the first pixel of the rectangle
     * @param sourceWidth how many pixels a whole row in the source has
     */
    void upload(int @NotNull [] source, int sourceStart, int sourceWidth, int x, int y, int width, int height);

    /**
     * Draws a rectangle of the texture.
     *
     * @param tint ARGB, {@code -1} for no tint
     */
    void draw(@NotNull GuiGraphicsExtractor graphics, int x, int y, int width, int height, int u, int v, int regionWidth, int regionHeight, boolean flipX, boolean flipY, int tint);

    boolean isClosed();

    /**
     * Does nothing if the texture is closed already.
     */
    void close();

    @FunctionalInterface
    interface Factory {

        @NotNull
        PixelTexture create(@NotNull String name, int width, int height);

    }

}
