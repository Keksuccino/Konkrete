package de.keksuccino.persephone.media.subtitle.vtt.css;

import org.jetbrains.annotations.NotNull;
import java.util.List;

/**
 * A background that goes from one color to others along a straight line ({@code linear-gradient}).
 *
 * @param angle Where the line goes, in radians and clockwise. 0 is up. Only counts if there is no corner.
 * @param cornerX If the line goes to a corner: 1 for the right side, -1 for the left one. 0 if it doesn't go to a corner.
 * @param cornerY 1 for the bottom, -1 for the top.
 * @param stops At least two, in their order along the line.
 * @param repeats If it starts again behind the last stop.
 */
public record Gradient(double angle, int cornerX, int cornerY, @NotNull List<Stop> stops, boolean repeats) {

    /**
     * A place with a certain color. Its distance from the start of the line is a part of the length of the line plus some pixels. The part is NaN if the place isn't given, so it's in the middle between its neighbors.
     */
    public record Stop(@NotNull CssColor color, double part, double pixels) {
    }

}
