package de.keksuccino.persephone.rendering.widget;

import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;

/**
 * {@link GuiEventListener}s that implement this interface can control if they should be navigable and/or focusable in {@link Screen}s.
 * <p>
 * This only works for listeners that got added to the screen itself, for example with {@code addRenderableWidget}. Listeners inside of other ones, like the entries of vanilla lists, still get treated like
 * every other listener.
 */
public interface NavigableWidget {

    /**
     * Listeners that aren't focusable never get the focus, not with the keyboard and also not by clicking them. The listener that had the focus before keeps it.
     *
     * @return If this can get the focus.
     */
    boolean isFocusable();

    /**
     * Sets if this can get the focus, see {@link #isFocusable()}. Listeners that never can get it are allowed to throw an exception.
     *
     * @param focusable If this can get the focus.
     */
    void setFocusable(boolean focusable);

    /**
     * Listeners that aren't navigable get skipped when the user goes through the screen with Tab and the arrow keys. Clicking them still gives them the focus if they are focusable.
     *
     * @return If the user can reach this with the keyboard. Only has an effect if this also is focusable.
     */
    boolean isNavigable();

    /**
     * Sets if the user can reach this with the keyboard, see {@link #isNavigable()}. Listeners that never can get reached are allowed to throw an exception.
     *
     * @param navigable If the user can reach this with the keyboard.
     */
    void setNavigable(boolean navigable);

}
