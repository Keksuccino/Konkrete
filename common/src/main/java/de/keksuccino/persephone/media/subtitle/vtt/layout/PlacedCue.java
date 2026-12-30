package de.keksuccino.persephone.media.subtitle.vtt.layout;

import de.keksuccino.persephone.media.subtitle.vtt.file.VttCue;
import org.jetbrains.annotations.NotNull;

/**
 * A cue with its layout and its place. It keeps the place as long as the cue is visible, also if there is enough space for a better one later. Otherwise text would jump while somebody reads it.
 */
public final class PlacedCue {

    private VttCue cue;
    private final CueBox box;
    /** Relative to the area that the cue belongs to, in pixels. */
    int x;
    int y;
    /** If there is no space for it, so it doesn't get shown. */
    boolean hidden;

    /**
     * @param position Where the cue is in the direction of its lines. {@link CuePlacer} decides about the other direction.
     */
    PlacedCue(@NotNull VttCue cue, @NotNull CueBox box, int position) {
        this.cue = cue;
        this.box = box;
        if (box.isVertical()) {
            this.y = position;
        } else {
            this.x = position;
        }
    }

    @NotNull
    public VttCue getCue() {
        return this.cue;
    }

    /**
     * Goes on with the next part of the same cue, see {@link VttCue#isContinuedBy(VttCue)}.
     */
    public void continueWith(@NotNull VttCue next) {
        this.cue = next;
    }

    @NotNull
    public CueBox getBox() {
        return this.box;
    }

    /**
     * Position of the left edge in the area of the cue, in pixels.
     */
    public int getX() {
        return this.x;
    }

    public int getY() {
        return this.y;
    }

    /**
     * If there is something to draw.
     */
    public boolean isVisible() {
        return !this.hidden && !this.box.isEmpty();
    }

}
