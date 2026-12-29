package de.keksuccino.persephone.input;

import org.jetbrains.annotations.NotNull;

/**
 * All kinds of input that code can listen to. They work the same way in screens, in worlds and while the game loads. Only exists on the client, and all listeners run in the main thread.
 *
 * <pre>{@code
 * // Runs before Minecraft and the open screen get the key, so it can keep the key away from them
 * InputHook.Listener listener = InputHooks.KEY_PRESS.before(event -> {
 *     if (!event.isRepeat() && (event.getKey() == InputConstants.KEY_F8)) {
 *         this.toggleOverlay();
 *         event.consume();
 *     }
 * });
 * // Runs after Minecraft and the open screen handled the click
 * InputHooks.MOUSE_PRESS.after(event -> this.showRipple(event.getX(), event.getY()));
 * // Later, when it's not needed anymore
 * listener.remove();
 * }</pre>
 *
 * <p>Listeners stay registered until {@link InputHook.Listener#remove()} gets called, no matter which screen is open. So the ones that belong to a screen or widget have to get removed when it closes,
 * otherwise every new screen adds another one.</p>
 *
 * <p>Use {@link KeyInput} and {@link MouseInput} to ask for the current state instead, for example if a key is held. Hotkeys that the user should be able to change need a normal
 * {@link net.minecraft.client.KeyMapping}.</p>
 */
public final class InputHooks {

    /**
     * A key got pressed. Also runs again and again while the key is held, see {@link KeyInputEvent#isRepeat()}.
     *
     * <p><b>This also runs while the player types into a text field.</b> So a hotkey has to check {@link InputEvent#getScreen()} to only work without an open screen, or
     * {@link net.minecraft.client.gui.screens.Screen#isInputCaptured()} to work in screens while no text field is active. {@link InputEvent#isHandledByScreen()} doesn't help with that, because text
     * fields don't use the press of a letter, only the typed character.</p>
     *
     * <p>That character arrives separately in {@link #CHARACTER}. So consuming the key press doesn't keep it out of the text field, it has to get consumed there too.</p>
     *
     * <p>Listeners that run before the game can also take away the keys for global things like fullscreen and screenshots.</p>
     */
    public static final InputHook<KeyInputEvent> KEY_PRESS = new InputHook<>("key press");
    /**
     * A key got released. This can be missing for a key that got pressed before, because the game ignores all input while a world loads, and the system may not send it when the window loses its
     * focus. Use {@link KeyInput#isDown(int)} to find out if a key is still held, or {@link #onFocusLost(Runnable)} to stop what the key started.
     */
    public static final InputHook<KeyInputEvent> KEY_RELEASE = new InputHook<>("key release");
    /** Typed text, one character at a time. The system only sends it while a text field is active, see {@link com.mojang.blaze3d.platform.TextInputManager}. */
    public static final InputHook<CharacterInputEvent> CHARACTER = new InputHook<>("character");
    public static final InputHook<MouseButtonInputEvent> MOUSE_PRESS = new InputHook<>("mouse press");
    /**
     * A mouse button got released. This can be missing for a button that got pressed before, because the game ignores all input while a world loads, and the system may not send it when the window
     * loses its focus. Use {@link MouseInput#isDown(int)} to find out if a button is still held, or {@link #onFocusLost(Runnable)} to stop what the button started.
     */
    public static final InputHook<MouseButtonInputEvent> MOUSE_RELEASE = new InputHook<>("mouse release");
    /** The mouse moved. Runs at most once per frame, with all movement since the last one. In worlds, consuming it stops the player from turning. */
    public static final InputHook<MouseMoveInputEvent> MOUSE_MOVE = new InputHook<>("mouse move");
    /** Movement while a mouse button is held and a screen is open, always after {@link #MOUSE_MOVE}. In worlds, use that one together with {@link MouseInput#isDown(int)}. */
    public static final InputHook<MouseDragInputEvent> MOUSE_DRAG = new InputHook<>("mouse drag");
    public static final InputHook<MouseScrollInputEvent> MOUSE_SCROLL = new InputHook<>("mouse scroll");
    /** Files that got dropped onto the window. Use {@link FileDrag} to react while they still get dragged. */
    public static final InputHook<FileDropInputEvent> FILE_DROP = new InputHook<>("file drop");

    static final InputHook<InputEvent> FOCUS_LOST = new InputHook<>("focus lost");

    private InputHooks() {
    }

    /**
     * Runs the action every time the window loses its focus. From that moment on, all keys and mouse buttons count as released, but there may be no release events for them.
     *
     * @return Needed to remove the action again. Without that, it runs until the game closes.
     */
    @NotNull
    public static InputHook.Listener onFocusLost(@NotNull Runnable action) {
        return FOCUS_LOST.after(event -> action.run());
    }

}
