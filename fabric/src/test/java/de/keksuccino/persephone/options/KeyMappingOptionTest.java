package de.keksuccino.persephone.options;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class KeyMappingOptionTest {

    private static final InputConstants.Key OLD_KEY = InputConstants.getKey("key.keyboard.g");
    private static final InputConstants.Key NEW_KEY = InputConstants.getKey("key.keyboard.h");

    private final KeyMapping keyMapping = new KeyMapping("key.persephone.test", OLD_KEY.getValue(), KeyMapping.Category.MISC);
    private final MinecraftOption option = new KeyMappingOption("key_key.persephone.test", this.keyMapping);

    @Test
    void newKeyWorksRightAwayAndOldOneDoesNot() {
        assertTrue(this.option.set("key.keyboard.h"));
        assertEquals("key.keyboard.h", this.option.get());
        KeyMapping.click(OLD_KEY);
        assertFalse(this.keyMapping.consumeClick());
        KeyMapping.click(NEW_KEY);
        assertTrue(this.keyMapping.consumeClick());
    }

    @Test
    void ignoresKeyModifiersOfNeoForge() {
        assertTrue(this.option.set("key.keyboard.h:CONTROL"));
        assertEquals("key.keyboard.h", this.option.get());
    }

    @Test
    void unknownKeysChangeNothing() {
        assertFalse(this.option.set("nonsense"));
        assertFalse(this.option.set("key.keyboard.nonsense"));
        assertFalse(this.option.set(""));
        assertEquals("key.keyboard.g", this.option.get());
    }

}
