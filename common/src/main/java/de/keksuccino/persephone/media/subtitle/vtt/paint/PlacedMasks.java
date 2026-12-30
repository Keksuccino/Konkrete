package de.keksuccino.persephone.media.subtitle.vtt.paint;

import de.keksuccino.persephone.media.subtitle.glyph.SegmentMasks;
import org.jetbrains.annotations.NotNull;

/**
 * The masks of some shapes that belong together, and where they are on the canvas in pixels.
 */
record PlacedMasks(@NotNull SegmentMasks masks, int x, int y) {
}
