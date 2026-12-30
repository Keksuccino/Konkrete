package de.keksuccino.persephone.media.subtitle.ass.script;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Moves an event through a box: the text comes in over one edge until it's at its normal place, stays there for a while, and leaves over the opposite edge. How far it has to move depends on the size
 * of the finished text, so tags can't do this. Only simple formats like Timed Text have it, see {@link AssScript#AssScript(java.util.List, int, int)}. Scripts have an {@link AssEffect} instead, which
 * moves with a fixed speed over the whole screen.<br><br>
 *
 * All times are milliseconds since the start of the event. They can be negative if the movement started before the event. To leave out one of the movements, both of its times have to be the start or
 * the end of the event. The event needs a position and a clip that is the same box, because this only moves it.
 *
 * @param direction Where the text moves to, both when it comes in and when it leaves.
 * @param left Left edge of the box in units of the script, like the other edges.
 * @param inStart When the text starts to come in. It's invisible before that.
 * @param inEnd When the text is at its normal place.
 * @param outStart When the text starts to leave.
 * @param outEnd When the text is completely outside of the box again.
 */
public record AssMarquee(@NotNull Direction direction, int left, int top, int right, int bottom, int inStart, int inEnd, int outStart, int outEnd) {

    /**
     * Reads what {@link #toField()} has written.
     *
     * @return NULL if the field is empty.
     */
    @Nullable
    static AssMarquee parse(byte @NotNull [] data, int start, int end) {
        if (start == end) return null;
        int[] numbers = new int[9];
        int position = start;
        for (int i = 0; i < numbers.length; i++) {
            numbers[i] = NumberReader.parseInt(data, position, end, 10);
            while ((position < end) && (data[position] != ';')) position++;
            position++;
        }
        return new AssMarquee(Direction.VALUES[numbers[0]], numbers[1], numbers[2], numbers[3], numbers[4], numbers[5], numbers[6], numbers[7], numbers[8]);
    }

    /**
     * The content of the Effect field of an event, which is how the events store it until they become visible.
     */
    @NotNull
    String toField() {
        return this.direction.ordinal() + ";" + this.left + ";" + this.top + ";" + this.right + ";" + this.bottom + ";" + this.inStart + ";" + this.inEnd + ";" + this.outStart + ";" + this.outEnd;
    }

    public enum Direction {

        UP,
        LEFT,
        DOWN,
        RIGHT;

        private static final Direction[] VALUES = values();

    }

}
