package de.keksuccino.persephone.rendering.font.color;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * How two pictures get combined, in the order of the numbers in the font. All of them come from the <a href="https://www.w3.org/TR/compositing-1/">W3C specification</a>.<br><br>
 *
 * Colors have premultiplied alpha. The first modes only decide how much of both pictures stays visible, depending on where the other one is. The modes from {@link #SCREEN} on calculate new colors where both pictures are.<br><br>
 *
 * The specification of the font format wants these calculations in linear light, but no renderer does that, and emojis are made for the normal colors of websites. So this uses them directly, like browsers do.
 */
enum BlendMode {

    CLEAR(Part.NOTHING, Part.NOTHING),
    SOURCE(Part.ALL, Part.NOTHING),
    BACKDROP(Part.NOTHING, Part.ALL),
    SOURCE_OVER(Part.ALL, Part.OUTSIDE),
    BACKDROP_OVER(Part.OUTSIDE, Part.ALL),
    SOURCE_IN(Part.INSIDE, Part.NOTHING),
    BACKDROP_IN(Part.NOTHING, Part.INSIDE),
    SOURCE_OUT(Part.OUTSIDE, Part.NOTHING),
    BACKDROP_OUT(Part.NOTHING, Part.OUTSIDE),
    SOURCE_ATOP(Part.INSIDE, Part.OUTSIDE),
    BACKDROP_ATOP(Part.OUTSIDE, Part.INSIDE),
    XOR(Part.OUTSIDE, Part.OUTSIDE),
    PLUS(Part.ALL, Part.ALL),
    SCREEN((backdrop, source) -> backdrop + source - (backdrop * source)),
    OVERLAY((backdrop, source) -> hardLight(source, backdrop)),
    DARKEN(Math::min),
    LIGHTEN(Math::max),
    COLOR_DODGE((backdrop, source) -> (backdrop <= 0.0F) ? 0.0F : ((source >= 1.0F) ? 1.0F : Math.min(1.0F, backdrop / (1.0F - source)))),
    COLOR_BURN((backdrop, source) -> (backdrop >= 1.0F) ? 1.0F : ((source <= 0.0F) ? 0.0F : (1.0F - Math.min(1.0F, (1.0F - backdrop) / source)))),
    HARD_LIGHT(BlendMode::hardLight),
    SOFT_LIGHT(BlendMode::softLight),
    DIFFERENCE((backdrop, source) -> Math.abs(backdrop - source)),
    EXCLUSION((backdrop, source) -> backdrop + source - (2.0F * backdrop * source)),
    MULTIPLY((backdrop, source) -> backdrop * source),
    HUE((backdrop, source, result) -> {
        setSaturation(source, getSaturation(backdrop), result);
        setLuminosity(result, getLuminosity(backdrop), result);
    }),
    SATURATION((backdrop, source, result) -> {
        setSaturation(backdrop, getSaturation(source), result);
        setLuminosity(result, getLuminosity(backdrop), result);
    }),
    COLOR((backdrop, source, result) -> setLuminosity(source, getLuminosity(backdrop), result)),
    LUMINOSITY((backdrop, source, result) -> setLuminosity(backdrop, getLuminosity(source), result));

    private static final BlendMode[] VALUES = values();

    private final Part sourcePart;
    private final Part backdropPart;
    /** Calculates every color channel on its own. */
    @Nullable
    private final ChannelFunction channels;
    /** Calculates all color channels together. */
    @Nullable
    private final ColorFunction colors;

    BlendMode(@NotNull Part sourcePart, @NotNull Part backdropPart) {
        this(sourcePart, backdropPart, null, null);
    }

    BlendMode(@NotNull ChannelFunction channels) {
        this(Part.ALL, Part.ALL, channels, null);
    }

    BlendMode(@NotNull ColorFunction colors) {
        this(Part.ALL, Part.ALL, null, colors);
    }

    BlendMode(@NotNull Part sourcePart, @NotNull Part backdropPart, @Nullable ChannelFunction channels, @Nullable ColorFunction colors) {
        this.sourcePart = sourcePart;
        this.backdropPart = backdropPart;
        this.channels = channels;
        this.colors = colors;
    }

    /**
     * Returns NULL if the format has no mode with this number.
     */
    @Nullable
    static BlendMode byNumber(int number) {
        return ((number >= 0) && (number < VALUES.length)) ? VALUES[number] : null;
    }

    /**
     * If the result can be visible where only the source is.
     */
    boolean showsSourceAlone() {
        return (this.sourcePart == Part.ALL) || (this.sourcePart == Part.OUTSIDE);
    }

    /**
     * If the result can be visible where only the backdrop is.
     */
    boolean showsBackdropAlone() {
        return (this.backdropPart == Part.ALL) || (this.backdropPart == Part.OUTSIDE);
    }

    /**
     * Replaces a row of the backdrop with the combined colors.
     */
    void blend(int @NotNull [] backdrop, int @NotNull [] source, int start, int end) {
        if (this.channels != null) {
            blendChannels(backdrop, source, start, end, this.channels);
        } else if (this.colors != null) {
            blendColors(backdrop, source, start, end, this.colors);
        } else {
            for (int i = start; i < end; i++) {
                int sourceAlpha = source[i] >>> 24;
                int backdropAlpha = backdrop[i] >>> 24;
                backdrop[i] = Pixels.add(Pixels.scale(source[i], this.sourcePart.get(backdropAlpha)), Pixels.scale(backdrop[i], this.backdropPart.get(sourceAlpha)));
            }
        }
    }

    private static void blendChannels(int[] backdrop, int[] source, int start, int end, ChannelFunction function) {
        for (int i = start; i < end; i++) {
            int below = backdrop[i];
            int above = source[i];
            // Without one of the pictures, there is nothing to calculate
            if (((below >>> 24) == 0) || ((above >>> 24) == 0)) {
                backdrop[i] = below | above;
                continue;
            }
            float belowAlpha = below >>> 24;
            float aboveAlpha = above >>> 24;
            int red = blendChannel((below >> 16) & 0xFF, belowAlpha, (above >> 16) & 0xFF, aboveAlpha, function);
            int green = blendChannel((below >> 8) & 0xFF, belowAlpha, (above >> 8) & 0xFF, aboveAlpha, function);
            int blue = blendChannel(below & 0xFF, belowAlpha, above & 0xFF, aboveAlpha, function);
            backdrop[i] = createPixel(below >>> 24, above >>> 24, red, green, blue);
        }
    }

    private static int blendChannel(int below, float belowAlpha, int above, float aboveAlpha, ChannelFunction function) {
        return mix(below, belowAlpha, above, aboveAlpha, function.blend(below / belowAlpha, above / aboveAlpha));
    }

    private static void blendColors(int[] backdrop, int[] source, int start, int end, ColorFunction function) {
        float[] belowColor = new float[3];
        float[] aboveColor = new float[3];
        float[] blended = new float[3];
        int[] result = new int[3];
        for (int i = start; i < end; i++) {
            int below = backdrop[i];
            int above = source[i];
            if (((below >>> 24) == 0) || ((above >>> 24) == 0)) {
                backdrop[i] = below | above;
                continue;
            }
            float belowAlpha = below >>> 24;
            float aboveAlpha = above >>> 24;
            for (int channel = 0; channel < 3; channel++) {
                int shift = 16 - (channel * 8);
                belowColor[channel] = ((below >> shift) & 0xFF) / belowAlpha;
                aboveColor[channel] = ((above >> shift) & 0xFF) / aboveAlpha;
            }
            function.blend(belowColor, aboveColor, blended);
            for (int channel = 0; channel < 3; channel++) {
                int shift = 16 - (channel * 8);
                result[channel] = mix((below >> shift) & 0xFF, belowAlpha, (above >> shift) & 0xFF, aboveAlpha, blended[channel]);
            }
            backdrop[i] = createPixel(below >>> 24, above >>> 24, result[0], result[1], result[2]);
        }
    }

    /**
     * Uses the calculated color where both pictures are, and their own colors where only one of them is.
     */
    private static int mix(int below, float belowAlpha, int above, float aboveAlpha, float blended) {
        return (int) ((((above * (255.0F - belowAlpha)) + (below * (255.0F - aboveAlpha)) + (belowAlpha * aboveAlpha * blended)) / 255.0F) + 0.5F);
    }

    private static int createPixel(int belowAlpha, int aboveAlpha, int red, int green, int blue) {
        int alpha = belowAlpha + aboveAlpha - Pixels.divide(belowAlpha * aboveAlpha);
        // Rounding must never make a channel larger than the alpha
        return (alpha << 24) | (Math.min(alpha, red) << 16) | (Math.min(alpha, green) << 8) | Math.min(alpha, blue);
    }

    private static float hardLight(float backdrop, float source) {
        if (source <= 0.5F) return backdrop * 2.0F * source;
        float screen = (2.0F * source) - 1.0F;
        return backdrop + screen - (backdrop * screen);
    }

    private static float softLight(float backdrop, float source) {
        if (source <= 0.5F) return backdrop - ((1.0F - (2.0F * source)) * backdrop * (1.0F - backdrop));
        float light = (backdrop <= 0.25F) ? ((((16.0F * backdrop) - 12.0F) * backdrop) + 4.0F) * backdrop : (float) Math.sqrt(backdrop);
        return backdrop + (((2.0F * source) - 1.0F) * (light - backdrop));
    }

    // ---------------------------------------- Hue, Saturation and Luminosity ----------------------------------------

    private static float getLuminosity(float[] color) {
        return (0.3F * color[0]) + (0.59F * color[1]) + (0.11F * color[2]);
    }

    private static float getSaturation(float[] color) {
        return max(color) - min(color);
    }

    private static void setSaturation(float[] color, float saturation, float[] result) {
        float min = min(color);
        float range = max(color) - min;
        for (int i = 0; i < 3; i++) {
            result[i] = (range > 0.0F) ? (((color[i] - min) * saturation) / range) : 0.0F;
        }
    }

    /**
     * Colors that would get too bright or too dark for the range lose a bit of their saturation instead.
     */
    private static void setLuminosity(float[] color, float luminosity, float[] result) {
        float difference = luminosity - getLuminosity(color);
        for (int i = 0; i < 3; i++) {
            result[i] = color[i] + difference;
        }
        float min = min(result);
        float max = max(result);
        for (int i = 0; i < 3; i++) {
            if (min < 0.0F) result[i] = luminosity + (((result[i] - luminosity) * luminosity) / (luminosity - min));
            if (max > 1.0F) result[i] = luminosity + (((result[i] - luminosity) * (1.0F - luminosity)) / (max - luminosity));
        }
    }

    private static float min(float[] color) {
        return Math.min(color[0], Math.min(color[1], color[2]));
    }

    private static float max(float[] color) {
        return Math.max(color[0], Math.max(color[1], color[2]));
    }

    /**
     * Which part of a picture stays visible, compared to where the other one is.
     */
    private enum Part {

        NOTHING,
        ALL,
        INSIDE,
        OUTSIDE;

        /**
         * @param otherAlpha how visible the other picture is
         */
        private int get(int otherAlpha) {
            return switch (this) {
                case NOTHING -> 0;
                case ALL -> 255;
                case INSIDE -> otherAlpha;
                case OUTSIDE -> 255 - otherAlpha;
            };
        }

    }

    @FunctionalInterface
    private interface ChannelFunction {

        /**
         * Both values are from 0 to 1 and don't have premultiplied alpha.
         */
        float blend(float backdrop, float source);

    }

    @FunctionalInterface
    private interface ColorFunction {

        void blend(float[] backdrop, float[] source, float[] result);

    }

}
