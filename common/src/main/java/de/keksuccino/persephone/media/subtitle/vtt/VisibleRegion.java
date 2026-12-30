package de.keksuccino.persephone.media.subtitle.vtt;

import de.keksuccino.persephone.media.subtitle.raster.Canvas;
import de.keksuccino.persephone.media.subtitle.vtt.css.CueStyle;
import de.keksuccino.persephone.media.subtitle.vtt.css.Viewport;
import de.keksuccino.persephone.media.subtitle.vtt.file.VttRegion;
import de.keksuccino.persephone.media.subtitle.vtt.layout.CuePlacer;
import de.keksuccino.persephone.media.subtitle.vtt.paint.CuePainter;
import org.jetbrains.annotations.NotNull;
import java.util.ArrayList;
import java.util.List;

/**
 * A region with its cues. The newest cue is at the bottom, and the ones before it are above it. The box of the region is only as high as its cues, but its bottom edge always stays at the same place. If the cues need more lines than the region has, the
 * oldest text disappears at the top.<br><br>
 *
 * In a region that scrolls, a new cue comes in from below and pushes the others up.
 */
final class VisibleRegion {

    /** How long it takes until a new cue is at its place, in milliseconds. */
    private static final long SCROLL_TIME = 433L;
    /**
     * The height that a line needs at least, relative to the normal size of the text in a browser. The specification has 6 and 5 percent of the height of the video for them. That's only enough for some fonts, so others make the region higher.
     * Otherwise, the first line would be cut off.
     */
    private static final double MIN_LINE_HEIGHT = 6.0 / 5.0;

    private final VttRegion region;
    private final CueStyle style;
    /** The rectangle that the region has if all lines are used, in pixels of the canvas. */
    private final int left;
    private final int right;
    private final int bottom;
    private final int maxHeight;
    /** From the top to the bottom. */
    private final List<Entry> entries = new ArrayList<>();
    /** How far the cues still have to scroll up, in pixels. {@link #prepare} sets it. */
    private int scroll;

    /**
     * @param lineHeight The height of a line of text without a style sheet, in pixels.
     * @param viewport The area that all cues of the video get placed in.
     * @param x The position of this area on the canvas.
     */
    VisibleRegion(@NotNull VttRegion region, @NotNull CueStyle style, int lineHeight, @NotNull Viewport viewport, int x, int y) {
        this.region = region;
        this.style = style;
        double width = (region.width() * viewport.width()) / 100.0;
        double start = (region.viewportX() * viewport.width() / 100.0) - (region.anchorX() * width / 100.0);
        this.left = x + (int) Math.round(start);
        this.right = x + (int) Math.round(start + width);
        double height = region.lines() * Math.max(lineHeight, viewport.getFontSize() * MIN_LINE_HEIGHT);
        double top = (region.viewportY() * viewport.height() / 100.0) - (region.anchorY() * height / 100.0);
        this.maxHeight = (int) Math.round(Math.min(height, Integer.MAX_VALUE / 4));
        this.bottom = y + (int) Math.round(top + height);
    }

    @NotNull
    CueStyle getStyle() {
        return this.style;
    }

    /**
     * The area that the cues of the region get placed in.
     */
    @NotNull
    Viewport getViewport() {
        return new Viewport(this.right - this.left, this.maxHeight);
    }

    void add(@NotNull VisibleCue cue) {
        this.entries.add(new Entry(cue, this.region.scrollsUp() && !this.entries.isEmpty(), cue.getCue().getStartTime()));
    }

    void remove(@NotNull VisibleCue cue) {
        this.entries.removeIf(entry -> entry.cue == cue);
    }

    boolean isEmpty() {
        return this.entries.isEmpty();
    }

    private int getContentHeight() {
        int height = 0;
        for (Entry entry : this.entries) height += entry.getHeight();
        return height;
    }

    /**
     * Keeps other cues away from the box of the region.
     *
     * @param x The position of the area of the placer on the canvas.
     */
    void reserve(@NotNull CuePlacer placer, int x, int y) {
        placer.add(this.left - x, this.bottom - Math.min(this.maxHeight, this.getContentHeight()) - y, this.right - x, this.bottom - y);
    }

