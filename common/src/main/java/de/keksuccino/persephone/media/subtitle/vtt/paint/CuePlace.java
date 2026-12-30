package de.keksuccino.persephone.media.subtitle.vtt.paint;

import de.keksuccino.persephone.media.subtitle.vtt.layout.CueBox;
import de.keksuccino.persephone.media.subtitle.vtt.layout.LineBox;
import org.jetbrains.annotations.NotNull;

/**
 * Turns positions in the lines of a cue into positions on the canvas. <b>Along</b> means the direction of the line, and <b>across</b> is the distance to its top edge. Vertical lines are turned by 90 degrees clockwise, so their top edge is on the right.
 *
 * @param x The left edge of the cue on the canvas, in pixels.
 */
record CuePlace(@NotNull CueBox box, int x, int y) {

    /**
     * @param along Relative to the left edge of the cue, or to the top edge for vertical text, in pixels.
     * @return Left, top, right and bottom on the canvas. All edges are rounded, so neighbors have no gap between them.
     */
    int @NotNull [] getRectangle(@NotNull LineBox line, double along, double alongEnd, int across, int acrossEnd) {
        int start = (int) Math.round(along);
        int end = (int) Math.round(alongEnd);
        int offset = this.box.getLineOffset(line);
        if (!this.box.isVertical()) return new int[] {this.x + start, this.y + offset + across, this.x + end, this.y + offset + acrossEnd};
        int right = this.x + offset + line.height();
        return new int[] {right - acrossEnd, this.y + start, right - across, this.y + end};
    }

    /**
     * Makes the matrix for a shape whose origin is at a position in a line.
     *
     * @param turns If the shape turns together with its line. Doesn't matter for horizontal text.
     * @param scaleX From the units of the shape to pixels.
     */
    void setMatrix(@NotNull LineBox line, double along, double across, boolean turns, double scaleX, double scaleY, double @NotNull [] matrix) {
        double x = scaleX * 64.0;
        double y = scaleY * 64.0;
        int offset = this.box.getLineOffset(line);
        boolean vertical = this.box.isVertical();
        boolean turned = vertical && turns;
        matrix[0] = turned ? 0.0 : x;
        matrix[1] = turned ? -y : 0.0;
        matrix[2] = (vertical ? (this.x + offset + line.height() - across) : (this.x + along)) * 64.0;
        matrix[3] = turned ? x : 0.0;
        matrix[4] = turned ? 0.0 : y;
        matrix[5] = (vertical ? (this.y + along) : (this.y + offset + across)) * 64.0;
        matrix[6] = 0.0;
        matrix[7] = 0.0;
        matrix[8] = 1.0;
    }

}
