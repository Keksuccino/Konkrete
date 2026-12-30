package de.keksuccino.persephone.media.subtitle.raster;

import de.keksuccino.persephone.media.subtitle.SubtitleImage;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Collects everything that is visible in a frame and turns it into images.<br><br>
 *
 * Usage for every frame: {@link #begin}, then any number of {@link #draw} calls from the back to the front, with the clips that belong to them, then {@link #finish()}. Nothing gets drawn before the end, so the masks must not
 * change until then.<br><br>
 *
 * <b>How it finds the images:</b> {@link RegionFinder} looks where something gets drawn, and splits the canvas into a few rectangles that don't overlap. Every one of them becomes an image. Text at the bottom and a sign at the top are
 * two small images instead of one with the size of the screen.<br><br>
 *
 * <b>How it recognizes what stays the same:</b> every image remembers which masks it consists of, and with which positions, clips and colors. If the next frame has an image at the same place with exactly the same list, it's the same
 * object again, without looking at a single pixel. This works for the same {@link Mask} objects as long as their pixels didn't change. So whoever draws the same thing in many frames should keep its masks.<br><br>
 *
 * <b>How the memory gets reused:</b> the pixels of an image are valid in the frame that returns them and in the next one. The second frame after the last one that returned the image takes its memory for new images. Frames only count
 * if they get drawn. If the caller knows that nothing changed, it doesn't need this class at all and can return its last list again, which stays valid all the time.
 */
public final class Canvas {

    private final RegionFinder regionFinder = new RegionFinder();
    private final RegionDrawer drawer = new RegionDrawer();
    private final PixelPool pool = new PixelPool();
    /** Everything of the current and the last frame. */
    private DrawList list = new DrawList();
    private DrawList lastList = new DrawList();
    /** The images of the current and the last frame. The objects behind the end get reused. */
    private ArrayList<Region> regions = new ArrayList<>();
    private int regionCount;
    private ArrayList<Region> lastRegions = new ArrayList<>();
    private int lastRegionCount;
    @NotNull
    private List<SubtitleImage> images = List.of();
    private long frame;
    private int width;
    private int height;
    /** The clip rectangle, never larger than the canvas. */
    private int clipLeft;
    private int clipTop;
    private int clipRight;
    private int clipBottom;
    @Nullable
    private Mask clipMask;
    private int clipX;
    private int clipY;
    private boolean clipInverse;
    /** The first entries of all groups that are open, with the outermost one first. */
    private int[] groups = new int[4];
    private int groupCount;

    /**
     * Starts a frame. There is no clip at first.
     *
     * @param width Size of the visible area. Nothing outside of it gets drawn.
     */
    public void begin(int width, int height) {
        this.width = Math.max(0, width);
        this.height = Math.max(0, height);
        this.list.clear();
        this.groupCount = 0;
        this.clearClip();
    }

    /**
     * Starts a group: everything until {@link #endGroup} gets drawn together first, and then the result gets blended with an opacity. That's different from drawing every single thing with this opacity, because things that cover each other don't
     * shine through. Groups can be inside of each other. Clips are independent of them.
     */
    public void beginGroup() {
        if (this.groupCount == this.groups.length) this.groups = Arrays.copyOf(this.groups, this.groupCount * 2);
        this.groups[this.groupCount++] = this.list.startGroup();
    }

    /**
     * Ends the last group that is still open. Every group has to be closed before {@link #finish()}.
     *
     * @param opacity From 0 for invisible to 255 for no change.
     */
    public void endGroup(int opacity) {
        this.list.endGroup(this.groups[--this.groupCount], opacity);
    }

    /**
     * Everything that gets drawn after this is only visible in this rectangle, until the clip changes again. The rectangle can be larger than the canvas.<br>
     * This is also the way to draw karaoke: draw the same mask two times with different colors, once with a clip at the left of a column, and once at its right. For a rectangle that hides something, draw what is around it with up to
     * four clips.
     *
     * @param right The first column that isn't visible anymore, like the bottom.
     */
    public void setClip(int left, int top, int right, int bottom) {
        this.clipLeft = Math.max(0, left);
        this.clipTop = Math.max(0, top);
        this.clipRight = Math.min(this.width, right);
        this.clipBottom = Math.min(this.height, bottom);
    }

    /**
     * Everything that gets drawn after this is only visible where the clip mask is, in addition to the rectangle.
     *
     * @param mask Null for no clip mask.
     * @param offsetX Moves the mask.
     * @param inverse If only the parts outside of the mask are visible.
     */
    public void setClipMask(@Nullable Mask mask, int offsetX, int offsetY, boolean inverse) {
        this.clipMask = mask;
        this.clipX = (mask != null) ? (mask.x + offsetX) : 0;
        this.clipY = (mask != null) ? (mask.y + offsetY) : 0;
        this.clipInverse = inverse;
    }

    /**
     * Removes both clips.
     */
    public void clearClip() {
        this.setClip(0, 0, this.width, this.height);
        this.setClipMask(null, 0, 0, false);
    }

    /**
     * Draws a mask with one color on top of everything before.
     *
     * @param offsetX Moves the mask.
     * @param color The lowest byte is red, then green, blue and alpha, where 255 is opaque. Not premultiplied. This is the order of the colors in ASS, but the alpha there is inverted.
     */
    public void draw(@NotNull Mask mask, int offsetX, int offsetY, int color) {
        int x = mask.x + offsetX;
        int y = mask.y + offsetY;
        this.addCut(x, y, x + mask.width, y + mask.height, mask, x, y, color);
    }

    /**
     * Draws a rectangle that is completely filled with one color on top of everything before.
     *
     * @param right The first column that isn't covered anymore, like the bottom.
     * @param color See {@link #draw}.
     */
    public void drawRectangle(int left, int top, int right, int bottom, int color) {
        this.addCut(left, top, right, bottom, null, 0, 0, color);
    }

    /**
     * Adds something to the list, cut by the current clips.
     */
    private void addCut(int left, int top, int right, int bottom, @Nullable Mask mask, int x, int y, int color) {
        left = Math.max(left, this.clipLeft);
        top = Math.max(top, this.clipTop);
        right = Math.min(right, this.clipRight);
        bottom = Math.min(bottom, this.clipBottom);
        Mask clip = this.clipMask;
        if (clip == null) {
            this.add(left, top, right, bottom, mask, x, y, color, null);
            return;
        }
        int innerLeft = Math.max(left, this.clipX);
        int innerTop = Math.max(top, this.clipY);
        int innerRight = Math.min(right, this.clipX + clip.width);
        int innerBottom = Math.min(bottom, this.clipY + clip.height);
        boolean inside = (innerLeft < innerRight) && (innerTop < innerBottom);
        if (inside) this.add(innerLeft, innerTop, innerRight, innerBottom, mask, x, y, color, clip);
        if (!this.clipInverse) return;
        if (!inside) {
            this.add(left, top, right, bottom, mask, x, y, color, null);
            return;
        }
        // Everything around the clip mask stays visible
        this.add(left, top, right, innerTop, mask, x, y, color, null);
        this.add(left, innerTop, innerLeft, innerBottom, mask, x, y, color, null);
        this.add(innerRight, innerTop, right, innerBottom, mask, x, y, color, null);
        this.add(left, innerBottom, right, bottom, mask, x, y, color, null);
    }

    private void add(int left, int top, int right, int bottom, @Nullable Mask mask, int x, int y, int color, @Nullable Mask clip) {
        if ((left >= right) || (top >= bottom) || ((color >>> 24) == 0)) return;
        if (clip != null) {
            this.list.add(left, top, right, bottom, mask, x, y, color, clip, this.clipX, this.clipY, this.clipInverse);
        } else {
            this.list.add(left, top, right, bottom, mask, x, y, color, null, 0, 0, false);
        }
    }

    /**
     * Draws the frame.
     *
     * @return Images that don't overlap. Everything that looks the same as in the last frame is the same object again. The list and the images stay valid until the second call after this one, then their memory gets used again.
     */
    @NotNull
    public List<SubtitleImage> finish() {
        this.frame++;
        if (this.list.isSame(this.lastList)) {
            for (int i = 0; i < this.lastRegionCount; i++) this.lastRegions.get(i).buffer.lastFrame = this.frame;
        } else {
            this.drawRegions();
        }
        this.pool.releaseUnused(this.frame);
        return this.images;
    }

    private void drawRegions() {
        this.regionFinder.find(this.list, this.width, this.height);
        this.regionCount = 0;
        SubtitleImage[] images = new SubtitleImage[this.regionFinder.count];
        for (int i = 0; i < this.regionFinder.count; i++) {
            if (this.regionCount == this.regions.size()) this.regions.add(new Region());
            Region region = this.regions.get(this.regionCount++);
            int[] rectangles = this.regionFinder.regions;
            region.set(this.list, rectangles[i * 4], rectangles[(i * 4) + 1], rectangles[(i * 4) + 2], rectangles[(i * 4) + 3]);
            Region same = this.findSame(region);
            if (same != null) {
                region.image = same.image;
                region.buffer = same.buffer;
                region.buffer.lastFrame = this.frame;
            } else {
                region.draw(this.drawer, this.pool, this.frame);
            }
            images[i] = region.image;
        }
        this.images = List.of(images);
        DrawList list = this.lastList;
        this.lastList = this.list;
        this.list = list;
        ArrayList<Region> regions = this.lastRegions;
        this.lastRegions = this.regions;
        this.regions = regions;
        for (int i = 0; i < this.lastRegionCount; i++) regions.get(i).clear();
        this.lastRegionCount = this.regionCount;
    }

    @Nullable
    private Region findSame(Region region) {
        for (int i = 0; i < this.lastRegionCount; i++) {
            if (this.lastRegions.get(i).isSame(region)) return this.lastRegions.get(i);
        }
        return null;
    }

}
