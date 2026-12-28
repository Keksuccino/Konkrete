package de.keksuccino.persephone.input;

import com.mojang.blaze3d.platform.InputConstants;
import de.keksuccino.persephone.mixin.mixins.common.client.AccessorMixinKeyMapping;
import de.keksuccino.persephone.mixin.mixins.common.client.AccessorMixinToggleKeyMapping;
import de.keksuccino.persephone.platform.Services;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ToggleKeyMapping;
import net.minecraft.client.input.KeyEvent;
import org.jetbrains.annotations.NotNull;

/**
 * The way a {@link SimulatedKeyPress} presses a keybind.
 */
interface KeyPressTarget {

    void press();

    /**
     * Gets called every tick to press the keybind again if something released it, for example a screen that opened.
     */
    void hold();

    void release();

    @NotNull
    static KeyPressTarget of(@NotNull KeyMapping keyMapping) {
        // NeoForge would give the press to a keybind that uses the same key without the modifier
        if (keyMapping.isUnbound() || Services.PLATFORM.hasKeyModifier(keyMapping)) return new Direct(keyMapping);
        InputConstants.Key key = KeyMappings.getKey(keyMapping);
        return (key.getType() == InputConstants.Type.MOUSE) ? new MouseButton(keyMapping, key) : new KeyboardKey(keyMapping, key);
    }

    /**
     * Keybinds that the user switched to toggle mode, like sneaking, change their state with every press, so pressing them again would turn them off.
     */
    private static boolean needsNewPress(@NotNull KeyMapping keyMapping) {
        return !keyMapping.isDown() && !((keyMapping instanceof ToggleKeyMapping) && ((AccessorMixinToggleKeyMapping)keyMapping).get_needsToggle_Persephone().getAsBoolean());
    }

    record KeyboardKey(@NotNull KeyMapping keyMapping, @NotNull InputConstants.Key key) implements KeyPressTarget {

        @Override
        public void press() {
            this.send(InputConstants.PRESS);
        }

        @Override
        public void hold() {
            if (needsNewPress(this.keyMapping)) KeyMapping.set(this.key, true);
        }

        @Override
        public void release() {
            this.send(InputConstants.RELEASE);
            // If a screen used the release, the game didn't get it
            KeyMapping.set(this.key, false);
        }

        private void send(int action) {
            Minecraft minecraft = Minecraft.getInstance();
            minecraft.keyboardHandler.keyPress(minecraft.getWindow().handle(), action, new KeyEvent(this.key.getValue(), KeyInput.getKeycode(this.key.getValue()), 0, false));
        }

    }

    record MouseButton(@NotNull KeyMapping keyMapping, @NotNull InputConstants.Key key) implements KeyPressTarget {

        @Override
        public void press() {
            KeyMapping.set(this.key, true);
            KeyMapping.click(this.key);
        }

        @Override
        public void hold() {
            if (needsNewPress(this.keyMapping)) KeyMapping.set(this.key, true);
        }

        @Override
        public void release() {
            KeyMapping.set(this.key, false);
        }

    }

    record Direct(@NotNull KeyMapping keyMapping) implements KeyPressTarget {

        @Override
        public void press() {
            this.keyMapping.setDown(true);
            AccessorMixinKeyMapping accessor = (AccessorMixinKeyMapping)this.keyMapping;
            accessor.set_clickCount_Persephone(accessor.get_clickCount_Persephone() + 1);
        }

        @Override
        public void hold() {
            if (needsNewPress(this.keyMapping)) this.keyMapping.setDown(true);
        }

        @Override
        public void release() {
            this.keyMapping.setDown(false);
        }

    }

}
