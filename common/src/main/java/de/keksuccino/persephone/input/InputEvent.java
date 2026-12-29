package de.keksuccino.persephone.input;

import net.minecraft.client.gui.screens.Screen;
import org.jetbrains.annotations.Nullable;

/**
 * A single input, which gets passed to the listeners of an {@link InputHook}. Listeners that run before and after the game get the same object.
 */
public sealed class InputEvent permits KeyInputEvent, CharacterInputEvent, MouseInputEvent {

    @Nullable
    private final Screen screen;
    private boolean consumed;
    boolean reachedScreen;
    boolean handledByScreen;
    /** The hook that passes this event to its listeners. */
    InputHook<?> hook;

    InputEvent(@Nullable Screen screen) {
        this.screen = screen;
    }

    /**
     * @return The screen that was open when the input arrived, or NULL if there was none, for example in a world. An overlay like the loading screen can still cover it, see {@link #reachedScreen()}.
     */
    @Nullable
    public Screen getScreen() {
        return this.screen;
    }

    /**
     * Keeps the input away from all remaining listeners, the open screen and Minecraft. Only has an effect in listeners that run before the game.
     *
     * <p>Consuming a key press doesn't stop the character that the key types. That is an input of its own, so consume it in {@link InputHooks#CHARACTER} too if it must not end up in a text field.</p>
     *
     * <p>Don't consume the release of a key or button if you didn't consume its press, otherwise the game thinks it's still held, and the player keeps walking for example.</p>
     */
    public void consume() {
        this.consumed = true;
    }

    public boolean isConsumed() {
        return this.consumed;
    }

    /**
     * True if the open screen really got the input. That's not the case if the input was a global shortcut like the one for fullscreen, if another mod took it, or for the mouse, if an overlay like the
     * loading screen covers the screen. Keys also reach screens below overlays. Always false before the game handled the input.
     */
    public boolean reachedScreen() {
        return this.reachedScreen;
    }

    /**
     * True if the open screen used the input, for example because a button got clicked. Always false before the game handled the input.
     *
     * <p>Also false for most key presses while the player types into a text field, because text fields only use the typed character. So this can't tell if a hotkey should work, see
     * {@link InputHooks#KEY_PRESS}.</p>
     */
    public boolean isHandledByScreen() {
        return this.handledByScreen;
    }

}
