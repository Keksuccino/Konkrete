package de.keksuccino.persephone.rendering.pixel;

import de.keksuccino.persephone.math.MathUtils;
import de.keksuccino.persephone.rendering.DrawableColor;
import net.minecraft.util.ARGB;

/**
 * Calculates with the ARGB colors of pixels. Everything gets rounded to the nearest value. The methods of {@link ARGB} round down, so colors get a bit darker with every step there.
 */
public final class PixelColors {

    private PixelColors() {
    }

    /**
     * Mixes two colors, for example to fade from one to the other. Only use this for colors with the same alpha. To fade something from or to transparent, use
     * {@link DrawableColor#blend(int, int, float)}. This method mixes every channel on its own, so the black of {@code 0x00000000} would make everything darker, although it's invisible.
     *
     * @param progress 0 is the first color, 1 is the second one.
     */
    public static int mix(int fromArgb, int toArgb, float progress) {
        int alpha = mixChannel(ARGB.alpha(fromArgb), ARGB.alpha(toArgb), progress);
        int red = mixChannel(ARGB.red(fromArgb), ARGB.red(toArgb), progress);
        int green = mixChannel(ARGB.green(fromArgb), ARGB.green(toArgb), progress);
        int blue = mixChannel(ARGB.blue(fromArgb), ARGB.blue(toArgb), progress);
        return ARGB.color(alpha, red, green, blue);
    }

    private static int mixChannel(int from, int to, float progress) {
        return MathUtils.clamp(Math.round(MathUtils.lerp((float)from, (float)to, progress)), 0, 255);
    }

    /**
     * Multiplies everything except the alpha with a factor from 0 (black) to 1 (no change).
     */
    public static int darken(int argb, float factor) {
        float clamped = MathUtils.clamp01(factor);
        return ARGB.color(ARGB.alpha(argb), Math.round(ARGB.red(argb) * clamped), Math.round(ARGB.green(argb) * clamped), Math.round(ARGB.blue(argb) * clamped));
    }

    /**
     * Paints a color over another one. Both can be transparent.
     */
    public static int blendOver(int bottomArgb, int topArgb) {
        int topAlpha = ARGB.alpha(topArgb);
        int bottomAlpha = ARGB.alpha(bottomArgb);
        if (topAlpha == 0) return bottomArgb;
        if ((topAlpha == 255) || (bottomAlpha == 0)) return topArgb;
        // Everything is multiplied by 255 * 255, which avoids decimals
        int topWeight = topAlpha * 255;
        int bottomWeight = bottomAlpha * (255 - topAlpha);
        int weight = topWeight + bottomWeight;
        int red = blendChannel(ARGB.red(bottomArgb), bottomWeight, ARGB.red(topArgb), topWeight, weight);
        int green = blendChannel(ARGB.green(bottomArgb), bottomWeight, ARGB.green(topArgb), topWeight, weight);
        int blue = blendChannel(ARGB.blue(bottomArgb), bottomWeight, ARGB.blue(topArgb), topWeight, weight);
        return ARGB.color((weight + 127) / 255, red, green, blue);
    }

    private static int blendChannel(int bottom, int bottomWeight, int top, int topWeight, int weight) {
        return ((bottom * bottomWeight) + (top * topWeight) + (weight >> 1)) / weight;
    }

}
