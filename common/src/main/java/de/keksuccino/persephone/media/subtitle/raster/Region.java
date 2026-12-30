package de.keksuccino.persephone.media.subtitle.raster;

import de.keksuccino.persephone.media.subtitle.SubtitleImage;
import org.jetbrains.annotations.NotNull;

/**
 * A rectangle of the canvas that becomes one image, with everything that gets drawn in it.
 */
final class Region {

    private final DrawList list = new DrawList();
    private int left;
    private int top;
    private int right;
    private int bottom;
    SubtitleImage image;
    PixelPool.Buffer buffer;

    /**
     * Takes everything out of a list that is inside of a rectangle, and gets as small as possible. There has to be something in it.
     */
    void set(@NotNull DrawList source, int left, int top, int right, int bottom) {
        this.list.setPart(source, left, top, right, bottom);
        this.left = right;
        this.top = bottom;
        this.right = left;
        this.bottom = top;
        int[] values = this.list.values;
        boolean hasGroups = false;
        for (int i = 0; i < this.list.count; i++) {
            if (this.list.isGroupEdge(i)) {
                hasGroups = true;
                continue;
            }
            int offset = i * DrawList.SIZE;
            this.left = Math.min(this.left, values[offset + DrawList.LEFT]);
            this.top = Math.min(this.top, values[offset + DrawList.TOP]);
            this.right = Math.max(this.right, values[offset + DrawList.RIGHT]);
            this.bottom = Math.max(this.bottom, values[offset + DrawList.BOTTOM]);
        }
        if (hasGroups) this.cutGroups();
    }

    /**
     * A group can be larger than the region, because its other parts are in other regions.
     */
    private void cutGroups() {
        int[] values = this.list.values;
        for (int i = 0; i < this.list.count; i++) {
            if (!this.list.isGroupEdge(i)) continue;
            int offset = i * DrawList.SIZE;
            values[offset + DrawList.LEFT] = Math.max(this.left, values[offset + DrawList.LEFT]);
            values[offset + DrawList.TOP] = Math.max(this.top, values[offset + DrawList.TOP]);
            values[offset + DrawList.RIGHT] = Math.min(this.right, values[offset + DrawList.RIGHT]);
            values[offset + DrawList.BOTTOM] = Math.min(this.bottom, values[offset + DrawList.BOTTOM]);
        }
    }

    /**
     * Forgets everything, so masks and images that nobody else needs don't stay in memory.
     */
    void clear() {
        this.list.clear();
        this.image = null;
        this.buffer = null;
    }

    /**
     * If both have the same image. The list contains the positions of everything, so the rectangle doesn't have to be compared.
     */
    boolean isSame(@NotNull Region other) {
        return this.list.isSame(other.list);
    }

    void draw(@NotNull RegionDrawer drawer, @NotNull PixelPool pool, long frame) {
        int width = this.right - this.left;
        int height = this.bottom - this.top;
        this.buffer = pool.acquire(width * height, frame);
        drawer.draw(this.list, this.left, this.top, width, height, this.buffer.pixels);
        this.image = new SubtitleImage(this.left, this.top, width, height, this.buffer.pixels);
    }

}
