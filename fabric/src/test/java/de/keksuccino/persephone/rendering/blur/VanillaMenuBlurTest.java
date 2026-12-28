package de.keksuccino.persephone.rendering.blur;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VanillaMenuBlurTest {

    @Test
    void innerActionDoesNotUnblockTheOuterOne() {
        VanillaMenuBlur.runWithout(() -> {
            VanillaMenuBlur.runWithout(() -> assertTrue(VanillaMenuBlur.isBlocked()));
            assertTrue(VanillaMenuBlur.isBlocked());
        });

        assertFalse(VanillaMenuBlur.isBlocked());
    }

    @Test
    void failedActionDoesNotBlockTheBlurForever() {
        assertThrows(IllegalStateException.class, () -> VanillaMenuBlur.runWithout(() -> {
            throw new IllegalStateException();
        }));

        assertFalse(VanillaMenuBlur.isBlocked());
    }

}
