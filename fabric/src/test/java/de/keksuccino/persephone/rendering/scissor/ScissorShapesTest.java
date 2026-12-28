package de.keksuccino.persephone.rendering.scissor;

import de.keksuccino.persephone.rendering.transform.PoseUtils;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import org.joml.Matrix3x2f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Only covers what works without mixins, because scissors get their shape from one. */
class ScissorShapesTest {

    @Test
    void posesThatOnlyMoveAndScaleStayUnchanged() {
        assertNull(ScissorShapes.transform(new Matrix3x2f(), 0, 0, 10, 10));
        assertNull(ScissorShapes.transform(new Matrix3x2f().translate(30.0F, -4.0F).scale(2.5F, 0.5F), 0, 0, 10, 10));
    }

    @Test
    void mirroredScissorsKeepAPositiveSize() {
        assertEquals(new ScreenRectangle(-10, 5, 9, 7), ScissorShapes.transform(new Matrix3x2f().scale(-1.0F, 1.0F), 1, 5, 10, 12));
        // The sine of 180 degrees isn't exactly 0 with floats, which must not make the scissor bigger
        Matrix3x2f pose = new Matrix3x2f();
        PoseUtils.rotateAround(pose, 200.0F, 150.0F, 180.0F);
        assertEquals(new ScreenRectangle(190, 100, 60, 100), ScissorShapes.transform(pose, 150, 100, 210, 200));
    }

    @Test
    void boundsContainTheWholeShape() {
        assertEquals(new ScreenRectangle(1, 2, 3, 3), ScissorShapes.getBounds(ScissorShape.ofConvexPolygon(new float[]{1.5F, 3.2F, 2.0F}, new float[]{2.9F, 3.0F, 4.1F})));
        // Rounding errors don't count
        assertEquals(new ScreenRectangle(1, 2, 3, 4), ScissorShapes.getBounds(ScissorShape.ofRectangle(0.99999F, 1.99999F, 4.00001F, 6.00001F)));
        assertEquals(new ScreenRectangle(0, 0, 0, 0), ScissorShapes.getBounds(ScissorShape.ofRectangle(5.0F, 5.0F, 5.0F, 5.0F)));
    }

}
