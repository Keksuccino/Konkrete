package de.keksuccino.persephone.media.subtitle.vtt;

import de.keksuccino.persephone.media.subtitle.raster.Canvas;
import de.keksuccino.persephone.media.subtitle.vtt.css.CueStyle;
import de.keksuccino.persephone.media.subtitle.vtt.file.VttCue;
import de.keksuccino.persephone.media.subtitle.vtt.layout.PlacedCue;
import de.keksuccino.persephone.media.subtitle.vtt.paint.CuePainter;
import de.keksuccino.persephone.media.subtitle.vtt.paint.CuePicture;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A cue that is on the screen, with everything that got calculated for it.
 */
final class VisibleCue {

    private final PlacedCue placed;
    private CueStyle[] styles;
    /** From when until when the {@link #styles} are right, in milliseconds. */
    private long stylesStart;
    private long stylesEnd;
    /** NULL if the look has changed since the last frame. */
    @Nullable
    private CuePicture picture;
    /** The place that the picture got made for. */
    private int pictureX;
    private int pictureY;

    VisibleCue(@NotNull PlacedCue placed) {
        this.placed = placed;
    }

    @NotNull
    VttCue getCue() {
        return this.placed.getCue();
    }

    /**
     * Goes on with the next part of the same cue. Its text counts the time with the same clock, so the styles stay right until they would have changed anyway.
     */
    void continueWith(@NotNull VttCue next) {
        this.placed.continueWith(next);
    }

    @NotNull
    PlacedCue getPlaced() {
        return this.placed;
    }

    /**
     * Changes how everything looks. It must not change the size of anything.
     *
     * @param start From when until when this is right, in milliseconds.
     */
    void setStyles(@NotNull CueStyle @NotNull [] styles, long start, long end) {
        this.styles = styles;
        this.stylesStart = start;
        this.stylesEnd = end;
        this.picture = null;
    }

    boolean hasStylesAt(long time) {
        return (time >= this.stylesStart) && (time < this.stylesEnd);
    }

    /**
     * When the styles change the next time, in milliseconds.
     */
    long getStylesEnd() {
        return this.stylesEnd;
    }

    /**
     * Makes the picture if it's not there yet.
     *
     * @param x Position on the canvas in pixels.
     * @param movement The largest distance between this position and the one of {@link #draw}. If the cue moves farther than this between two frames, its picture has to be made again.
     */
    void prepare(@NotNull CuePainter painter, int x, int y, int movement) {
        if ((this.picture != null) && (Math.abs(this.pictureX - x) <= movement) && (Math.abs(this.pictureY - y) <= movement)) {
            this.picture.count();
            return;
        }
        this.pictureX = x;
        this.pictureY = y;
        this.picture = painter.paint(this.placed.getBox(), this.styles, x, y, movement * 2);
    }

    /**
     * Draws the picture. {@link #prepare} has to happen before in the same frame.
     */
    void draw(@NotNull Canvas canvas, int x, int y) {
        if (this.picture != null) this.picture.draw(canvas, x - this.pictureX, y - this.pictureY);
    }

}