    /**
     * How far the cues still have to scroll at a time, in pixels. That's never more than the height of the region, also if a new cue is higher.
     */
    private int findScroll(long time) {
        double scroll = 0.0;
        for (Entry entry : this.entries) {
            long passed = time - entry.start;
            if (entry.scrolls && (passed >= 0L) && (passed < SCROLL_TIME)) scroll += entry.getHeight() * (1.0 - ease((double) passed / SCROLL_TIME));
        }
        return (int) Math.round(Math.min(scroll, this.maxHeight));
    }

    /**
     * How long the region stays the same after a time if no cue gets added or removed. The given time itself while it scrolls.
     */
    long getUnchangedUntil(long time) {
        for (Entry entry : this.entries) {
            if (entry.scrolls && (time >= entry.start) && (time < (entry.start + SCROLL_TIME))) return time;
        }
        return Long.MAX_VALUE;
    }

    /**
     * The timing function {@code ease} of CSS, which is what transitions use: a Bézier curve from (0, 0) to (1, 1) with the control points (0.25, 0.1) and (0.25, 1).
     *
     * @param x How much of the time has passed, from 0 to 1.
     * @return How much of the way is done.
     */
    static double ease(double x) {
        double low = 0.0;
        double high = 1.0;
        for (int i = 0; i < 20; i++) {
            double middle = (low + high) / 2.0;
            if (bezier(middle, 0.25, 0.25) < x) {
                low = middle;
            } else {
                high = middle;
            }
        }
        return bezier(low, 0.1, 1.0);
    }

    private static double bezier(double position, double first, double second) {
        double rest = 1.0 - position;
        return (3.0 * rest * rest * position * first) + (3.0 * rest * position * position * second) + (position * position * position);
    }

    /**
     * If a cue can be visible.
     *
     * @param bottom Its bottom edge when nothing scrolls, in pixels of the canvas.
     */
    private boolean isInside(int bottom) {
        return (bottom + this.scroll) > (this.bottom - this.maxHeight);
    }

    /**
     * Brings the region to a time, and makes the pictures of all cues that are visible.
     */
    void prepare(@NotNull CuePainter painter, long time) {
        this.scroll = this.findScroll(time);
        int y = this.bottom;
        for (int i = this.entries.size() - 1; (i >= 0) && this.isInside(y); i--) {
            Entry entry = this.entries.get(i);
            y -= entry.getHeight();
            entry.y = y;
            entry.cue.prepare(painter, this.left + entry.cue.getPlaced().getX(), y, this.maxHeight);
        }
    }

    /**
     * Draws the box of the region and the part of its cues that is in it. {@link #prepare} has to happen before in the same frame.
     */
    void draw(@NotNull CuePainter painter, @NotNull Canvas canvas) {
        int opacity = (int) Math.round(this.style.opacity * 255.0);
        int top = this.bottom - Math.min(this.maxHeight, this.getContentHeight() - this.scroll);
        if ((opacity <= 0) || (top >= this.bottom)) return;
        if (opacity < 255) canvas.beginGroup();
        painter.paintArea(this.style, this.left, top, this.right, this.bottom).draw(canvas, 0, 0);
        canvas.setClip(this.left, top, this.right, this.bottom);
        int y = this.bottom;
        for (int i = this.entries.size() - 1; (i >= 0) && this.isInside(y); i--) {
            Entry entry = this.entries.get(i);
            y = entry.y;
            entry.cue.draw(canvas, this.left + entry.cue.getPlaced().getX(), y + this.scroll);
        }
        canvas.clearClip();
        painter.paintOutline(this.style, this.left, top, this.right, this.bottom).draw(canvas, 0, 0);
        if (opacity < 255) canvas.endGroup(opacity);
    }

    /**
     * A cue at its place in the region.
     */
    private static final class Entry {

        private final VisibleCue cue;
        /** If it comes in from below. The first cue of a region never does. */
        private final boolean scrolls;
        /** When it started, in milliseconds. The cue itself can get replaced by its next part, which starts later. */
        private final long start;
        /** The top edge on the canvas when nothing scrolls. */
        private int y;

        private Entry(@NotNull VisibleCue cue, boolean scrolls, long start) {
            this.cue = cue;
            this.scrolls = scrolls;
            this.start = start;
        }

        private int getHeight() {
            return this.cue.getPlaced().getBox().getHeight();
        }

    }

}
