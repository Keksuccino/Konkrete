package de.keksuccino.persephone.rendering.scroll;

import de.keksuccino.persephone.rendering.shape.GuiShapes;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.narration.NarrationTrigger;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.UnmodifiableView;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * Shows entries below each other and scrolls them if they don't fit, with the mouse wheel and with a {@link ScrollBar} for both directions.
 *
 * <pre>{@code
 * ScrollArea area = new ScrollArea(20.0F, 20.0F, 200.0F, 100.0F).setBackgroundColor(0x80000000);
 * area.addEntry(new MyEntry());
 * this.addRenderableWidget(area);
 * }</pre>
 *
 * <p>The area has no colors by default. The content starts at the inner side of the border, which takes up its space even if it has no color, see {@link #setBorder(int, float)}.</p>
 *
 * <p>The outermost 2 GUI units of the content get cut off on every side, so it never covers round corners. Entries should keep at least that much space free at their edges, otherwise a part of them
 * is never visible.</p>
 *
 * <p>Only entries that are visible get rendered. Everything has to happen in the main thread.</p>
 */
public final class ScrollArea implements Renderable, GuiEventListener, NarratableEntry {

    private static final int NO_MOUSE = Integer.MIN_VALUE;
    private static final float CLIP_INSET = 2.0F;
    /** How far a normal mouse wheel scrolls with every notch. */
    private static final float WHEEL_DISTANCE = 50.0F;
    /** The space between a bar and everything around it. */
    private static final float BAR_MARGIN = 2.0F;

    private final ScrollBar verticalBar = new ScrollBar(ScrollBar.Direction.VERTICAL);
    private final ScrollBar horizontalBar = new ScrollBar(ScrollBar.Direction.HORIZONTAL);
    private final List<ScrollAreaEntry> entries = new ArrayList<>();
    private float x;
    private float y;
    private float width;
    private float height;
    private float borderThickness = 1.0F;
    private float cornerRadius = 0.0F;
    private int backgroundColor = 0;
    private int borderColor = 0;
    private boolean barsOutside = false;
    private boolean scrollingEnabled = true;

    public ScrollArea(float x, float y, float width, float height) {
        this.setBounds(x, y, width, height);
    }

    // ---------------------------------------- Bounds ----------------------------------------

    /**
     * Sets where the area is, including its border.
     */
    @NotNull
    public ScrollArea setBounds(float x, float y, float width, float height) {
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
        return this;
    }

    public float getX() {
        return this.x;
    }

    public float getY() {
        return this.y;
    }

    public float getWidth() {
        return this.width;
    }

    public float getHeight() {
        return this.height;
    }

    /** The left edge of the content while it isn't scrolled. */
    public float getInnerX() {
        return this.x + this.borderThickness;
    }

    /** The top of the content while it isn't scrolled. */
    public float getInnerY() {
        return this.y + this.borderThickness;
    }

    /** The space for the content. Entries that are wider than this make the area scroll horizontally. */
    public float getInnerWidth() {
        return Math.max(0.0F, this.width - (this.borderThickness * 2.0F));
    }

    public float getInnerHeight() {
        return Math.max(0.0F, this.height - (this.borderThickness * 2.0F));
    }

    // ---------------------------------------- Look ----------------------------------------

    /**
     * @param argb 0 for no background, like by default
     */
    @NotNull
    public ScrollArea setBackgroundColor(int argb) {
        this.backgroundColor = argb;
        return this;
    }

    /**
     * @param argb 0 for no border, like by default. The content still keeps its space free.
     * @param thickness 1 by default
     */
    @NotNull
    public ScrollArea setBorder(int argb, float thickness) {
        this.borderColor = argb;
        this.borderThickness = Math.max(0.0F, thickness);
        return this;
    }

    /**
     * Sets how round the corners of the background and the border are. 0 by default.
     */
    @NotNull
    public ScrollArea setCornerRadius(float radius) {
        this.cornerRadius = Math.max(0.0F, radius);
        return this;
    }

    /**
     * Puts the scroll bars next to the area instead of on top of the content.
     */
    @NotNull
    public ScrollArea setBarsOutside(boolean outside) {
        this.barsOutside = outside;
        return this;
    }

    @NotNull
    public ScrollBar getVerticalBar() {
        return this.verticalBar;
    }

    @NotNull
    public ScrollBar getHorizontalBar() {
        return this.horizontalBar;
    }

    /**
     * Sets if the user can scroll with the mouse wheel and the scroll bars, which is true by default. With false, the bars are also invisible. Code can always scroll with
     * {@link ScrollBar#setOffset(float)}.
     */
    @NotNull
    public ScrollArea setScrollingEnabled(boolean enabled) {
        this.scrollingEnabled = enabled;
        if (!enabled) {
            this.verticalBar.mouseReleased();
            this.horizontalBar.mouseReleased();
        }
        return this;
    }

    public boolean isScrollingEnabled() {
        return this.scrollingEnabled;
    }

    // ---------------------------------------- Entries ----------------------------------------

    @NotNull
    public ScrollArea addEntry(@NotNull ScrollAreaEntry entry) {
        this.entries.add(Objects.requireNonNull(entry));
        return this;
    }

    public void addEntry(int index, @NotNull ScrollAreaEntry entry) {
        this.entries.add(index, Objects.requireNonNull(entry));
    }

    public void removeEntry(@NotNull ScrollAreaEntry entry) {
        this.entries.remove(entry);
    }

    public void clearEntries() {
        this.entries.clear();
    }

    @NotNull
    @UnmodifiableView
    public List<ScrollAreaEntry> getEntries() {
        return Collections.unmodifiableList(this.entries);
    }

    // ---------------------------------------- Rendering ----------------------------------------

    @Override
    public void extractRenderState(@NotNull GuiGraphicsExtractor graphics) {
        int mouseX = graphics.mouseX();
        int mouseY = graphics.mouseY();
        // The game uses this position if the mouse is over something in front of the area
        boolean noMouse = (mouseX == -1) && (mouseY == -1);
        this.extractRenderState(graphics, noMouse ? NO_MOUSE : mouseX, noMouse ? NO_MOUSE : mouseY);
    }

    /**
     * Like {@link #extractRenderState(GuiGraphicsExtractor)}, for code that knows better where the mouse is, for example because it rotated the pose.
     */
    public void extractRenderState(@NotNull GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        this.updateLayout();
        if ((this.backgroundColor >>> 24) != 0) GuiShapes.rect(graphics, this.x, this.y, this.width, this.height, this.cornerRadius, this.backgroundColor);
        this.renderEntries(graphics, mouseX, mouseY);
        if (((this.borderColor >>> 24) != 0) && (this.borderThickness > 0.0F)) GuiShapes.rectOutline(graphics, this.x, this.y, this.width, this.height, this.cornerRadius, this.borderThickness, this.borderColor);
        if (!this.scrollingEnabled) return;
        this.verticalBar.render(graphics, mouseX, mouseY);
        this.horizontalBar.render(graphics, mouseX, mouseY);
    }

    /**
     * Updates the entries and how far they can scroll. This happens at the start of every frame. Only call it to scroll to something right after the entries changed.
     */
    public void updateLayout() {
        float contentWidth = 0.0F;
        float contentHeight = 0.0F;
        for (ScrollAreaEntry entry : this.entries) {
            entry.update(this);
            contentWidth = Math.max(contentWidth, entry.getWidth());
            contentHeight += entry.getHeight();
        }
        this.verticalBar.setContent(this.getInnerHeight(), contentHeight);
        this.horizontalBar.setContent(this.getInnerWidth(), contentWidth);
        float right = this.getInnerX() + this.getInnerWidth();
        float bottom = this.getInnerY() + this.getInnerHeight();
        float barX = this.barsOutside ? (right + 1.0F) : (right - BAR_MARGIN - this.verticalBar.getThickness());
        float barY = this.barsOutside ? (bottom + 1.0F) : (bottom - BAR_MARGIN - this.horizontalBar.getThickness());
        // Both bars leave the corner between them free
        this.verticalBar.setTrack(barX, this.getInnerY() + BAR_MARGIN, this.getInnerHeight() - this.horizontalBar.getThickness() - (BAR_MARGIN * 2.0F) - 1.0F);
        this.horizontalBar.setTrack(this.getInnerX() + BAR_MARGIN, barY, this.getInnerWidth() - this.verticalBar.getThickness() - (BAR_MARGIN * 2.0F) - 1.0F);
    }

    private void renderEntries(@NotNull GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        int clipMinX = Mth.floor(this.getInnerX() + CLIP_INSET);
        int clipMinY = Mth.floor(this.getInnerY() + CLIP_INSET);
        int clipMaxX = Mth.floor(this.getInnerX() + this.getInnerWidth() - CLIP_INSET);
        int clipMaxY = Mth.floor(this.getInnerY() + this.getInnerHeight() - CLIP_INSET);
        if ((clipMaxX <= clipMinX) || (clipMaxY <= clipMinY)) return;
        if (!this.isMouseOverContent(mouseX, mouseY)) {
            mouseX = NO_MOUSE;
            mouseY = NO_MOUSE;
        }
        graphics.enableScissor(clipMinX, clipMinY, clipMaxX, clipMaxY);
        try {
            float entryX = this.getInnerX() - this.horizontalBar.getOffset();
            float entryY = this.getInnerY() - this.verticalBar.getOffset();
            for (int i = 0; (i < this.entries.size()) && (entryY < clipMaxY); i++) {
                ScrollAreaEntry entry = this.entries.get(i);
                float entryHeight = entry.getHeight();
                if ((entryY + entryHeight) > clipMinY) entry.render(graphics, this, entryX, entryY, mouseX, mouseY);
                entryY += entryHeight;
            }
        } finally {
            graphics.disableScissor();
        }
    }

    // ---------------------------------------- Input ----------------------------------------

    /**
     * If the mouse is over the visible content and not over a scroll bar.
     */
    private boolean isMouseOverContent(double mouseX, double mouseY) {
        if (this.isMouseOverBar(mouseX, mouseY)) return false;
        float clipX = this.getInnerX() + CLIP_INSET;
        float clipY = this.getInnerY() + CLIP_INSET;
        return (mouseX >= clipX) && (mouseX < (this.getInnerX() + this.getInnerWidth() - CLIP_INSET)) && (mouseY >= clipY) && (mouseY < (this.getInnerY() + this.getInnerHeight() - CLIP_INSET));
    }

    private boolean isMouseOverBar(double mouseX, double mouseY) {
        if (!this.scrollingEnabled) return false;
        return this.verticalBar.isGrabbed() || this.horizontalBar.isGrabbed() || this.verticalBar.isMouseOverGrabber(mouseX, mouseY) || this.horizontalBar.isMouseOverGrabber(mouseX, mouseY);
    }

    @Override
    public boolean isMouseOver(double mouseX, double mouseY) {
        if (this.isMouseOverBar(mouseX, mouseY)) return true;
        return (mouseX >= this.x) && (mouseX < (this.x + this.width)) && (mouseY >= this.y) && (mouseY < (this.y + this.height));
    }

    @Override
    public boolean mouseClicked(@NotNull MouseButtonEvent event, boolean doubleClick) {
        if (this.scrollingEnabled && event.isLeftMouse() && (this.verticalBar.mousePressed(event.x(), event.y()) || this.horizontalBar.mousePressed(event.x(), event.y()))) return true;
        if (!this.isMouseOverContent(event.x(), event.y())) return false;
        float entryY = this.getInnerY() - this.verticalBar.getOffset();
        for (ScrollAreaEntry entry : this.entries) {
            entryY += entry.getHeight();
            if (event.y() < entryY) return entry.mouseClicked(event, doubleClick);
        }
        return false;
    }

    @Override
    public boolean mouseDragged(@NotNull MouseButtonEvent event, double dragX, double dragY) {
        return this.verticalBar.mouseDragged(event.x(), event.y()) || this.horizontalBar.mouseDragged(event.x(), event.y());
    }

    @Override
    public boolean mouseReleased(@NotNull MouseButtonEvent event) {
        if (!event.isLeftMouse()) return false;
        // Only one of them can be grabbed
        return this.verticalBar.mouseReleased() || this.horizontalBar.mouseReleased();
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (!this.scrollingEnabled || !this.isMouseOver(mouseX, mouseY) || this.verticalBar.isGrabbed() || this.horizontalBar.isGrabbed()) return false;
        boolean vertical = (scrollY != 0.0D) && this.verticalBar.isScrollable();
        boolean horizontal = (scrollX != 0.0D) && this.horizontalBar.isScrollable();
        if (vertical) this.verticalBar.scrollBy((float) -scrollY * WHEEL_DISTANCE);
        if (horizontal) this.horizontalBar.scrollBy((float) -scrollX * WHEEL_DISTANCE);
        return vertical || horizontal;
    }

    /**
     * Scroll areas can't get focused.
     */
    @Override
    public void setFocused(boolean focused) {
    }

    @Override
    public boolean isFocused() {
        return false;
    }

    @Override
    @NotNull
    public NarrationPriority narrationPriority(@NotNull NarrationTrigger trigger) {
        return NarrationPriority.NONE;
    }

    @Override
    public void updateNarration(@NotNull NarrationElementOutput output) {
    }

}
