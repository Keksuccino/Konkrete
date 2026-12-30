package de.keksuccino.persephone.media.subtitle.vtt.paint;

import de.keksuccino.persephone.media.subtitle.vtt.css.CueStyle;
import de.keksuccino.persephone.media.subtitle.vtt.css.Gradient;
import org.jetbrains.annotations.NotNull;
import java.util.Arrays;
import java.util.List;

/**
 * Fills the area behind an element with a color and a gradient. The canvas only knows rectangles with a single color, so gradients consist of many small ones that don't overlap. If a frame has too many of them, only the color is there.
 */
final class BackgroundPainter {

    /** How many different colors a gradient has if it's neither horizontal nor vertical. More would need too many rectangles. */
    private static final double DIAGONAL_STEPS = 96.0;

    private BackgroundPainter() {
    }

    /**
     * @param area Left, top, right and bottom in pixels of the canvas.
     * @param complete The area that a gradient belongs to. If an element has several lines, that's the one of all of them behind each other, so every line shows a part of the gradient.
     * @param width The size of the canvas.
     * @param padding How far outside of the canvas something still has to get drawn.
     */
    static void paint(int @NotNull [] area, int @NotNull [] complete, @NotNull CueStyle style, int width, int height, int padding, @NotNull CuePicture picture) {
        picture.addRectangle(area[0], area[1], area[2], area[3], style.backgroundColor.resolve(style.color));
        Gradient gradient = style.backgroundGradient;
        if ((gradient == null) || (area[0] >= area[2]) || (area[1] >= area[3])) return;
        int left = Math.max(area[0], -padding);
        int top = Math.max(area[1], -padding);
        int right = Math.min(area[2], width + padding);
        int bottom = Math.min(area[3], height + padding);
        if ((left < right) && (top < bottom)) paint(gradient, complete, left, top, right, bottom, style.color, picture);
    }

    private static void paint(@NotNull Gradient gradient, int @NotNull [] complete, int left, int top, int right, int bottom, int textColor, @NotNull CuePicture picture) {
        double width = complete[2] - complete[0];
        double height = complete[3] - complete[1];
        double x = Math.sin(gradient.angle());
        double y = -Math.cos(gradient.angle());
        if (gradient.cornerX() != 0) {
            // The color in the middle connects the two other corners
            double diagonal = Math.hypot(width, height);
            x = (gradient.cornerX() * height) / diagonal;
            y = (gradient.cornerY() * width) / diagonal;
        }
        if (Math.abs(x) < 1.0E-9) x = 0.0;
        if (Math.abs(y) < 1.0E-9) y = 0.0;
        double length = (Math.abs(width * x) + Math.abs(height * y));
        double[] places = findPlaces(gradient.stops(), length);
        int[] colors = gradient.stops().stream().mapToInt(stop -> stop.color().resolve(textColor)).toArray();
        double step = ((x == 0.0) || (y == 0.0)) ? 0.0 : (length / DIAGONAL_STEPS);
        // All rows of a horizontal gradient are the same
        int rowHeight = (y == 0.0) ? (bottom - top) : 1;
        // How many rectangles a row can have at most
        int columns = (x == 0.0) ? 1 : ((step > 0.0) ? Math.min(right - left, (int) (((right - left) * Math.abs(x)) / step) + 2) : (right - left));
        if (!picture.canDecorate((long) columns * ((bottom - top) / rowHeight), (right - left) / columns, rowHeight)) return;
        for (int row = top; row < bottom; row += rowHeight) {
            double start = (length / 2.0) + ((left + 0.5 - complete[0] - (width / 2.0)) * x) + ((row + 0.5 - complete[1] - (height / 2.0)) * y);
            if (x == 0.0) {
                picture.addRectangle(left, row, right, row + 1, getColor(places, colors, start, gradient.repeats()));
                continue;
            }
            int runStart = left;
            int runColor = 0;
            int column = left;
            while (column < right) {
                double place = start + ((column - left) * x);
                int next = column + 1;
                if (step > 0.0) {
                    double number = Math.floor(place / step);
                    // Everything up to the end of the step has the same color, so nobody has to look at the pixels in between
                    double end = ((((x > 0.0) ? (number + 1.0) : number) * step) - start) / x;
                    next = Math.max(next, left + (int) Math.min(right - left, end));
                    place = (number + 0.5) * step;
                }
                int color = getColor(places, colors, place, gradient.repeats());
                if (color != runColor) {
                    picture.addRectangle(runStart, row, column, row + rowHeight, runColor);
                    runStart = column;
                    runColor = color;
                }
                column = next;
            }
            picture.addRectangle(runStart, row, right, row + rowHeight, runColor);
        }
    }

    /**
     * Finds the places of all colors, in pixels from the start of the line.
     */
    private static double @NotNull [] findPlaces(@NotNull List<Gradient.Stop> stops, double length) {
        double[] places = new double[stops.size()];
        int last = places.length - 1;
        double largest = Double.NEGATIVE_INFINITY;
        for (int i = 0; i <= last; i++) {
            Gradient.Stop stop = stops.get(i);
            places[i] = (stop.part() * length) + stop.pixels();
            if (Double.isNaN(places[i]) && (i == 0)) places[i] = 0.0;
            if (Double.isNaN(places[i]) && (i == last)) places[i] = length;
            // No color can come before the one in front of it
            if (!Double.isNaN(places[i])) places[i] = largest = Math.max(largest, places[i]);
        }
        for (int i = 1; i < last; i++) {
            if (!Double.isNaN(places[i])) continue;
            int next = i;
            while (Double.isNaN(places[next])) next++;
            // All the ones without a place get the same distance
            places[i] = places[i - 1] + ((places[next] - places[i - 1]) / (next - i + 1));
        }
        return places;
    }

    private static int getColor(double @NotNull [] places, int @NotNull [] colors, double place, boolean repeats) {
        int last = places.length - 1;
        double length = places[last] - places[0];
        if (repeats && (length > 0.0)) place = places[0] + (place - places[0]) - (Math.floor((place - places[0]) / length) * length);
        if (place <= places[0]) return colors[0];
        if (place >= places[last]) return colors[last];
        int next = Arrays.binarySearch(places, place);
        next = (next < 0) ? (-next - 1) : next;
        // Several colors can be at the same place, so the search can end at any of them
        while (places[next - 1] >= place) next--;
        return mix(colors[next - 1], colors[next], (place - places[next - 1]) / (places[next] - places[next - 1]));
    }

    /**
     * Mixes two colors by how much light they really give, so a transparent color has no influence on the hue.
     */
    private static int mix(int first, int second, double part) {
        double firstAlpha = (first >>> 24) * (1.0 - part);
        double secondAlpha = (second >>> 24) * part;
        double alpha = firstAlpha + secondAlpha;
        if (alpha <= 0.0) return 0;
        int color = (int) Math.round(alpha) << 24;
        for (int shift = 0; shift < 24; shift += 8) {
            color |= (int) Math.round(((((first >>> shift) & 0xFF) * firstAlpha) + (((second >>> shift) & 0xFF) * secondAlpha)) / alpha) << shift;
        }
        return color;
    }

}
