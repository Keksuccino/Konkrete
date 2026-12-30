package de.keksuccino.persephone.media.subtitle.vtt.paint;

import de.keksuccino.persephone.media.subtitle.glyph.SegmentMasks;
import de.keksuccino.persephone.media.subtitle.raster.Canvas;
import de.keksuccino.persephone.media.subtitle.raster.Mask;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/**
 * Everything that has to get drawn for a cue, from the back to the front. {@link CuePainter} makes it. It stays the same until the look or the place of the cue changes, so drawing a frame only means to go through this list.
 */
public final class CuePicture {

    private final List<Step> steps = new ArrayList<>();
    private final List<SegmentMasks> masks = new ArrayList<>();
    private final FrameBudget budget;
    /** Left, top, right and bottom of everything in the groups that are open, with the innermost one first. */
    private final ArrayDeque<int[]> groups = new ArrayDeque<>(0);
    /** What drawing all steps costs, see {@link FrameBudget#getCost(int, int)}. */
    private long cost;
    private boolean tooLarge;

    /**
     * @param budget Everything that gets added counts for the current frame.
     */
    CuePicture(@NotNull FrameBudget budget) {
        this.budget = budget;
    }

    /**
     * Has to happen before a layer of the masks gets drawn with {@link #addMask}.
     *
     * @return False if there isn't enough memory for them. Then the cue can't get drawn at all.
     */
    boolean addMasks(@NotNull SegmentMasks masks) {
        if (this.tooLarge) return false;
        if (!this.budget.accept(masks)) {
            this.discard();
            return false;
        }
        this.masks.add(masks);
        return true;
    }

    private void discard() {
        this.tooLarge = true;
        this.steps.clear();
        this.masks.clear();
        this.budget.release(this.cost);
        this.cost = 0L;
    }

    /**
     * If the cue needs too much memory or time, so nothing of it gets drawn. Everything that gets added after that does nothing.
     */
    boolean isTooLarge() {
        return this.tooLarge;
    }

    /**
     * Has to happen in every frame that shows the cue, apart from the one that made the picture. The cue disappears if it doesn't fit into the budget anymore.
     */
    public void count() {
        long cost = this.cost;
        this.cost = 0L;
        if (!this.addCost(cost)) return;
        for (int i = 0; i < this.masks.size(); i++) {
            if (this.budget.accept(this.masks.get(i))) continue;
            this.discard();
            return;
        }
    }

    private boolean addCost(long cost) {
        if (this.tooLarge) return false;
        if (!this.budget.accept(cost)) {
            this.discard();
            return false;
        }
        this.cost += cost;
        return true;
    }

    /**
     * If there is space for many rectangles that are only decoration. Has to get asked before adding them, because a cue with too many doesn't get drawn at all.
     *
     * @param width The size of one of them, in pixels.
     */
    boolean canDecorate(long count, int width, int height) {
        return !this.tooLarge && this.budget.isAffordable(count * this.budget.getCost(width, height));
    }

    /**
     * @param width The size of what the step draws, in pixels.
     */
    private void add(int width, int height, @NotNull Step step) {
        if (this.addCost(this.budget.getCost(width, height))) this.steps.add(step);
    }

    private void growGroup(int left, int top, int right, int bottom) {
        int[] group = this.groups.peek();
        if (group == null) return;
        group[0] = Math.min(group[0], left);
        group[1] = Math.min(group[1], top);
        group[2] = Math.max(group[2], right);
        group[3] = Math.max(group[3], bottom);
    }

    /**
     * @param color 0xAARRGGBB. Nothing happens if it's invisible.
     */
    void addRectangle(int left, int top, int right, int bottom, int color) {
        if (((color >>> 24) == 0) || (left >= right) || (top >= bottom)) return;
        int canvasColor = toCanvasColor(color);
        this.growGroup(left, top, right, bottom);
        this.add(right - left, bottom - top, (canvas, x, y) -> canvas.drawRectangle(left + x, top + y, right + x, bottom + y, canvasColor));
    }

    /**
     * @param masks The ones that the layer belongs to. {@link #addMasks} has to know them already.
     * @param layer NULL if there is nothing to draw.
     */
    void addMask(@NotNull PlacedMasks masks, @Nullable SegmentMasks.Layer layer, int color) {
        if ((layer == null) || ((color >>> 24) == 0)) return;
        int layerX = masks.x() + layer.x();
        int layerY = masks.y() + layer.y();
        int canvasColor = toCanvasColor(color);
        Mask mask = layer.mask();
        this.growGroup(layerX + mask.getX(), layerY + mask.getY(), layerX + mask.getX() + mask.getWidth(), layerY + mask.getY() + mask.getHeight());
        this.add(mask.getWidth(), mask.getHeight(), (canvas, x, y) -> canvas.draw(mask, layerX + x, layerY + y, canvasColor));
    }

    /**
     * Everything until {@link #endGroup} gets drawn together, and gets transparent together after that.
     */
    void beginGroup() {
        this.groups.push(new int[] {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE});
        this.add(0, 0, (canvas, x, y) -> canvas.beginGroup());
    }

    /**
     * @param opacity From 0 to 255.
     */
    void endGroup(int opacity) {
        int[] group = this.groups.pop();
        boolean empty = group[0] >= group[2];
        // The group around it contains everything of this one
        if (!empty) this.growGroup(group[0], group[1], group[2], group[3]);
        this.add(empty ? 0 : (group[2] - group[0]), empty ? 0 : (group[3] - group[1]), (canvas, x, y) -> canvas.endGroup(opacity));
    }

    /**
     * The canvas has red and blue the other way around.
     */
    private static int toCanvasColor(int color) {
        return (color & 0xFF00FF00) | ((color >>> 16) & 0xFF) | ((color & 0xFF) << 16);
    }

    /**
     * @param x Moves everything to the right, in pixels.
     */
    public void draw(@NotNull Canvas canvas, int x, int y) {
        for (int i = 0; i < this.steps.size(); i++) this.steps.get(i).draw(canvas, x, y);
    }

    @FunctionalInterface
    private interface Step {

        void draw(@NotNull Canvas canvas, int x, int y);

    }

}
