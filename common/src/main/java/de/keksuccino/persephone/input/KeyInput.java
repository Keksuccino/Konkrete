package de.keksuccino.persephone.input;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.InputQuirks;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;
import org.lwjgl.sdl.SDLKeyboard;
import org.lwjgl.sdl.SDLKeycode;
import org.lwjgl.sdl.SDLScancode;
import java.util.List;

/**
 * The current state of the keyboard. Use {@link InputHooks} to react to key presses, {@link KeyShortcut} for shortcuts and {@link KeyMappings} for the keybinds in the controls menu.
 *
 * <p>Minecraft uses two different numbers for keys, and mixing them up only works by accident:</p>
 * <ul>
 *     <li><b>Key:</b> The position on the keyboard (SDL calls it scancode), the {@code KEY_} constants in {@link InputConstants}. {@code KEY_Z} is always the key that types Z on a US keyboard,
 *     even if it types Y on a German one. Use it for everything where the position matters, like movement, and for keys that don't type anything, like Escape.</li>
 *     <li><b>Keycode:</b> What the key means in the keyboard layout of the user, the {@code KEYCODE_} constants in {@link InputConstants} or all of them in {@link SDLKeycode}. Use it for
 *     shortcuts like Ctrl + Z.</li>
 * </ul>
 *
 * <p>Most of the methods ask the system, so only call them from the main thread.</p>
 */
public final class KeyInput {

    private static final int LOCK_MODIFIERS = InputConstants.MOD_CAPS_LOCK | InputConstants.MOD_NUM_LOCK;
    // Everything above that is no Unicode character, but a key without one, like F5 or an arrow key
    private static final int LAST_CHARACTER_KEYCODE = Character.MAX_CODE_POINT;

    private KeyInput() {
    }

    /**
     * Checks if a key is held right now. Asks for the real keyboard, so keys that only get pressed by code don't count. All keys count as released while the window has no focus.
     *
     * @param key one of the {@code KEY_} constants in {@link InputConstants}. Numbers that are no key are never held.
     */
    public static boolean isDown(int key) {
        // The state is a list with a fixed size, and vanilla fails for numbers outside of it
        return (key > SDLScancode.SDL_SCANCODE_UNKNOWN) && (key < SDLScancode.SDL_SCANCODE_COUNT) && Minecraft.getInstance().isWindowActive() && InputConstants.isKeyDown(key);
    }

    /**
     * Checks if a key or mouse button is really held right now, for example the one of a keybind from {@link KeyMappings#getKey(net.minecraft.client.KeyMapping)}. Also works while a screen is open.
     * All of them count as released while the window has no focus.
     *
     * <p>To find out if a keybind is active, use {@link net.minecraft.client.KeyMapping#isDown()} instead. Only that one knows about the toggle mode of sneaking and sprinting, the key modifiers of
     * NeoForge, and keybinds that get pressed by code.</p>
     *
     * @param key {@link InputConstants#UNKNOWN}, which keybinds without a key have, is never held.
     */
    public static boolean isDown(@NotNull InputConstants.Key key) {
        return isDown(key.getType(), key.getValue());
    }

    /**
     * Checks if the key or mouse button with this name is really held right now, like {@code key.keyboard.g} or {@code key.mouse.left}. Made for names that people enter or that come from files, because it works with every text.
     * {@link de.keksuccino.persephone.parameter.ParameterLookups#KEYS} has all names. Fast enough for every frame, and works in every thread.
     *
     * <p><b>Always save the names of keys, and never their numbers</b>, because the numbers aren't the same in all versions of Minecraft. {@link InputConstants.Key#getName()} returns the name. Don't read names of people with
     * {@link InputConstants#getKey(String)}, because it throws exceptions for unknown ones, and some of them break other keys.</p>
     *
     * @param name Names that don't exist are never held. That's also the case for keys without a real name, like {@code key.keyboard.400}.
     */
    public static boolean isDown(@NotNull String name) {
        KeyNames.NamedKey key = KeyNames.find(name);
        return (key != null) && isDown(key.type(), key.number());
    }

