package de.keksuccino.persephone.input;

import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A key that got pressed or released.
 */
public final class KeyInputEvent extends InputEvent {

    private final KeyEvent event;

    KeyInputEvent(@Nullable Screen screen, @NotNull KeyEvent event) {
        super(screen);
        this.event = event;
    }

    /**
     * @return Vanilla's own event, which also has checks for common shortcuts like {@link KeyEvent#isCopy()}.
     */
    @NotNull
    public KeyEvent getEvent() {
        return this.event;
    }

    /**
     * @return The position of the key on the keyboard, one of the {@code KEY_} constants in {@link com.mojang.blaze3d.platform.InputConstants}. See {@link KeyInput} for the difference to {@link #getKeycode()}.
     */
    public int getKey() {
        return this.event.key();
    }

    /**
     * @return What the key means in the keyboard layout of the user, one of the {@code KEYCODE_} constants in {@link com.mojang.blaze3d.platform.InputConstants}. See {@link KeyInput} for the difference to {@link #getKey()}.
     */
    public int getKeycode() {
        return this.event.keycode();
    }

    /**
     * @return The held modifiers as bit mask, see the {@code MOD_} constants in {@link com.mojang.blaze3d.platform.InputConstants}.
     */
    public int getModifiers() {
        return this.event.modifiers();
    }

    /**
     * True if the key didn't get pressed right now, but is still held. The speed depends on the settings of the operating system.
     */
    public boolean isRepeat() {
        return this.event.repeat();
    }

}
