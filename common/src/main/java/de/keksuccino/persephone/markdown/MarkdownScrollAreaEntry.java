package de.keksuccino.persephone.markdown;

import de.keksuccino.persephone.rendering.scroll.ScrollArea;
import de.keksuccino.persephone.rendering.scroll.ScrollAreaEntry;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.MouseButtonEvent;
import org.jetbrains.annotations.NotNull;

/**
 * Shows a {@link MarkdownRenderer} in a {@link ScrollArea} that also has other entries. If the area only has a single text, {@link ScrollableMarkdownRenderer} is easier.
 *
 * <p>The text wraps at the width of the area, and lines outside of the visible part don't get rendered.</p>
 *
 * @param renderer The entry sets its position, width and visible range in every frame, so all other values for them get lost. That's why a renderer can't be in two entries, or in an entry and on the
 *                 screen.
 */
public record MarkdownScrollAreaEntry(@NotNull MarkdownRenderer renderer) implements ScrollAreaEntry {

    @Override
    public void update(@NotNull ScrollArea area) {
        this.renderer.setWidth(area.getInnerWidth());
    }

    @Override
    public float getWidth() {
        return this.renderer.getWidth();
    }

    @Override
    public float getHeight() {
        return this.renderer.getHeight();
    }

    @Override
    public void render(@NotNull GuiGraphicsExtractor graphics, @NotNull ScrollArea area, float x, float y, int mouseX, int mouseY) {
        this.renderer.setPosition(x, y).setVisibleVerticalRange(area.getInnerY(), area.getInnerY() + area.getInnerHeight());
        this.renderer.extractRenderState(graphics, mouseX, mouseY);
    }

    @Override
    public boolean mouseClicked(@NotNull MouseButtonEvent event, boolean doubleClick) {
        return this.renderer.mouseClicked(event, doubleClick);
    }

}
