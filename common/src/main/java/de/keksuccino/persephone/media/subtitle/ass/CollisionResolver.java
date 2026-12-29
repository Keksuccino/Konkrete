package de.keksuccino.persephone.media.subtitle.ass;

import org.jetbrains.annotations.NotNull;
import java.util.Arrays;
import java.util.List;

/**
 * Moves dialogue that would cover other dialogue of the same layer. The first event stays where the script wants it, and the next ones get stacked on top of it, or below it for text that isn't at the bottom. As long as an event is
 * visible, it never moves again, also when the ones that were in its way disappear.
 */
final class CollisionResolver {

    /** The places that are taken: left, top, right and bottom of every box, sorted by their top. */
    private int[] taken = new int[64];
    private int takenCount;

    /**
     * Sets {@link VisibleEvent#shift} for all events.
     *
     * @param events In the order they get drawn.
     */
    void resolve(@NotNull List<VisibleEvent> events) {
        int start = 0;
        for (int end = 1; end <= events.size(); end++) {
            if ((end < events.size()) && (events.get(end).event.getLayer() == events.get(start).event.getLayer())) continue;
            this.resolveLayer(events, start, end);
            start = end;
        }
    }

    private void resolveLayer(@NotNull List<VisibleEvent> events, int start, int end) {
        this.takenCount = 0;
        for (int i = start; i < end; i++) {
            VisibleEvent event = events.get(i);
            if (canCollide(event) && event.isSettled) this.keepPlace(event);
        }
        for (int i = start; i < end; i++) {
            VisibleEvent event = events.get(i);
            if (!canCollide(event)) {
                event.shift = 0;
            } else if (!event.isSettled) {
                this.findPlace(event);
            }
        }
    }

    private static boolean canCollide(@NotNull VisibleEvent event) {
        return !event.isEmpty() && event.state.avoidsCollisions && (event.placement.boxWidth != 0) && (event.placement.boxHeight != 0);
    }

    /**
     * Lets an event stay at its place, except when its height has changed or something else is there already.
     */
    private void keepPlace(@NotNull VisibleEvent event) {
        int left = event.settledLeft;
        int top = event.settledTop;
        int right = left + event.settledWidth;
        int bottom = top + event.settledHeight;
        event.isSettled = event.settledHeight == event.placement.boxHeight;
        for (int i = 0; i < this.takenCount; i++) {
            if (this.isInTheWay(i, left, top, right, bottom)) event.isSettled = false;
        }
        if (!event.isSettled) return;
        this.take(left, top, right, bottom);
        event.shift = top - event.placement.boxTop;
    }

    private void findPlace(@NotNull VisibleEvent event) {
        EventPlacement placement = event.placement;
        int left = placement.boxLeft;
        int top = placement.boxTop;
        int right = left + placement.boxWidth;
        int bottom = top + placement.boxHeight;
        int shift = 0;
        boolean movesUp = event.state.alignment <= 3;
        for (int i = 0; i < this.takenCount; i++) {
            // In the direction of the movement, so it never reaches a box again that it has passed already
            int box = movesUp ? (this.takenCount - 1 - i) : i;
            if (this.isInTheWay(box, left, top + shift, right, bottom + shift)) shift = movesUp ? (this.taken[(box * 4) + 1] - bottom) : (this.taken[(box * 4) + 3] - top);
        }
        this.take(left, top + shift, right, bottom + shift);
        event.shift = shift;
        // Boxes with a negative height are possible for broken scripts, and nothing can settle there
        event.isSettled = placement.boxHeight > 0;
        event.settledLeft = left;
        event.settledTop = top + shift;
        event.settledWidth = placement.boxWidth;
        event.settledHeight = placement.boxHeight;
    }

    private boolean isInTheWay(int box, int left, int top, int right, int bottom) {
        int index = box * 4;
        return (left < this.taken[index + 2]) && (right > this.taken[index]) && (top < this.taken[index + 3]) && (bottom > this.taken[index + 1]);
    }

    /**
     * Inserts a box behind all others with the same or a smaller top.
     */
    private void take(int left, int top, int right, int bottom) {
        if ((this.takenCount * 4) == this.taken.length) this.taken = Arrays.copyOf(this.taken, this.taken.length * 2);
        int index = this.takenCount;
        while ((index > 0) && (this.taken[((index - 1) * 4) + 1] > top)) index--;
        System.arraycopy(this.taken, index * 4, this.taken, (index + 1) * 4, (this.takenCount - index) * 4);
        this.taken[index * 4] = left;
        this.taken[(index * 4) + 1] = top;
        this.taken[(index * 4) + 2] = right;
        this.taken[(index * 4) + 3] = bottom;
        this.takenCount++;
    }

}
