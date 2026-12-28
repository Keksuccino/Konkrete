package de.keksuccino.persephone.rendering;

import de.keksuccino.persephone.lifecycle.ClientHooks;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class GuiShaderColorTest {

    @AfterEach
    void reset() {
        GuiShaderColor.reset();
    }

    @Test
    void tintsColors() {
        assertEquals(0x12345678, GuiShaderColor.apply(0x12345678));
        GuiShaderColor.set(0x80FF0000);
        assertEquals(0x80FF0000, GuiShaderColor.apply(-1));
        assertEquals(0x40330000, GuiShaderColor.apply(0x80336699));
    }

    @Test
    void nestedTintsGetCombinedAndRestored() {
        GuiShaderColor.runWith(0x80FFFFFF, () -> {
            GuiShaderColor.runWith(0x80FF0000, () -> assertEquals(0x40FF0000, GuiShaderColor.get()));
            assertEquals(0x80FFFFFF, GuiShaderColor.get());
        });
        assertThrows(IllegalStateException.class, () -> GuiShaderColor.runWith(0, () -> {
            throw new IllegalStateException();
        }));
        assertEquals(-1, GuiShaderColor.get());
    }

    @Test
    void forgottenTintsEndWithTheFrame() {
        GuiShaderColor.set(DrawableColor.RED);
        ClientHooks.FRAME_START.run();
        assertEquals(-1, GuiShaderColor.get());
    }

}
