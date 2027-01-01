package de.keksuccino.persephone.input;

import com.mojang.blaze3d.platform.InputConstants;
import de.keksuccino.persephone.mixin.mixins.common.client.AccessorMixinInputConstantsType;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.util.stream.Stream;

/**
 * Knows all keys and mouse buttons of Minecraft and their names, like {@code key.keyboard.g} and {@code key.mouse.left}.
 *
 * <p><b>Names that people entered must never get to {@link InputConstants#getKey(String)}.</b> It throws exceptions for most of the unknown ones. For names with a number in them, it creates a new key, which can replace a real one.
 * For example, after {@code getKey("key.keyboard.01")}, the name {@code key.keyboard.1} belongs to a key that no keyboard has, so keybinds with the real one stop working. {@link InputConstants.Type#getOrCreate(int)} does the same for
 * numbers without a key, so never go through all numbers with it. That's why this only reads the existing keys, which never changes anything in Minecraft and works in every thread.</p>
 */
final class KeyNames {

    private static final String KEYBOARD_PREFIX = "key.keyboard.";
    private static final String MOUSE_PREFIX = "key.mouse.";
    /** SDL has one bit for every button, so there can't be more. */
    private static final int MAX_MOUSE_BUTTONS = Integer.SIZE;

    /** NULL until something needs the names for the first time. */
    @Nullable
    private static volatile Map<String, NamedKey> names;

    private KeyNames() {
    }

    /**
     * @return NULL if Minecraft has no key with that name.
     */
    @Nullable
    static NamedKey find(@NotNull String name) {
        Map<String, NamedKey> current = names;
        if (current == null) {
            // Can only fail if the main thread adds a key to the map of Minecraft right now, and then the next call tries it again
            current = read(getAllKeys());
            names = current;
        }
        return current.get(name);
    }

    /**
     * @param keys All keys that Minecraft knows right now.
     */
    @NotNull
    static Map<String, NamedKey> read(@NotNull Stream<InputConstants.Key> keys) {
        Map<String, NamedKey> names = new HashMap<>();
        selectNamed(keys).forEach(key -> names.put(key.getName(), new NamedKey(key.getType(), key.getValue())));
        // Minecraft only creates these when someone presses them for the first time, always with these names
        for (int button = InputConstants.MOUSE_BUTTON_8 + 1; button <= MAX_MOUSE_BUTTONS; button++) names.put(MOUSE_PREFIX + button, new NamedKey(InputConstants.Type.MOUSE, button));
        return Map.copyOf(names);
    }

    /**
     * See {@link KeyInput#getKeys()}.
     */
    @NotNull
    static Stream<InputConstants.Key> getKeys() {
        return selectNamed(getAllKeys());
    }

    /**
     * The numbers of the keys already have a good order, with letters and digits first and keys that nearly no keyboard has at the end.
     */
    @NotNull
    static Stream<InputConstants.Key> selectNamed(@NotNull Stream<InputConstants.Key> keys) {
        return keys.filter(KeyNames::hasRealName).sorted(Comparator.comparing(InputConstants.Key::getType).thenComparingInt(InputConstants.Key::getValue));
    }

    /**
     * Keys that Minecraft doesn't know have their number as name, which isn't the same in all versions of the game. They can also have the name of a real key, like the key with the number 1, which would get the name
     * {@code key.keyboard.1}. Mouse buttons are different, because their number is the name that players know.
     */
    private static boolean hasRealName(@NotNull InputConstants.Key key) {
        return !key.equals(InputConstants.UNKNOWN) && !key.getName().equals(KEYBOARD_PREFIX + key.getValue());
    }

    @NotNull
    private static Stream<InputConstants.Key> getAllKeys() {
        return Stream.of(InputConstants.Type.values()).flatMap(type -> ((AccessorMixinInputConstantsType)(Object)type).get_map_Persephone().values().stream());
    }

    /**
     * @param number For the keyboard, one of the {@code KEY_} constants in {@link InputConstants}, and one of the {@code MOUSE_BUTTON_} constants for the mouse.
     */
    record NamedKey(@NotNull InputConstants.Type type, int number) {
    }

}
