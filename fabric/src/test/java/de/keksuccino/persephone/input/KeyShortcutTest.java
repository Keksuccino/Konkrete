package de.keksuccino.persephone.input;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.input.InputQuirks;
import net.minecraft.client.input.KeyEvent;
import org.junit.jupiter.api.Test;
import org.lwjgl.sdl.SDLKeycode;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class KeyShortcutTest {

    private static final int CONTROL = InputQuirks.EDIT_SHORTCUT_KEY_MODIFIER;
    /** Control on macOS, Command or the Windows key on other systems. */
    private static final int WRONG_CONTROL = (CONTROL == InputConstants.MOD_SUPER) ? InputConstants.MOD_CONTROL : InputConstants.MOD_SUPER;
    private static final KeyShortcut UNDO = KeyShortcut.of(InputConstants.KEYCODE_Z).withControl();

    @Test
    void needsTheKeyAndTheModifierOfThePlatform() {
        assertTrue(UNDO.matches(InputConstants.KEYCODE_Z, CONTROL));
        assertFalse(UNDO.matches(InputConstants.KEYCODE_Y, CONTROL));
        assertFalse(UNDO.matches(InputConstants.KEYCODE_Z, 0));
        assertFalse(UNDO.matches(InputConstants.KEYCODE_Z, WRONG_CONTROL));
    }

    @Test
    void eitherSideOfTheKeyboardAndLocksWork() {
        KeyShortcut redo = UNDO.withShift();
        assertTrue(redo.matches(InputConstants.KEYCODE_Z, CONTROL | SDLKeycode.SDL_KMOD_LSHIFT));
        assertTrue(redo.matches(InputConstants.KEYCODE_Z, CONTROL | SDLKeycode.SDL_KMOD_RSHIFT | InputConstants.MOD_CAPS_LOCK | InputConstants.MOD_NUM_LOCK));
    }

    @Test
    void additionalModifiersDontMatch() {
        assertFalse(UNDO.matches(InputConstants.KEYCODE_Z, CONTROL | SDLKeycode.SDL_KMOD_LSHIFT));
        // Windows reports AltGr as Control and Alt together, which types characters like "€" on many keyboard layouts
        assertFalse(UNDO.matches(InputConstants.KEYCODE_Z, CONTROL | SDLKeycode.SDL_KMOD_RALT));
        assertTrue(UNDO.withAlt().matches(InputConstants.KEYCODE_Z, CONTROL | SDLKeycode.SDL_KMOD_LALT));
        assertFalse(KeyShortcut.of(InputConstants.KEYCODE_F5).matches(InputConstants.KEYCODE_F5, CONTROL));
        assertTrue(KeyShortcut.of(InputConstants.KEYCODE_F5).matches(InputConstants.KEYCODE_F5, 0));
    }

    // The key in the Y position of a US keyboard types Z on a German one, and the other way around
    @Test
    void followsTheKeyboardLayoutInsteadOfThePosition() {
        assertTrue(UNDO.matches(new KeyEvent(InputConstants.KEY_Y, InputConstants.KEYCODE_Z, CONTROL, false)));
        assertFalse(UNDO.matches(new KeyEvent(InputConstants.KEY_Z, InputConstants.KEYCODE_Y, CONTROL, false)));
    }

}
