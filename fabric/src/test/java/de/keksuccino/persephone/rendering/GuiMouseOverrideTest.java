package de.keksuccino.persephone.rendering;

import org.joml.Matrix3x2f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class GuiMouseOverrideTest {

    @Test
    void mapsTheMouseIntoThePose() {
        GuiMouseOverride override = GuiMouseOverride.ofPose(100, 80, new Matrix3x2f().translate(40.0F, 20.0F).scale(2.0F), null);
        assertMouse(30, 30, override);
        // A position in the pose covers two units on the screen, and the mouse is over one of them
        assertEquals(101, override.toScreenX(30, 30));
        assertEquals(81, override.toScreenY(30, 30));
    }

    @Test
    void everyPositionMapsBackToTheScreenInMovedAndRotatedPoses() {
        Matrix3x2f[] poses = {new Matrix3x2f().translate(13.0F, -7.0F), new Matrix3x2f().translate(200.0F, 10.0F).rotate((float)Math.toRadians(90.0D)), new Matrix3x2f().translate(200.0F, 90.0F).scale(-1.0F, -1.0F)};
        for (Matrix3x2f pose : poses) {
            for (int x = 0; x < 50; x += 7) {
                GuiMouseOverride override = GuiMouseOverride.ofPose(x, 33, pose, null);
                assertEquals(x, override.toScreenX(override.mouseX(), override.mouseY()));
                assertEquals(33, override.toScreenY(override.mouseX(), override.mouseY()));
            }
        }
    }

    @Test
    void positionsOnTheScreenMapBackIntoThePose() {
        GuiMouseOverride override = GuiMouseOverride.ofPose(100, 80, new Matrix3x2f().translate(200.0F, 10.0F).rotate((float)Math.toRadians(90.0D)).scale(2.0F), null);
        for (int x = -20; x < 50; x += 7) {
            int screenX = override.toScreenX(x, 33);
            int screenY = override.toScreenY(x, 33);
            assertEquals(x, override.toLocalX(screenX, screenY));
            assertEquals(33, override.toLocalY(screenX, screenY));
        }
        GuiMouseOverride alone = GuiMouseOverride.ofPosition(5, 6, null);
        assertEquals(7, alone.toLocalX(7, 8));
        assertEquals(8, alone.toLocalY(7, 8));
        assertEquals(7, GuiMouseOverride.ofPose(1, 1, new Matrix3x2f().scale(0.0F), null).toLocalX(7, 8));
    }

    @Test
    void nestedPosesUseTheMouseOnTheScreenAndNotTheRoundedOneAroundThem() {
        // The outer pose is so big that its positions are far too coarse for the inner one
        GuiMouseOverride outer = GuiMouseOverride.ofPose(107, 53, new Matrix3x2f().scale(50.0F), null);
        assertMouse(2, 1, outer);
        assertMouse(107, 53, GuiMouseOverride.ofPose(outer.mouseX(), outer.mouseY(), new Matrix3x2f(), outer));
    }

    @Test
    void fixedPositionsStayInThePoseAroundThem() {
        GuiMouseOverride outer = GuiMouseOverride.ofPose(100, 80, new Matrix3x2f().translate(40.0F, 20.0F), null);
        GuiMouseOverride fixed = GuiMouseOverride.ofPosition(5, 6, outer);
        assertMouse(5, 6, fixed);
        assertEquals(45, fixed.toScreenX(5, 6));
        assertEquals(26, fixed.toScreenY(5, 6));
        // The mouse is at another place now, so poses inside of it have to use that one
        assertMouse(45, 26, GuiMouseOverride.ofPose(5, 6, new Matrix3x2f(), fixed));

        GuiMouseOverride alone = GuiMouseOverride.ofPosition(5, 6, null);
        assertEquals(7, alone.toScreenX(7, 8));
        assertEquals(8, alone.toScreenY(7, 8));
    }

    @Test
    void nothingIsHoveredInCollapsedPoses() {
        assertMouse(-1, -1, GuiMouseOverride.ofPose(100, 80, new Matrix3x2f().scale(0.0F), null));
    }

    private static void assertMouse(int x, int y, GuiMouseOverride override) {
        assertEquals(x, override.mouseX());
        assertEquals(y, override.mouseY());
    }

}
