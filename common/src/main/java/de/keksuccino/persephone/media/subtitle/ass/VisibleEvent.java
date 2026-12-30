package de.keksuccino.persephone.media.subtitle.ass;

import de.keksuccino.persephone.media.subtitle.ass.script.AssEvent;
import de.keksuccino.persephone.media.subtitle.glyph.ShapeCache;
import org.jetbrains.annotations.NotNull;
import java.util.Arrays;

/**
 * An event while it's visible, with everything that got calculated for it. {@link EventRenderer} updates it for every frame, but only the parts that change. Gets reused for other events.
 */
final class VisibleEvent {

    AssEvent event;
    /** The state of the last update. */
    EventState state = new EventState();
    /** The state of the update before, to find out what has changed. */
    EventState previousState = new EventState();
    /** False until the first update. */
    boolean isUpdated;
    final ShapedLine line = new ShapedLine();
    final LineLayout layout;
    EventPlacement placement = new EventPlacement();
    EventPlacement previousPlacement = new EventPlacement();
    /** One for every segment of the layout. */
    PaintedSegment[] painted = {};

    /** If the event has found its place among the others. Then it stays there until it disappears. */
    boolean isSettled;
    /** How far it got moved down to avoid a collision, in pixels. */
    int shift;

    VisibleEvent(@NotNull ShapeCache shapes) {
        this.layout = new LineLayout(shapes);
    }

    void reset(@NotNull AssEvent event) {
        this.event = event;
        this.isUpdated = false;
        this.isSettled = false;
        this.shift = 0;
    }

    /**
     * Has to be called when the event is over, so the masks don't stay in the memory until another event uses this object.
     */
    void release() {
        for (PaintedSegment painted : this.painted) {
            painted.masks = null;
            painted.hasMasks = false;
        }
    }

    void swapStates() {
        EventState state = this.state;
        this.state = this.previousState;
        this.previousState = state;
    }

    void swapPlacements() {
        EventPlacement placement = this.placement;
        this.placement = this.previousPlacement;
        this.previousPlacement = placement;
    }

    void preparePainted(int count) {
        if (this.painted.length >= count) return;
        int old = this.painted.length;
        this.painted = Arrays.copyOf(this.painted, Math.max(count, old * 2));
        for (int i = old; i < this.painted.length; i++) this.painted[i] = new PaintedSegment();
    }

    /**
     * If the text only consists of tags, so there is nothing to draw. Such an event needs no space, so it never moves others. Its layout, place and masks have old values.
     */
    boolean isEmpty() {
        return this.state.runCount == 0;
    }

}
