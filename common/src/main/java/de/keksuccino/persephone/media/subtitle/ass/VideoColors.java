package de.keksuccino.persephone.media.subtitle.ass;

import de.keksuccino.persephone.media.subtitle.ass.script.ColorMatrix;
import org.jetbrains.annotations.NotNull;

/**
 * Corrects the colors of old scripts for HD videos. The first renderer of this format always converted its colors with BT.601 and drew them into the video, also when the video was one with BT.709. Then the player converted them back
 * with BT.709, which gives slightly different colors. Authors matched their signs to the video with that mistake in place, so it has to happen here too.
 */
final class VideoColors {

    /** How much red and blue count for the brightness. Green is what's left. */
    private static final double BT601_RED = 0.299;
    private static final double BT601_BLUE = 0.114;
    private static final double BT709_RED = 0.2126;
    private static final double BT709_BLUE = 0.0722;

    private VideoColors() {
    }

    /**
     * @param bt709 If the video uses BT.709 with limited range.
     */
    static boolean needsCorrection(@NotNull ColorMatrix script, boolean bt709) {
        return bt709 && ((script == ColorMatrix.DEFAULT) || (script == ColorMatrix.BT601_LIMITED));
    }

    /**
     * Converts a color to BT.601 with limited range and 8 bits, and back with BT.709.
     *
     * @param color Red in the lowest byte, then green and blue. The highest byte stays the same.
     */
    static int correct(int color) {
        double red = (color & 0xFF) / 255.0;
        double green = ((color >> 8) & 0xFF) / 255.0;
        double blue = ((color >> 16) & 0xFF) / 255.0;
        double luma = (BT601_RED * red) + ((1.0 - BT601_RED - BT601_BLUE) * green) + (BT601_BLUE * blue);
        // The video stores these as bytes, so they get rounded
        double y = Math.rint(luma * 219.0) / 219.0;
        double cb = Math.rint(((blue - luma) / (2.0 * (1.0 - BT601_BLUE))) * 224.0) / 224.0;
        double cr = Math.rint(((red - luma) / (2.0 * (1.0 - BT601_RED))) * 224.0) / 224.0;

        red = y + (cr * 2.0 * (1.0 - BT709_RED));
        blue = y + (cb * 2.0 * (1.0 - BT709_BLUE));
        green = (y - (BT709_RED * red) - (BT709_BLUE * blue)) / (1.0 - BT709_RED - BT709_BLUE);
        return (color & 0xFF000000) | (toByte(blue) << 16) | (toByte(green) << 8) | toByte(red);
    }

    private static int toByte(double value) {
        return Math.max(0, Math.min((int) Math.rint(value * 255.0), 255));
    }

}
