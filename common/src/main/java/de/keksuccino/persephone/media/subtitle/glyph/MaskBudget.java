package de.keksuccino.persephone.media.subtitle.glyph;

import de.keksuccino.persephone.media.subtitle.raster.Mask;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;

/**
 * Limits how much memory the masks of all visible subtitles need together. The caches can't do that, because subtitles hold their masks as long as they are visible. Normal scripts never get close to the limit. It's for broken ones that show
 * hundreds of shapes at once that all are as large as the screen.
 */
public final class MaskBudget {

    private final long maxSize;
    /** Everything that got counted in this frame. Many events can share a mask. */
    private final Set<Mask> counted = Collections.newSetFromMap(new IdentityHashMap<>());
    private long size;

    /**
     * @param maxSize In bytes.
     */
    public MaskBudget(long maxSize) {
        this.maxSize = maxSize;
    }

    /**
     * Starts counting from the beginning. All visible masks have to get counted again after that.
     */
    public void nextFrame() {
        this.counted.clear();
        this.size = 0;
    }

    /**
     * Counts the masks of a segment.
     *
     * @return False if they don't fit anymore. Then they must not be kept.
     */
    public boolean accept(@NotNull SegmentMasks masks) {
        long before = this.size;
        boolean addsText = this.count(masks.text);
        boolean addsBorder = this.count(masks.border);
        boolean addsShadow = this.count(masks.shadow);
        if (this.size <= this.maxSize) return true;
        this.size = before;
        if (addsText) this.counted.remove(masks.text.mask());
        if (addsBorder) this.counted.remove(masks.border.mask());
        if (addsShadow) this.counted.remove(masks.shadow.mask());
        return false;
    }

    /**
     * @return False if there is nothing to count, or if something else has the same mask.
     */
    private boolean count(@Nullable SegmentMasks.Layer layer) {
        if ((layer == null) || !this.counted.add(layer.mask())) return false;
        this.size += layer.mask().getMemorySize();
        return true;
    }

}
