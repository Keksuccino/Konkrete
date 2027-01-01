package de.keksuccino.persephone.input;

import com.mojang.blaze3d.platform.InputConstants;
import de.keksuccino.persephone.input.KeyNames.NamedKey;
import de.keksuccino.persephone.testing.TestInstances;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Mixins don't work in tests, so this reads the keys of Minecraft on its own.
 */
class KeyNamesTest {

    @Test
    void knowsKeysAndMouseButtons() throws ReflectiveOperationException {
        Map<String, NamedKey> names = KeyNames.read(getMinecraftKeys().stream());
        assertEquals(new NamedKey(InputConstants.Type.KEYBOARD, InputConstants.KEY_G), names.get("key.keyboard.g"));
        assertEquals(new NamedKey(InputConstants.Type.KEYBOARD, InputConstants.KEY_1), names.get("key.keyboard.1"));
        assertEquals(new NamedKey(InputConstants.Type.KEYBOARD, InputConstants.KEY_LSHIFT), names.get("key.keyboard.left.shift"));
        assertEquals(new NamedKey(InputConstants.Type.MOUSE, InputConstants.MOUSE_BUTTON_RIGHT), names.get("key.mouse.right"));
        assertEquals(new NamedKey(InputConstants.Type.MOUSE, InputConstants.MOUSE_BUTTON_4), names.get("key.mouse.4"));
    }

    @Test
    void listsAllKeysThatMinecraftKnows() throws ReflectiveOperationException {
        // Has no key in Minecraft, so this gets one with its number as name
        InputConstants.Key created = InputConstants.Type.KEYBOARD.getOrCreate(400);
        List<InputConstants.Key> all = getMinecraftKeys();
        List<InputConstants.Key> keys = KeyNames.selectNamed(all.stream()).toList();
        List<String> names = keys.stream().map(InputConstants.Key::getName).toList();
        assertTrue(all.contains(created));
        assertFalse(keys.contains(created));
        assertFalse(keys.contains(InputConstants.UNKNOWN));
        assertEquals(all.size() - 2, keys.size());
        assertEquals("key.keyboard.a", names.getFirst());
        assertTrue(names.indexOf("key.keyboard.end.call") < names.indexOf("key.mouse.left"));
    }

    // Minecraft only creates these buttons when someone presses them
    @Test
    void knowsExtraMouseButtonsBeforeTheyGetPressed() throws ReflectiveOperationException {
        Map<String, NamedKey> names = KeyNames.read(getMinecraftKeys().stream());
        assertEquals(new NamedKey(InputConstants.Type.MOUSE, 9), names.get("key.mouse.9"));
        assertEquals(new NamedKey(InputConstants.Type.MOUSE, 32), names.get("key.mouse.32"));
    }

    // InputConstants.getKey(name) would throw an exception for most of them, and create new keys for the others
    @ParameterizedTest
    @ValueSource(strings = {"", "71", "g", "key.keyboard", "key.keyboard.", "key.keyboard.G", "key.keyboard.01", "key.keyboard.+1", "key.keyboard.71", "key.keyboard.unknown", "key.keyboard.nothing", "key.mouse.0", "key.mouse.1", "key.mouse.33", "key.mouse.-1", "scancode.30"})
    void ignoresEverythingElse(String name) throws ReflectiveOperationException {
        assertFalse(KeyNames.read(getMinecraftKeys().stream()).containsKey(name));
    }

    // Other mods can create a key with the number 1, which gets the same name as the real one
    @Test
    void realKeysWinAgainstCreatedOnesWithTheSameName() throws ReflectiveOperationException {
        InputConstants.Key created = createKey("key.keyboard.1", 1);
        for (int index : new int[] {0, -1}) {
            List<InputConstants.Key> keys = getMinecraftKeys();
            keys.add((index < 0) ? keys.size() : index, created);
            assertEquals(new NamedKey(InputConstants.Type.KEYBOARD, InputConstants.KEY_1), KeyNames.read(keys.stream()).get("key.keyboard.1"));
        }
    }

    private static List<InputConstants.Key> getMinecraftKeys() throws ReflectiveOperationException {
        Field field = InputConstants.Type.class.getDeclaredField("map");
        field.setAccessible(true);
        List<InputConstants.Key> keys = new ArrayList<>();
        for (InputConstants.Type type : InputConstants.Type.values()) {
            for (Object key : ((Map<?, ?>)field.get(type)).values()) keys.add((InputConstants.Key)key);
        }
        return keys;
    }

    /**
     * Doesn't use the constructor, because it would replace the real key for all other tests too.
     */
    private static InputConstants.Key createKey(String name, int number) throws ReflectiveOperationException {
        InputConstants.Key key = TestInstances.allocate(InputConstants.Key.class);
        Map<String, Object> values = Map.of("name", name, "type", InputConstants.Type.KEYBOARD, "value", number);
        for (Map.Entry<String, Object> value : values.entrySet()) {
            Field field = InputConstants.Key.class.getDeclaredField(value.getKey());
            field.setAccessible(true);
            field.set(key, value.getValue());
        }
        return key;
    }

}
