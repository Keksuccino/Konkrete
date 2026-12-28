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
     * Only gets called while a part of the entry is visible. The area cuts off everything else.
     *
     * @param mouseX {@link Integer#MIN_VALUE} while the mouse isn't over the content of the area, so nothing gets hovered that isn't visible
     * @param mouseY {@link Integer#MIN_VALUE} while the mouse isn't over the content of the area
     */
    void render(@NotNull GuiGraphicsExtractor graphics, @NotNull ScrollArea area, float x, float y, int mouseX, int mouseY);

    /**
     * Gets called when someone clicks the visible part of the entry. The entry is where it got rendered the last time.
     *
     * @return If nothing else should react to the click.
     */
    default boolean mouseClicked(@NotNull MouseButtonEvent event, boolean doubleClick) {
        return false;
    }

}
