package de.keksuccino.persephone.media.subtitle.ass.script;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A line of dialogue, a sign, or a part of one. It never changes. While an event is visible, {@link AssEvents} always gives the same object for it, so it's a good key for caches.<br><br>
 *
 * There is one exception: if the end was unknown and a new packet tells it, the event gets a new object. Caches treat it like another event then.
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
    @Nullable
    private final AssMarquee marquee;
    /** The array that contains the text. */
    private final byte[] data;
    private final int textStart;
    private final int textEnd;
    @Nullable
    private AssLine line;

    AssEvent(@NotNull AssScript script, long start, long duration, int layer, int readOrder, @NotNull AssStyle style, int marginLeft, int marginRight, int marginVertical, @Nullable AssEffect effect, @Nullable AssMarquee marquee, byte @NotNull [] data, int textStart, int textEnd) {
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
        this.marquee = marquee;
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
     * In milliseconds, always greater than 0. The event isn't visible anymore when it's over. If its end is unknown, it lasts until the next event starts, or for more than three weeks as long as
     * there is no next one.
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
     * How far the text stays away from the left edge, in units of the script. This also limits how wide lines can get. 0 if the margin of the style counts. That's the style at the end of the text,
     * which isn't always {@link #getStyle()}, because {@code \r} can change it.
     */
    public int getMarginLeft() {
        return this.marginLeft;
    }

    /**
     * How far the text stays away from the right edge, in units of the script. 0 if the margin of the style counts, see {@link #getMarginLeft()}.
     */
    public int getMarginRight() {
        return this.marginRight;
    }

    /**
     * How far the text stays away from the bottom or top edge, in units of the script. The alignment decides which one it is, and text in the middle has no such margin. 0 if the margin of the style
     * counts, see {@link #getMarginLeft()}.
     */
    public int getMarginVertical() {
        return this.marginVertical;
    }

    @Nullable
    public AssEffect getEffect() {
        return this.effect;
    }

    /**
     * Only events of simple formats can have it, never the ones of a script file.
     */
    @Nullable
    public AssMarquee getMarquee() {
        return this.marquee;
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