    private static boolean isDown(@NotNull InputConstants.Type type, int number) {
        return (type == InputConstants.Type.MOUSE) ? MouseInput.isDown(number) : isDown(number);
    }

    /**
     * Collects all keys and mouse buttons that Minecraft knows, for example for a list where people pick one.
     *
     * @return A new list with the keyboard first. Mouse buttons with a high number are only in there after someone pressed them for the first time.
     */
    @NotNull
    public static List<InputConstants.Key> getKeys() {
        return KeyNames.getKeys().toList();
    }

    /**
     * Checks if Minecraft knows a key, and not only its number. Keyboards can have keys that it doesn't know, and events for these still have a key. Their names look like {@code key.keyboard.400}, and can be different in other versions of
     * Minecraft or even belong to a real key, so never save, compare or show them.
     *
     * @return TRUE for all mouse buttons.
     */
    public static boolean isKnown(@NotNull InputConstants.Key key) {
        return KeyNames.hasRealName(key);
    }

    /**
     * Returns the held modifiers as bit mask, see the {@code MOD_} constants in {@link InputConstants}. Without the focus of the window, only the locks like Caps Lock count.
     *
     * <p>This is not the same as checking the keys. The user can switch modifier keys in the settings of macOS, for example to use Caps Lock as Control. Only this one knows about that.</p>
     */
    public static int getModifiers() {
        int modifiers = SDLKeyboard.SDL_GetModState();
        return Minecraft.getInstance().isWindowActive() ? modifiers : (modifiers & LOCK_MODIFIERS);
    }

    public static boolean isShiftDown() {
        return (getModifiers() & InputConstants.MOD_SHIFT) != 0;
    }

    /**
     * Checks for the real Control key on all systems. Use {@link #isShortcutDown()} for shortcuts.
     */
    public static boolean isControlDown() {
        return (getModifiers() & InputConstants.MOD_CONTROL) != 0;
    }

    public static boolean isAltDown() {
        return (getModifiers() & InputConstants.MOD_ALT) != 0;
    }

    /**
     * Checks for the Command key on macOS and the Windows key on other systems.
     */
    public static boolean isSuperDown() {
        return (getModifiers() & InputConstants.MOD_SUPER) != 0;
    }

    /**
     * Checks for the modifier that shortcuts use, which is Command on macOS and Control on all other systems.
     */
    public static boolean isShortcutDown() {
        return (getModifiers() & InputQuirks.EDIT_SHORTCUT_KEY_MODIFIER) != 0;
    }

    public static boolean isCapsLockOn() {
        return (getModifiers() & InputConstants.MOD_CAPS_LOCK) != 0;
    }

    public static boolean isNumLockOn() {
        return (getModifiers() & InputConstants.MOD_NUM_LOCK) != 0;
    }

    /**
     * Returns the name of the key in the language and keyboard layout of the user, like the controls menu shows it. For example, {@code KEY_Z} is "Y" on a German keyboard.
     */
    @NotNull
    public static Component getName(int key) {
        return InputConstants.Type.KEYBOARD.getOrCreate(key).getDisplayName();
    }

    /**
     * Returns the name of a keycode in the language of the user.
     */
    @NotNull
    public static Component getKeycodeName(int keycode) {
        // The space bar and keys like Enter are characters too, but not visible ones
        if ((keycode > ' ') && (keycode <= LAST_CHARACTER_KEYCODE) && !Character.isISOControl(keycode)) return Component.literal(Character.toString(Character.toUpperCase(keycode)));
        return getName(SDLKeyboard.SDL_GetScancodeFromKey(keycode, null));
    }

    /**
     * Returns the keycode that a press of the key has with the current keyboard layout.
     */
    public static int getKeycode(int key) {
        // Without the last parameter, letters of layouts like the Russian one would stay as they are, but the system also uses Latin letters for shortcuts on them
        return SDLKeyboard.SDL_GetKeyFromScancode(key, (short)SDLKeycode.SDL_KMOD_NONE, true);
    }

    /**
     * Creates an event for the key with the modifiers that are held right now, for example to pass it on to a widget.
     */
    @NotNull
    public static KeyEvent createEvent(int key) {
        return new KeyEvent(key, getKeycode(key), getModifiers(), false);
    }

}
