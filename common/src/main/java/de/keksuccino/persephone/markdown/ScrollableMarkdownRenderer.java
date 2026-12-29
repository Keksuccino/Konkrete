package de.keksuccino.persephone.markdown;

import de.keksuccino.persephone.rendering.scroll.ScrollArea;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.narration.NarrationTrigger;
import net.minecraft.client.input.MouseButtonEvent;
import org.jetbrains.annotations.NotNull;
import java.util.Objects;

/**
 * A {@link MarkdownRenderer} in a {@link ScrollArea}, for texts that can be too long for their place.
 *
 * <pre>{@code
 * MarkdownRenderer text = new MarkdownRenderer().setText("# Credits\n...");
 * this.addRenderableWidget(new ScrollableMarkdownRenderer(text).setBounds(20, 20, this.width - 60, this.height - 60));
 * }</pre>
 *
 * <p>The scroll bars are next to the area and need 10 pixels to the right of it and below it. They are invisible while the text fits. {@link #getScrollArea()} can put them inside of the area, scroll
 * the text, and give the area a background.</p>
 */
public final class ScrollableMarkdownRenderer implements Renderable, GuiEventListener, NarratableEntry {

    private static final float BAR_THICKNESS = 10.0F;
    private static final float GRABBER_LENGTH = 20.0F;

    private final MarkdownRenderer markdownRenderer;
    private final ScrollArea scrollArea = new ScrollArea(0.0F, 0.0F, 0.0F, 0.0F).setBarsOutside(true);

    /**
     * Puts the renderer into a new scroll area, which shows nothing until {@link #setBounds(float, float, float, float)} gets called.
     *
     * @param markdownRenderer Its text, style, font and all other settings can still change at any time. Only its position, width and visible range belong to the scroll area now, which sets them in
     *                         every frame. Don't add this renderer to the screen as well, because it would get rendered twice.
     */
    public ScrollableMarkdownRenderer(@NotNull MarkdownRenderer markdownRenderer) {
        this.markdownRenderer = Objects.requireNonNull(markdownRenderer);
        this.scrollArea.addEntry(new MarkdownScrollAreaEntry(markdownRenderer));
        this.scrollArea.getVerticalBar().setGrabberSize(BAR_THICKNESS, GRABBER_LENGTH);
        this.scrollArea.getHorizontalBar().setGrabberSize(BAR_THICKNESS, GRABBER_LENGTH);
    }

    /**
     * Sets where the area with the text is. <b>This always has to get called</b>, because the area has no size by default and shows nothing then. The scroll bars are not included, so keep 10 pixels
     * free to the right and below.
     */
    @NotNull
    public ScrollableMarkdownRenderer setBounds(float x, float y, float width, float height) {
        this.scrollArea.setBounds(x, y, width, height);
        return this;
    }

    @NotNull
    public MarkdownRenderer getMarkdownRenderer() {
        return this.markdownRenderer;
    }

    /**
     * Returns the area that scrolls the text, for example to give it a background or a border. {@link MarkdownLinePositions} shows how to scroll to a headline or a found text.
     */
    @NotNull
    public ScrollArea getScrollArea() {
        return this.scrollArea;
    }

    @Override
    public void extractRenderState(@NotNull GuiGraphicsExtractor graphics) {
        this.scrollArea.extractRenderState(graphics);
    }

    @Override
    public boolean isMouseOver(double mouseX, double mouseY) {
        return this.scrollArea.isMouseOver(mouseX, mouseY);
    }

    @Override
    public boolean mouseClicked(@NotNull MouseButtonEvent event, boolean doubleClick) {
        return this.scrollArea.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseDragged(@NotNull MouseButtonEvent event, double dragX, double dragY) {
        return this.scrollArea.mouseDragged(event, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(@NotNull MouseButtonEvent event) {
        return this.scrollArea.mouseReleased(event);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        return this.scrollArea.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    /**
     * Markdown texts can't get focused.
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
