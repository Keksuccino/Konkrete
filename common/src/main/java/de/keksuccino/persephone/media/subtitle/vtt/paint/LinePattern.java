package de.keksuccino.persephone.media.subtitle.vtt.paint;

import de.keksuccino.persephone.media.subtitle.vtt.css.LineStyle;
import org.jetbrains.annotations.NotNull;
import java.util.ArrayList;
import java.util.List;

/**
 * Splits lines into the parts that dotted, dashed and wavy lines consist of. The gaps get a bit larger or smaller, so that a line always starts and ends with a complete part. Only the last wave can be cut off.
 */
final class LinePattern {

    private LinePattern() {
    }

    /**
     * @param start Where the complete line starts, in pixels.
     * @param visibleStart Nothing before this is needed. Lines can be extremely long, but a screen can't.
     * @return The start and the end of every part.
     */
    @NotNull
    static List<double[]> split(@NotNull LineStyle style, double start, double end, double thickness, double visibleStart, double visibleEnd) {
        double length = end - start;
        List<double[]> parts = new ArrayList<>();
        double size;
        double distance;
        switch (style) {
            case DOTTED -> {
                size = thickness;
                distance = getDistance(length, size, 2.0 * thickness, false);
            }
            case DASHED -> {
                // Thin lines need longer parts, otherwise nobody could see that they aren't solid
                boolean thin = thickness < 3.0;
                size = (thin ? 3.0 : 2.0) * thickness;
                distance = getDistance(length, size, size + ((thin ? 2.0 : 1.0) * thickness), true);
            }
            case WAVY -> {
                size = MaskPainter.getWaveLength(thickness);
                distance = size;
            }
            default -> {
                size = length;
                distance = Double.POSITIVE_INFINITY;
            }
        }
        if (Double.isInfinite(distance)) {
            double partStart = Math.max(start, visibleStart);
            double partEnd = Math.min(end, visibleEnd);
            if (partStart < partEnd) parts.add(new double[] {partStart, partEnd});
            return parts;
        }
        double tolerance = distance / 1000.0;
        for (double i = Math.max(0.0, Math.floor((visibleStart - start) / distance)); ; i++) {
            double partStart = start + (i * distance);
            if ((partStart >= visibleEnd) || ((partStart + tolerance) >= end)) return parts;
            parts.add(new double[] {partStart, Math.min(partStart + size, end)});
        }
    }

    /**
     * The distance between the starts of two parts, as close as possible to the wanted one.
     *
     * @param rounds If the gaps can also get smaller. Otherwise they only grow.
     * @return Infinite if there is no space for a gap, so the line is solid.
     */
    private static double getDistance(double length, double size, double wanted, boolean rounds) {
        double count = (length - size) / wanted;
        count = rounds ? Math.rint(count) : Math.floor(count);
        return (count < 1.0) ? Double.POSITIVE_INFINITY : ((length - size) / count);
    }

}
