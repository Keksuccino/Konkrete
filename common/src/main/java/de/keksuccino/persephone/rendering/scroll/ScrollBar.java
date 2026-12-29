package de.keksuccino.persephone.rendering.scroll;

import de.keksuccino.persephone.rendering.shape.GuiShapes;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Objects;

/**
 * Knows how far something is scrolled in one direction, and lets the user change that by dragging a grabber. For lists, use a {@link ScrollArea}, which already has a bar for both directions and does
 * everything below on its own.
 *
 * <pre>{@code
 * // In every frame, before the content gets rendered
 * bar.setTrack(x + width - bar.getThickness(), y, height);
 * bar.setContent(height, contentHeight);
 * float contentY = y - bar.getOffset();
 * bar.render(graphics, mouseX, mouseY);
 * }</pre>
 *
 * <p>The bar gets no input on its own. The screen or widget it belongs to has to call {@link #mousePressed(double, double)}, {@link #mouseDragged(double, double)} and {@link #mouseReleased()},
 * otherwise nobody can drag the grabber. For the mouse wheel, it has to call {@link #scrollBy(float)}.</p>
 *
 * <p>The bar does nothing and is invisible while the content fits.</p>
 */
public final class ScrollBar {

    private static final int GRABBER_COLOR = 0x64595B5D;
    private static final int ACTIVE_GRABBER_COLOR = 0x64666868;
    private static final float GRABBER_RADIUS = 6.0F;

    private final Direction direction;
    private float thickness = 5.0F;
    private float grabberLength = 40.0F;
    @NotNull
    private GrabberRenderer grabberRenderer = (graphics, x, y, width, height, active) -> GuiShapes.rect(graphics, x, y, width, height, GRABBER_RADIUS, active ? ACTIVE_GRABBER_COLOR : GRABBER_COLOR);
    private float trackX = 0.0F;
    private float trackY = 0.0F;
    private float trackLength = 0.0F;
    private float offset = 0.0F;
    /** Infinite until the size of the content is known, so an offset that got set before that isn't lost. */
    private float maxOffset = Float.POSITIVE_INFINITY;
    @Nullable
    private Runnable scrollListener = null;
    private boolean grabbed = false;
    /** The position of the mouse and the offset when the grabber got grabbed. */
    private double grabPosition = 0.0D;
    private float grabOffset = 0.0F;

    public ScrollBar(@NotNull Direction direction) {
        this.direction = Objects.requireNonNull(direction);
    }

    // ---------------------------------------- Scrolling ----------------------------------------

    /**
     * Updates how much can get scrolled. The offset stays the same if that's still possible.
     *
     * @param visibleSize how much of the content is visible at the same time
     */
    public void setContent(float visibleSize, float contentSize) {
        this.maxOffset = Math.max(0.0F, contentSize - visibleSize);
        if (this.offset > this.maxOffset) this.setOffset(this.maxOffset);
        if (!this.isScrollable()) this.grabbed = false;
    }

    /**
     * How far the content has to move up or to the left.
     */
    public float getOffset() {
        return this.offset;
    }

    /**
     * Scrolls to a position, see {@link #getOffset()}.
     *
     * @param offset gets limited to what is possible. Before the size of the content is known for the first time, this happens later.
     */
    public void setOffset(float offset) {
        if (Float.isNaN(offset)) return;
        float newOffset = Math.clamp(offset, 0.0F, this.maxOffset);
        if (newOffset == this.offset) return;
        this.offset = newOffset;
        if (this.scrollListener != null) this.scrollListener.run();
    }

    /**
     * Scrolls further by a distance in GUI units, or back if it's negative. Stops at both ends of the content.
     */
    public void scrollBy(float distance) {
        this.setOffset(this.offset + distance);
    }

    /**
     * The offset at the end of the content. 0 if the content fits or its size isn't known yet.
     */
    public float getMaxOffset() {
        return Float.isInfinite(this.maxOffset) ? 0.0F : this.maxOffset;
    }

    public boolean isScrollable() {
        return this.getMaxOffset() > 0.0F;
    }

    /**
     * @param listener gets called every time the offset changed
     */
    public void setScrollListener(@Nullable Runnable listener) {
        this.scrollListener = listener;
    }

