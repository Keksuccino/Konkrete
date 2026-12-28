package de.keksuccino.persephone.input;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

class KeyMappingsTest {

    private static final KeyMapping KEY_MAPPING = new KeyMapping("persephone.test.key_mappings", InputConstants.Type.MOUSE, InputConstants.MOUSE_BUTTON_LEFT, KeyMapping.Category.MISC);

    @Test
    void findsKeyMappingsByNameAndIgnoresOuterWhitespace() {
        assertSame(KEY_MAPPING, KeyMappings.find("persephone.test.key_mappings"));
        assertSame(KEY_MAPPING, KeyMappings.find(" \tpersephone.test.key_mappings\n"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "  ", "PERSEPHONE.TEST.KEY_MAPPINGS", "persephone.test.key", "persephone.test.key_mappings.other"})
    void otherNamesFindNothing(String name) {
        assertNull(KeyMappings.find(name));
    }

}
