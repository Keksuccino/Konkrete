package de.keksuccino.persephone.rendering.font.color;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The colors of a gradient, by their position. They get calculated once and stored in a table, because every pixel needs one.
 */
final class ColorLine {

    /** Larger than the number of pixels that nearly all gradients have at the largest size, and of the steps between two colors. */
    private static final int SIZE = 512;
    private static final int LAST = SIZE - 1;
    static final int MEMORY_SIZE = SIZE * Integer.BYTES;

    /** With premultiplied alpha. The first one is for everything in front of the start, because the start itself can have another color. */
    private final int[] colors = new int[SIZE + 1];
    private final Extend extend;
    private final double start;
    private final double factor;

    /**
     * @param offsets where the colors are, in ascending order
     * @param stops the ARGB colors, without premultiplied alpha
     */
    private ColorLine(float @NotNull [] offsets, int @NotNull [] stops, @NotNull Extend extend) {
        this.extend = extend;
        this.start = offsets[0];
        double range = offsets[offsets.length - 1] - this.start;
        this.factor = 1.0 / Math.max(range, ColorBrush.TINY);
        this.colors[0] = Pixels.premultiply(stops[0]);
        // If several colors have the same place, the first one of them counts up to there, and the last one from there on
        int next = 1;
        for (int i = 0; i < LAST; i++) {
            double offset = this.start + ((range * i) / LAST);
            while ((next < offsets.length) && (offsets[next] <= offset)) next++;
            this.colors[i + 1] = (next == offsets.length) ? Pixels.premultiply(stops[next - 1]) : mix(stops[next - 1], stops[next], (offset - offsets[next - 1]) / (offsets[next] - offsets[next - 1]));
        }
        int last = offsets.length - 1;
        // Patterns that repeat themselves start again there, so the last one of several colors is never visible
        while ((extend != Extend.PAD) && (offsets[last - 1] == offsets[last])) last--;
        this.colors[SIZE] = Pixels.premultiply(stops[last]);
    }

    /**
     * @return NULL if nothing would be visible
     */
    @Nullable
    static ColorLine create(float @NotNull [] offsets, int @NotNull [] stops, @NotNull Extend extend) {
        if (offsets.length == 0) return null;
        if (offsets.length == 1) return new ColorLine(offsets, stops, Extend.PAD);
        // A pattern without a length can't repeat itself
        if ((extend != Extend.PAD) && (offsets[0] == offsets[offsets.length - 1])) return null;
        return new ColorLine(offsets, stops, extend);
    }

    /**
     * Mixes the colors before their alpha gets applied. The specification wants it the other way around and in linear light, but emojis are made for browsers and SVG, which do it like this.
     */
    private static int mix(int first, int second, double part) {
        double alpha = mixChannel(first, second, 24, part);
        int result = (int) Math.rint(alpha) << 24;
        for (int shift = 0; shift < 24; shift += 8) {
            result |= (int) Math.rint(mixChannel(first, second, shift, part) * alpha / 255.0) << shift;
        }
        return result;
    }

    private static double mixChannel(int first, int second, int shift, double part) {
        int from = (first >>> shift) & 0xFF;
        return from + ((((second >>> shift) & 0xFF) - from) * part);
    }

    boolean isPadded() {
        return this.extend == Extend.PAD;
    }

    int getColor(double position) {
        position = (position - this.start) * this.factor;
        if (this.extend == Extend.REPEAT) {
            position -= Math.floor(position);
        } else if (this.extend == Extend.REFLECT) {
            position = Math.abs(position - (2.0 * Math.rint(position * 0.5)));
        }
        return this.colors[(int) Math.clamp((position * LAST) + 1.5, 0.0, SIZE)];
    }

    /**
     * What is outside of the first and the last color, in the order of the numbers in the font.
     */
    enum Extend {

        PAD,
        REPEAT,
        REFLECT

    }

}
