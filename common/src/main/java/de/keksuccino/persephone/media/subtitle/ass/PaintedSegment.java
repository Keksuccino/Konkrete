package de.keksuccino.persephone.media.subtitle.ass;

import org.jetbrains.annotations.Nullable;

/**
 * A segment that is ready to get drawn: its masks, where they are, and their colors.
 */
final class PaintedSegment {

    /** If {@link #masks} belong to the current shape and place of the segment. */
    boolean hasMasks;
    /** Null if there is nothing to draw. */
    @Nullable
    SegmentMasks masks;
    int x;
    int y;
    /** Decided about the masks. */
    final SegmentFilter filter = new SegmentFilter();
    /** The left edge of the outlines in 1/64 pixels of the screen. Only for {@link KaraokeType#FILL}. */
    int leftEdge;

    /** Colors for the canvas, where an alpha of 0 is invisible. */
    int textColor;
    int borderColor;
    int shadowColor;
    /** The color at the right of {@link #fillEdge}, if there are two of them. */
    int unsungColor;
    boolean partlySung;
    int fillEdge;

    boolean isVisible() {
        return ((this.textColor | this.borderColor | this.shadowColor) >>> 24) != 0 || (this.partlySung && ((this.unsungColor >>> 24) != 0));
    }

}
