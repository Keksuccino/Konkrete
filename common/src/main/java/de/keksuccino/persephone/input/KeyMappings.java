package de.keksuccino.persephone.input;

import com.mojang.blaze3d.platform.InputConstants;
import de.keksuccino.persephone.platform.Services;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.UnmodifiableView;
import java.time.Duration;
import java.util.concurrent.TimeUnit;
import java.util.Arrays;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

/**
 * Finds, changes and presses the keybinds of Minecraft and all mods. Everything here has to get called from the main thread.
 *
 * <pre>{@code
 * KeyMapping jump = KeyMappings.find("key.jump");
 * if (jump != null) KeyMappings.press(jump, Duration.ofSeconds(1));
 * }</pre>
 *
 * <p>To show the key of a keybind to the user, use {@link KeyMapping#getTranslatedKeyMessage()}.</p>
 */
public final class KeyMappings {

    /** The keybinds whose simulated press the game handles right now. */
    private static final Set<KeyMapping> PRESSING = Collections.newSetFromMap(new IdentityHashMap<>());

    private KeyMappings() {
    }

    /**
     * Returns all keybinds of the controls menu.
     */
    @UnmodifiableView
    @NotNull
    public static List<KeyMapping> getAll() {
        return Collections.unmodifiableList(Arrays.asList(Minecraft.getInstance().options.keyMappings));
    }

    /**
     * Also finds keybinds that a mod created but didn't add to the controls menu.
     *
     * @param name the internal name, for example {@code key.jump}. Spaces around it don't matter.
     */
    @Nullable
    public static KeyMapping find(@NotNull String name) {
        return KeyMapping.get(name.strip());
    }

    /**
     * Returns the key or mouse button of the keybind, which is {@link InputConstants#UNKNOWN} if it has none.
     */
    @NotNull
    public static InputConstants.Key getKey(@NotNull KeyMapping keyMapping) {
        return Services.PLATFORM.getKeyMappingKey(keyMapping);
    }

    /**
     * Changes the key of the keybind and saves the options of the game. Key modifiers, which only NeoForge has, get removed.
     *
     * @param key {@link InputConstants#UNKNOWN} to remove the key.
     */
    public static void setKey(@NotNull KeyMapping keyMapping, @NotNull InputConstants.Key key) {
        Services.PLATFORM.setKeyMappingKey(keyMapping, key);
        // Without this, the old key would still work, and the new one wouldn't
        KeyMapping.resetMapping();
        Minecraft.getInstance().options.save();
    }

    /**
     * Presses the keybind for a moment, long enough for the game to notice it.
     *
     * @see #press(KeyMapping, Duration)
     */
    @NotNull
    public static SimulatedKeyPress press(@NotNull KeyMapping keyMapping) {
        return press(keyMapping, Duration.ZERO);
    }

    /**
     * Presses the keybind as if the user did it and releases it after the given time.
     *
     * <p>If the keybind has a keyboard key, the game gets a normal press of that key. So it also triggers everything else that uses the key, and if a screen is open, the screen gets it first.
     * Mouse buttons never click into an open screen, they only trigger the keybinds that use them. Keybinds without a key and the ones with a key modifier (NeoForge) get triggered directly,
     * but NeoForge doesn't count the latter ones as held while the user doesn't hold the modifier.</p>
     *
     * <p>Does nothing if it gets called by something that reacts to a simulated press of the same keybind, because that would never end.</p>
     */
    @NotNull
    public static SimulatedKeyPress press(@NotNull KeyMapping keyMapping, @NotNull Duration duration) {
        SimulatedKeyPress press = new SimulatedKeyPress(KeyPressTarget.of(keyMapping), TimeUnit.NANOSECONDS.convert(duration), System::nanoTime);
        if (!PRESSING.add(keyMapping)) return press;
        try {
            press.start();
        } finally {
            PRESSING.remove(keyMapping);
        }
        return press;
    }

}
