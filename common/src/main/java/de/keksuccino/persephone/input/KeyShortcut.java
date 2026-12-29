package de.keksuccino.persephone.input;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.input.InputQuirks;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import org.jetbrains.annotations.NotNull;

/**
 * A fixed keyboard shortcut like Ctrl + Z, which works with all keyboard layouts. Use a {@link net.minecraft.client.KeyMapping} for shortcuts that the user should be able to change.
 *
 * <pre>{@code
 * private static final KeyShortcut UNDO = KeyShortcut.of(InputConstants.KEYCODE_Z).withControl();
 *
 * public boolean keyPressed(KeyEvent event) {
 *     if (UNDO.matches(event)) {
 *         this.undo();
 *         return true;
 *     }
 *     return super.keyPressed(event);
 * }
 * }</pre>
 *
 * <p>Vanilla already has checks for some shortcuts, like {@link KeyEvent#isCopy()}.</p>
 *
 * @param keycode what the key means in the keyboard layout of the user, one of the {@code KEYCODE_} constants in {@link InputConstants} or of all keycodes in {@link org.lwjgl.sdl.SDLKeycode}. Not one of the {@code KEY_} constants.
 * @param control if the modifier that shortcuts use has to be held, which is Command on macOS and Control on all other systems.
 */
public record KeyShortcut(int keycode, boolean control, boolean shift, boolean alt) {

    private static final Component SEPARATOR = Component.literal(" + ");

    /**
     * Creates a shortcut without modifiers.
     */
    @NotNull
    public static KeyShortcut of(int keycode) {
        return new KeyShortcut(keycode, false, false, false);
    }

    /**
     * Adds the modifier that shortcuts use, which is Command on macOS and Control on all other systems.
     */
    @NotNull
    public KeyShortcut withControl() {
        return new KeyShortcut(this.keycode, true, this.shift, this.alt);
    }

    @NotNull
    public KeyShortcut withShift() {
        return new KeyShortcut(this.keycode, this.control, true, this.alt);
    }

    /**
     * Be careful with Control and Alt together. Windows reports AltGr like that, and many keyboard layouts need it to type characters like {@code @} or {@code €}.
     */
    @NotNull
    public KeyShortcut withAlt() {
        return new KeyShortcut(this.keycode, this.control, this.shift, true);
    }

    /**
     * Checks if the event belongs to this shortcut. Control (Command on macOS), Shift and Alt have to be held exactly like in the shortcut, so Ctrl + Shift + Z doesn't match Ctrl + Z. All other
     * modifiers don't matter, like Caps Lock, Num Lock, the Windows key, or the real Control key on macOS.
     *
     * <p>Also matches the events that repeat while the keys are held, see {@link KeyEvent#repeat()}.</p>
     */
    public boolean matches(@NotNull KeyEvent event) {
        return this.matches(event.keycode(), event.modifiers());
    }

    /**
     * Checks if the key and the modifiers belong to this shortcut. Control (Command on macOS), Shift and Alt have to be held exactly like in the shortcut, so Ctrl + Shift + Z doesn't match Ctrl + Z.
     * All other modifiers don't matter, like Caps Lock, Num Lock, the Windows key, or the real Control key on macOS.
     *
     * @param keycode what the pressed key means in the keyboard layout of the user, like {@link KeyEvent#keycode()}. Not its position on the keyboard.
     * @param modifiers the held modifiers as bit mask, see the {@code MOD_} constants in {@link InputConstants}.
     */
    public boolean matches(int keycode, int modifiers) {
        return (keycode == this.keycode)
                && (((modifiers & InputQuirks.EDIT_SHORTCUT_KEY_MODIFIER) != 0) == this.control)
                && (((modifiers & InputConstants.MOD_SHIFT) != 0) == this.shift)
                && (((modifiers & InputConstants.MOD_ALT) != 0) == this.alt);
    }

    /**
     * Returns the shortcut in the language of the user and with the names that the keys have on the current system, for example "Ctrl + Z" or "Cmd + Z".
     */
    @NotNull
    public Component getDisplayName() {
        MutableComponent name = Component.empty();
        if (this.control) name.append(Component.translatable(InputQuirks.REPLACE_CTRL_KEY_WITH_CMD_KEY ? "persephone.input.modifier.command" : "persephone.input.modifier.control")).append(SEPARATOR);
        if (this.alt) name.append(Component.translatable(InputQuirks.REPLACE_CTRL_KEY_WITH_CMD_KEY ? "persephone.input.modifier.option" : "persephone.input.modifier.alt")).append(SEPARATOR);
        if (this.shift) name.append(Component.translatable("persephone.input.modifier.shift")).append(SEPARATOR);
        return name.append(KeyInput.getKeycodeName(this.keycode));
    }

}
