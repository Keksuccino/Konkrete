package de.keksuccino.persephone.rendering.scroll;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.MouseButtonEvent;
import org.jetbrains.annotations.NotNull;

/**
 * Something inside of a {@link ScrollArea}.
 */
public interface ScrollAreaEntry {

    /**
     * Gets called at the start of every frame, before the area asks for the size of the entry, so entries can fit themselves to {@link ScrollArea#getInnerWidth()}.
     */
    default void update(@NotNull ScrollArea area) {
    }

    /** The area scrolls horizontally if an entry is wider than it. */
    float getWidth();

    float getHeight();

    /**
     * Renders the entry. Only gets called while a part of it is visible. The area cuts off everything else.
     *
     * @param x the left edge of the entry on the screen. The scrolling is already part of it.
     * @param y the top edge of the entry on the screen. The scrolling is already part of it.
     * @param mouseX {@link Integer#MIN_VALUE} while the mouse isn't over the content of the area, so nothing gets hovered that isn't visible
     * @param mouseY {@link Integer#MIN_VALUE} while the mouse isn't over the content of the area
     */
    void render(@NotNull GuiGraphicsExtractor graphics, @NotNull ScrollArea area, float x, float y, int mouseX, int mouseY);

    /**
     * Gets called when someone clicks the visible part of the entry, or the free space next to it if the entry is narrower than the area. This happens for all mouse buttons, so check
     * {@link MouseButtonEvent#isLeftMouse()} if only left clicks should count.
     *
     * <p>The position of the event is on the screen, and not relative to the entry. To find out what got clicked in the entry, remember the {@code x} and {@code y} of the last {@link #render}.</p>
     *
     * @return If nothing else should react to the click.
     */
    default boolean mouseClicked(@NotNull MouseButtonEvent event, boolean doubleClick) {
        return false;
    }

}
