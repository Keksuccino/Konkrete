package de.keksuccino.persephone.media.subtitle.ass.script;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A line of dialogue, a sign, or a part of one. While an event is visible, {@link AssEvents} always gives the same object for it, so it's a good key for caches. Only the end can change then, if it was unknown.
 */
public final class AssEvent {

    private final AssScript script;
    private final long start;
    private final long duration;
    private final int layer;
    private final int readOrder;
    private final AssStyle style;
    private final int marginLeft;
    private final int marginRight;
    private final int marginVertical;
    @Nullable
    private final AssEffect effect;
    /** The array that contains the text. */
    private final byte[] data;
    private final int textStart;
    private final int textEnd;
    @Nullable
    private AssLine line;

    AssEvent(@NotNull AssScript script, long start, long duration, int layer, int readOrder, @NotNull AssStyle style, int marginLeft, int marginRight, int marginVertical, @Nullable AssEffect effect, byte @NotNull [] data, int textStart, int textEnd) {
        this.script = script;
        this.start = start;
        this.duration = duration;
        this.layer = layer;
        this.readOrder = readOrder;
        this.style = style;
        this.marginLeft = marginLeft;
        this.marginRight = marginRight;
        this.marginVertical = marginVertical;
        this.effect = effect;
        this.data = data;
        this.textStart = textStart;
        this.textEnd = textEnd;
    }

    /**
     * In milliseconds. The event is visible from its start on.
     */
    public long getStart() {
        return this.start;
    }

    /**
     * In milliseconds, always greater than 0. The event isn't visible anymore when it's over.
     */
    public long getDuration() {
        return this.duration;
    }

    /**
     * Events of a higher layer are in front of the ones of a lower layer. Collisions only get avoided inside of the same layer.
     */
    public int getLayer() {
        return this.layer;
    }

    /**
     * Position of the event in the script. In the same layer, events that come later are in front.
     */
    public int getReadOrder() {
        return this.readOrder;
    }

    @NotNull
    public AssStyle getStyle() {
        return this.style;
    }

    /**
     * 0 if the margin of the style counts, like for the other margins. That's the last style of the line, not the one of the event.
     */
    public int getMarginLeft() {
        return this.marginLeft;
    }

    public int getMarginRight() {
        return this.marginRight;
    }

    public int getMarginVertical() {
        return this.marginVertical;
    }

    @Nullable
    public AssEffect getEffect() {
        return this.effect;
    }

    /**
     * The text of the event with its tags. The first call compiles it.
     */
    @NotNull
    public AssLine getLine() {
        if (this.line == null) this.line = LineParser.parse(this.script, this.data, this.textStart, this.textEnd, this.effect);
        return this.line;
    }

}