    // ---------------------------------------- Look ----------------------------------------

    /**
     * Sets where the grabber moves.
     *
     * @param length the height for vertical bars, the width for horizontal ones
     */
    public void setTrack(float x, float y, float length) {
        this.trackX = x;
        this.trackY = y;
        this.trackLength = length;
    }

    /**
     * @param thickness the width for vertical bars, the height for horizontal ones
     */
    public void setGrabberSize(float thickness, float length) {
        this.thickness = thickness;
        this.grabberLength = length;
    }

    public float getThickness() {
        return this.thickness;
    }

    /**
     * Replaces how the grabber looks, which is a gray rectangle with round corners by default.
     */
    public void setGrabberRenderer(@NotNull GrabberRenderer renderer) {
        this.grabberRenderer = Objects.requireNonNull(renderer);
    }

    public void render(@NotNull GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        if (!this.isScrollable()) return;
        this.grabberRenderer.render(graphics, this.getGrabberX(), this.getGrabberY(), this.getGrabberWidth(), this.getGrabberHeight(), this.grabbed || this.isMouseOverGrabber(mouseX, mouseY));
    }

    private boolean isVertical() {
        return this.direction == Direction.VERTICAL;
    }

    /**
     * How far the grabber can move. It can't if the track isn't longer than the grabber.
     */
    private float getFreeTrackLength() {
        return Math.max(0.0F, this.trackLength - this.grabberLength);
    }

    private float getGrabberOffset() {
        return this.isScrollable() ? (this.getFreeTrackLength() * (this.offset / this.maxOffset)) : 0.0F;
    }

    private float getGrabberX() {
        return this.isVertical() ? this.trackX : (this.trackX + this.getGrabberOffset());
    }

    private float getGrabberY() {
        return this.isVertical() ? (this.trackY + this.getGrabberOffset()) : this.trackY;
    }

    private float getGrabberWidth() {
        return this.isVertical() ? this.thickness : this.grabberLength;
    }

    private float getGrabberHeight() {
        return this.isVertical() ? this.grabberLength : this.thickness;
    }

    // ---------------------------------------- Input ----------------------------------------

    public boolean isMouseOverGrabber(double mouseX, double mouseY) {
        if (!this.isScrollable()) return false;
        float x = this.getGrabberX();
        float y = this.getGrabberY();
        return (mouseX >= x) && (mouseX < (x + this.getGrabberWidth())) && (mouseY >= y) && (mouseY < (y + this.getGrabberHeight()));
    }

    /**
     * If the user drags the grabber right now.
     */
    public boolean isGrabbed() {
        return this.grabbed;
    }

    /**
     * Has to get called when the left mouse button got pressed.
     *
     * @return If the mouse is over the grabber, so nothing else should react to the click.
     */
    public boolean mousePressed(double mouseX, double mouseY) {
        if (!this.isMouseOverGrabber(mouseX, mouseY)) return false;
        this.grabbed = true;
        this.grabPosition = this.isVertical() ? mouseY : mouseX;
        this.grabOffset = this.offset;
        return true;
    }

    /**
     * Has to get called when the mouse moved while its left button is pressed.
     *
     * @return If that moved the grabber.
     */
    public boolean mouseDragged(double mouseX, double mouseY) {
        if (!this.grabbed) return false;
        float freeLength = this.getFreeTrackLength();
        if (freeLength > 0.0F) this.setOffset(this.grabOffset + ((float) ((this.isVertical() ? mouseY : mouseX) - this.grabPosition) / freeLength * this.maxOffset));
        return true;
    }

    /**
     * Has to get called when the left mouse button got released, no matter where the mouse is.
     *
     * @return If the user dragged the grabber until now.
     */
    public boolean mouseReleased() {
        boolean wasGrabbed = this.grabbed;
        this.grabbed = false;
        return wasGrabbed;
    }

    public enum Direction {

        HORIZONTAL,
        VERTICAL

    }

    @FunctionalInterface
    public interface GrabberRenderer {

        /**
         * @param active if the mouse is over the grabber or drags it
         */
        void render(@NotNull GuiGraphicsExtractor graphics, float x, float y, float width, float height, boolean active);

    }

}
