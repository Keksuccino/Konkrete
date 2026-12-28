package de.keksuccino.persephone.rendering;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class GuiTexturesTest {

    @Test
    void coveringOnlyHidesTheSideThatDoesNotFit() {
        // A wide texture in a square loses the half of its width
        assertEquals(0.5F, GuiTextures.getHiddenPart(100.0F, 100.0F, 200.0F, 100.0F), 1.0E-6F);
        assertEquals(0.0F, GuiTextures.getHiddenPart(100.0F, 100.0F, 100.0F, 200.0F), 1.0E-6F);
        // The size of the texture doesn't matter, only its proportions
        assertEquals(0.5F, GuiTextures.getHiddenPart(1000.0F, 1000.0F, 2.0F, 1.0F), 1.0E-6F);
        assertEquals(0.0F, GuiTextures.getHiddenPart(1920.0F, 1080.0F, 3840.0F, 2160.0F), 1.0E-6F);
    }

}
