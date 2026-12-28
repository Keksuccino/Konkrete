package de.keksuccino.persephone.rendering;

import net.minecraft.client.gui.navigation.ScreenRectangle;
import org.joml.Matrix3x2f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class GuiElementsTest {

    @Test
    void boundsContainEveryUnitThatIsPartlyCovered() {
        Matrix3x2f pose = new Matrix3x2f();
        assertEquals(new ScreenRectangle(10, 20, 5, 6), GuiElements.getBounds(pose, 10.0F, 20.0F, 15.0F, 26.0F, null));
        // Covers parts of two units, although it's only one unit wide
        assertEquals(new ScreenRectangle(0, -1, 2, 1), GuiElements.getBounds(pose, 0.9F, -0.5F, 1.9F, -0.1F, null));
        assertEquals(new ScreenRectangle(3, 3, 1, 1), GuiElements.getBounds(pose, 3.2F, 3.2F, 3.4F, 3.4F, null));
    }

    @Test
    void boundsFollowThePose() {
        assertEquals(new ScreenRectangle(25, 47, 200, 40), GuiElements.getBounds(new Matrix3x2f().translate(5.0F, 7.0F).scale(2.0F), 10.0F, 20.0F, 110.0F, 40.0F, null));
        assertEquals(new ScreenRectangle(-10, -4, 9, 2), GuiElements.getBounds(new Matrix3x2f().scale(-1.0F, -1.0F), 1.0F, 2.0F, 10.0F, 4.0F, null));
        // A square around the origin is wider when it stands on its corner
        assertEquals(new ScreenRectangle(-15, -15, 30, 30), GuiElements.getBounds(new Matrix3x2f().rotate((float)Math.toRadians(45.0D)), -10.0F, -10.0F, 10.0F, 10.0F, null));
    }

    @Test
    void boundsEndAtTheScissor() {
        Matrix3x2f pose = new Matrix3x2f();
        ScreenRectangle scissor = new ScreenRectangle(5, 5, 10, 10);
        assertEquals(new ScreenRectangle(5, 8, 7, 7), GuiElements.getBounds(pose, 0.0F, 8.0F, 12.0F, 100.0F, scissor));
        assertNull(GuiElements.getBounds(pose, 15.0F, 5.0F, 20.0F, 10.0F, scissor));
        assertNull(GuiElements.getBounds(pose, 5.0F, 5.0F, 5.0F, 10.0F, null));
        assertNull(GuiElements.getBounds(pose, Float.NaN, 5.0F, Float.NaN, 10.0F, null));
    }

}
