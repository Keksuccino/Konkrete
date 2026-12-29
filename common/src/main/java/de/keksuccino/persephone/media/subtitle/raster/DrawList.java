package de.keksuccino.persephone.media.subtitle.raster;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Arrays;

/**
 * Remembers what gets drawn, from the back to the front, without drawing it. Two lists with the same entries give the same picture, because the entries know the version of their masks.
 */
final class DrawList {

    /** Positions of the numbers of an entry. The visible rectangle comes first, with right and bottom outside of it. */
    static final int LEFT = 0;
    static final int TOP = 1;
    static final int RIGHT = 2;
    static final int BOTTOM = 3;
    /** Where the top left corner of the mask is on the canvas. */
    static final int MASK_X = 4;
    static final int MASK_Y = 5;
    static final int MASK_VERSION = 6;
    static final int COLOR = 7;
    /** The same for the mask that cuts the other one. */
    static final int CLIP_X = 8;
    static final int CLIP_Y = 9;
    static final int CLIP_VERSION = 10;
    /** 1 if only the parts outside of the clip mask are visible. */
    static final int CLIP_INVERSE = 11;
    /** How many numbers an entry has. */
    static final int SIZE = 12;

    int count;
    int[] values = new int[16 * SIZE];
    /** Two for every entry: the mask, which is null for a solid rectangle, and the clip mask, which is null if there isn't one. */
    Mask[] masks = new Mask[16 * 2];

    void clear() {
        Arrays.fill(this.masks, 0, this.count * 2, null);
        this.count = 0;
    }

    /**
     * Adds an entry. Its visible rectangle must not be empty, and has to be completely inside of its mask and its clip mask, because {@link RegionDrawer} reads them without checking that. This also
     * counts for an inverse clip mask: {@link Canvas} adds what is visible around it as entries without a clip mask.
     */
    void add(int left, int top, int right, int bottom, @Nullable Mask mask, int maskX, int maskY, int color, @Nullable Mask clip, int clipX, int clipY, boolean inverse) {
        int offset = this.reserve();
        int[] values = this.values;
        values[offset + LEFT] = left;
        values[offset + TOP] = top;
        values[offset + RIGHT] = right;
        values[offset + BOTTOM] = bottom;
        values[offset + MASK_X] = maskX;
        values[offset + MASK_Y] = maskY;
        values[offset + MASK_VERSION] = (mask != null) ? mask.version : 0;
        values[offset + COLOR] = color;
        values[offset + CLIP_X] = clipX;
        values[offset + CLIP_Y] = clipY;
        values[offset + CLIP_VERSION] = (clip != null) ? clip.version : 0;
        values[offset + CLIP_INVERSE] = inverse ? 1 : 0;
        this.masks[this.count * 2] = mask;
        this.masks[(this.count * 2) + 1] = clip;
        this.count++;
    }

    /**
     * Replaces everything with the parts of another list that are visible in a rectangle.
     */
    void setPart(@NotNull DrawList source, int left, int top, int right, int bottom) {
        this.clear();
        for (int i = 0; i < source.count; i++) {
            int offset = i * SIZE;
            int partLeft = Math.max(left, source.values[offset + LEFT]);
            int partTop = Math.max(top, source.values[offset + TOP]);
            int partRight = Math.min(right, source.values[offset + RIGHT]);
            int partBottom = Math.min(bottom, source.values[offset + BOTTOM]);
            if ((partLeft >= partRight) || (partTop >= partBottom)) continue;
            int target = this.reserve();
            System.arraycopy(source.values, offset, this.values, target, SIZE);
            this.values[target + LEFT] = partLeft;
            this.values[target + TOP] = partTop;
            this.values[target + RIGHT] = partRight;
            this.values[target + BOTTOM] = partBottom;
            this.masks[this.count * 2] = source.masks[i * 2];
            this.masks[(this.count * 2) + 1] = source.masks[(i * 2) + 1];
            this.count++;
        }
    }

    /**
     * Makes space for one more entry.
     *
     * @return Where its numbers belong.
     */
    private int reserve() {
        int offset = this.count * SIZE;
        if (offset == this.values.length) {
            this.values = Arrays.copyOf(this.values, offset * 2);
            this.masks = Arrays.copyOf(this.masks, this.masks.length * 2);
        }
        return offset;
    }

    boolean isSame(@NotNull DrawList other) {
        if ((this.count != other.count) || !Arrays.equals(this.values, 0, this.count * SIZE, other.values, 0, this.count * SIZE)) return false;
        for (int i = 0; i < (this.count * 2); i++) {
            if (this.masks[i] != other.masks[i]) return false;
        }
        return true;
    }

}
