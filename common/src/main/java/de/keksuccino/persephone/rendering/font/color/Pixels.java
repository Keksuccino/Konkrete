package de.keksuccino.persephone.rendering.font.color;

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;

/**
 * Calculations with ARGB colors that have premultiplied alpha. Two channels are always in the same number, with 8 free bits above both of them.
 */
@ApiStatus.Internal
public final class Pixels {

    private static final int TWO_CHANNELS = 0x00FF00FF;
    /** Half of a step for both channels, for rounding. */
    private static final int HALF = 0x00800080;

    private Pixels() {
    }

    /**
     * Rounded division by 255, for products of two bytes.
     */
    static int divide(int product) {
        product += 128;
        return (product + (product >> 8)) >> 8;
    }

    /**
     * Makes a color more transparent.
     *
     * @param opacity from 0 to 255
     */
    static int scale(int color, int opacity) {
        int redBlue = ((color & TWO_CHANNELS) * opacity) + HALF;
        int alphaGreen = (((color >>> 8) & TWO_CHANNELS) * opacity) + HALF;
        redBlue = ((redBlue + ((redBlue >>> 8) & TWO_CHANNELS)) >>> 8) & TWO_CHANNELS;
        alphaGreen = (alphaGreen + ((alphaGreen >>> 8) & TWO_CHANNELS)) & ~TWO_CHANNELS;
        return redBlue | alphaGreen;
    }

    /**
     * Draws a color on top of another one.
     */
    static int over(int color, int below) {
        return color + scale(below, 255 - (color >>> 24));
    }

    /**
     * Adds all channels, up to the largest possible value.
     */
    static int add(int a, int b) {
        return addTwo(a & TWO_CHANNELS, b & TWO_CHANNELS) | (addTwo((a >>> 8) & TWO_CHANNELS, (b >>> 8) & TWO_CHANNELS) << 8);
    }

    private static int addTwo(int a, int b) {
        int sum = a + b;
        return (sum | (((sum >>> 8) & 0x00010001) * 0xFF)) & TWO_CHANNELS;
    }

    /**
     * Turns a normal color into one with premultiplied alpha.
     */
    static int premultiply(int color) {
        return scale(color | 0xFF000000, color >>> 24);
    }

    /**
     * Turns premultiplied colors into normal ones.
     */
    public static void unpremultiply(int @NotNull [] pixels) {
        for (int i = 0; i < pixels.length; i++) {
            int color = pixels[i];
            int alpha = color >>> 24;
            if ((alpha == 0) || (alpha == 255)) continue;
            int half = alpha >> 1;
            int red = Math.min(255, ((((color >> 16) & 0xFF) * 255) + half) / alpha);
            int green = Math.min(255, ((((color >> 8) & 0xFF) * 255) + half) / alpha);
            int blue = Math.min(255, (((color & 0xFF) * 255) + half) / alpha);
            pixels[i] = (alpha << 24) | (red << 16) | (green << 8) | blue;
        }
    }

}
