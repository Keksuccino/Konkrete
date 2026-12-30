package de.keksuccino.persephone.media.subtitle.raster;

import de.keksuccino.persephone.media.util.ByteAccess;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Arrays;

/**
 * Draws the pixels of a region.<br><br>
 *
 * It goes through the rows from top to bottom, and draws all entries of the list that touch a row before the next one starts. That way, everything happens in the small buffer of {@link PixelBlender}, which always is in the fastest cache. The
 * memory of the image, which can be as large as the screen, only gets written once at the end of each row, no matter how many layers there are.
 */
final class RegionDrawer {

    private final PixelBlender blender = new PixelBlender();
    /** For every row the last entry that starts in it, or -1. {@link #next} has the other ones, from the back to the front of the list. */
    private int[] startingEntries = new int[0];
    private int[] next = new int[0];
    /** The entries that touch the current row, in the order of the list. */
    private int[] active = new int[0];
    private int activeCount;
    /** The coverage of a row after cutting it with a clip mask. */
    private byte[] cut = new byte[0];

    /**
     * @param list All entries have to be completely inside of the region.
     * @param left Where the first pixel is on the canvas.
     * @param pixels Gets overwritten row by row, without gaps.
     */
    void draw(@NotNull DrawList list, int left, int top, int width, int height, int @NotNull [] pixels) {
        this.sortByFirstRow(list, top, height);
        if (this.cut.length < (width + Mask.SPARE_BYTES)) this.cut = new byte[width + Mask.SPARE_BYTES];
        this.activeCount = 0;
        for (int row = 0; row < height; row++) {
            this.activate(this.startingEntries[row]);
            if (this.activeCount == 0) {
                Arrays.fill(pixels, row * width, (row + 1) * width, 0);
                continue;
            }
            int y = top + row;
            this.blender.begin(width);
            int count = 0;
            for (int i = 0; i < this.activeCount; i++) {
                int entry = this.active[i];
                this.drawRow(list, entry, left, y);
                if (list.values[(entry * DrawList.SIZE) + DrawList.BOTTOM] > (y + 1)) this.active[count++] = entry;
            }
            this.activeCount = count;
            this.blender.finish(pixels, row * width, width);
        }
    }

    private void sortByFirstRow(DrawList list, int top, int height) {
        if (this.startingEntries.length < height) this.startingEntries = new int[height];
        if (this.next.length < list.count) {
            this.next = new int[list.values.length / DrawList.SIZE];
            this.active = new int[this.next.length];
        }
        Arrays.fill(this.startingEntries, 0, height, -1);
        for (int entry = 0; entry < list.count; entry++) {
            int row = list.values[(entry * DrawList.SIZE) + DrawList.TOP] - top;
            this.next[entry] = this.startingEntries[row];
            this.startingEntries[row] = entry;
        }
    }

    /**
     * Adds all entries that start in a row to the active ones, at the places where they belong in the order of the list. Broken subtitles can have hundreds of thousands in a single row, so no entry must get moved more than once.
     *
     * @param entry The last one, or -1 if there is none.
     */
    private void activate(int entry) {
        int old = this.activeCount - 1;
        for (int added = entry; added >= 0; added = this.next[added]) this.activeCount++;
        // Both are sorted, so this merges them from the end to the start
        for (int target = this.activeCount - 1; entry >= 0; target--) {
            if ((old >= 0) && (this.active[old] > entry)) {
                this.active[target] = this.active[old--];
            } else {
                this.active[target] = entry;
                entry = this.next[entry];
            }
        }
    }

    /**
     * Draws one row of an entry.
     *
     * @param originX Where the row of the blender starts on the canvas.
     */
    private void drawRow(DrawList list, int entry, int originX, int y) {
        int[] values = list.values;
        int offset = entry * DrawList.SIZE;
        int left = values[offset + DrawList.LEFT];
        int width = values[offset + DrawList.RIGHT] - left;
        int color = values[offset + DrawList.COLOR];
        int start = left - originX;
        Mask mask = list.masks[entry * 2];
        if (mask == DrawList.GROUP_START) {
            this.blender.beginGroup(start, start + width);
            return;
        }
        if (mask == DrawList.GROUP_END) {
            this.blender.endGroup(start, start + width, color >>> 24);
            return;
        }
        Mask clip = list.masks[(entry * 2) + 1];
        int source = (mask != null) ? getPosition(mask, left - values[offset + DrawList.MASK_X], y - values[offset + DrawList.MASK_Y]) : 0;
        if (clip != null) {
            int clipSource = getPosition(clip, left - values[offset + DrawList.CLIP_X], y - values[offset + DrawList.CLIP_Y]);
            cut(mask, source, clip, clipSource, values[offset + DrawList.CLIP_INVERSE] != 0, this.cut, width);
            this.blender.draw(start, width, color, this.cut, 0);
        } else if (mask != null) {
            this.blender.draw(start, width, color, mask.data, source);
        } else {
            this.blender.drawSolid(start, start + width, color);
        }
    }

    private static int getPosition(Mask mask, int x, int y) {
        return (y * mask.stride) + x;
    }

    /**
     * Multiplies a row of a mask with a row of a clip mask.
     */
    private static void cut(@Nullable Mask mask, int source, Mask clip, int clipSource, boolean inverse, byte[] target, int width) {
        long inversion = inverse ? -1L : 0L;
        for (int x = 0; x < width; x += 8) {
            long coverage = (mask != null) ? (long) ByteAccess.LONGS.get(mask.data, source + x) : -1L;
            ByteAccess.LONGS.set(target, x, PixelLanes.multiply(coverage, (long) ByteAccess.LONGS.get(clip.data, clipSource + x) ^ inversion));
        }
    }

}
