package de.keksuccino.persephone.media.subtitle.ass;

import de.keksuccino.persephone.media.subtitle.glyph.SegmentFilter;
import de.keksuccino.persephone.media.subtitle.glyph.SegmentMasks;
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
    /** Position on the screen in pixels, before collisions move the event. The positions of the {@link #masks} are relative to it. */
    int x;
    int y;
    /** The filter that the masks got made with. As soon as the segment gets another one, they have to get made again. */
    final SegmentFilter filter = new SegmentFilter();
    /** The left edge of the outlines in 1/64 pixels of the screen. Only for {@link KaraokeType#FILL}. */
    int leftEdge;

    /** Colors for the canvas, where an alpha of 0 is invisible. */
    int textColor;
    int borderColor;
    int shadowColor;
    /** The color of the text from {@link #fillEdge} on, only if {@link #partlySung} is true. Everything before it has the {@link #textColor}. */
    int unsungColor;
    /** If the karaoke color is filling the segment right now, so its text has two colors. */
    boolean partlySung;
    /** The column of the screen where the color of the text changes, in pixels. Only set if {@link #partlySung} is true. */
    int fillEdge;

    boolean isVisible() {
        return ((this.textColor | this.borderColor | this.shadowColor) >>> 24) != 0 || (this.partlySung && ((this.unsungColor >>> 24) != 0));
    }

}
