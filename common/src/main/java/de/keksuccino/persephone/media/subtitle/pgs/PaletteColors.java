package de.keksuccino.persephone.media.subtitle.pgs;

import org.jetbrains.annotations.NotNull;

/**
 * Turns the colors of a palette into the ones of the screen. They are Y, Cb and Cr with 8 bits and limited range (16 to 235, and 16 to 240), like the video on the disc.<br><br>
 *
 * The format can't tell if a disc has HDR video, so all colors are SDR ones here.
 */
final class PaletteColors {

    /** Graphics that are higher than the video of a DVD use the matrix of HD video. Nothing in the track tells which one it is, so only the height can decide, no matter what the video uses. */
    private static final int MAX_SD_HEIGHT = 576;

    private PaletteColors() {
    }

    /**
     * @param palette See {@link Epoch#getPalette()}.
     * @param frameHeight Height of the composition.
     * @param target Gets the 256 colors with premultiplied alpha, in the format of {@link de.keksuccino.persephone.media.subtitle.SubtitleImage}.
     */
    static void convert(int @NotNull [] palette, int frameHeight, int @NotNull [] target) {
        boolean hd = frameHeight > MAX_SD_HEIGHT;
        // How much red and blue are part of the brightness: BT.709 and BT.601
        double red = hd ? 0.2126 : 0.299;
        double blue = hd ? 0.0722 : 0.114;
        double green = 1.0 - red - blue;
        for (int i = 0; i < 256; i++) {
            int color = palette[i];
            int alpha = color & 0xFF;
            if (alpha == 0) {
                target[i] = 0;
                continue;
            }
            double y = ((color >>> 24) - 16) * (255.0 / 219.0);
            double cr = (((color >> 16) & 0xFF) - 128) * (255.0 / 112.0);
            double cb = (((color >> 8) & 0xFF) - 128) * (255.0 / 112.0);
            int r = toByte(y + cr * (1.0 - red));
            int g = toByte(y - (cr * (1.0 - red) * red + cb * (1.0 - blue) * blue) / green);
            int b = toByte(y + cb * (1.0 - blue));
            target[i] = multiply(r, alpha) | (multiply(g, alpha) << 8) | (multiply(b, alpha) << 16) | (alpha << 24);
        }
    }

    private static int toByte(double value) {
        return (int) Math.max(0.0, Math.min(255.0, value + 0.5));
    }

    private static int multiply(int value, int alpha) {
        return (value * alpha + 127) / 255;
    }

}
