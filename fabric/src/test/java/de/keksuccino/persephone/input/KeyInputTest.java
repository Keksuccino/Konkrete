package de.keksuccino.persephone.input;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertFalse;

class KeyInputTest {

    // Vanilla throws an exception for numbers outside of the list of SDL
    @ParameterizedTest
    @ValueSource(ints = {Integer.MIN_VALUE, -1, 0, 512, Integer.MAX_VALUE})
    void impossibleKeysAreNeverDown(int key) {
        assertFalse(KeyInput.isDown(key));
    }

}
