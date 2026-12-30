package de.keksuccino.persephone.media.subtitle.glyph;

import de.keksuccino.persephone.media.subtitle.raster.Mask;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The finished masks of a segment. They can get shared with other segments and with the masks of single glyphs, so nobody is allowed to change them.
 */
public final class SegmentMasks {

    /** The text itself. Null if there is none, like for the others. */
    @Nullable
    public Layer text;
    @Nullable
    public Layer border;
    @Nullable
    public Layer shadow;

    /**
     * How much memory it needs that isn't shared.
     */
    long getMemorySize() {
        return getMemorySize(this.text) + getMemorySize(this.border) + getMemorySize(this.shadow);
    }

    private static long getMemorySize(@Nullable Layer layer) {
        return ((layer == null) || layer.shared) ? 0 : layer.mask.getMemorySize();
    }

    /**
     * A mask and how far it has to be moved relative to the position of the segment, in pixels.
     *
     * @param shared If the mask also belongs to something else.
     */
    public record Layer(@NotNull Mask mask, int x, int y, boolean shared) {
    }

}
