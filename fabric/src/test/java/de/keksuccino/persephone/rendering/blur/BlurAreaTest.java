package de.keksuccino.persephone.rendering.blur;

import de.keksuccino.persephone.rendering.scissor.ScissorShape;
import de.keksuccino.persephone.rendering.transform.PoseUtils;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import org.joml.Matrix3x2f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class BlurAreaTest {

    private static final BlurStyle STYLE = BlurStyle.of(4.0F);

    @Test
    void scaledPoseScalesPositionAndSize() {
        BlurArea area = create(new Matrix3x2f().translate(100.0F, 50.0F).scale(2.0F), 10.0F, 20.0F, 30.0F, 40.0F);

        assertEquals(150.0F, area.centerX());
        assertEquals(130.0F, area.centerY());
        assertEquals(30.0F, area.halfWidth());
        assertEquals(40.0F, area.halfHeight());
        assertEquals(30.0F, area.extentX());
        assertEquals(40.0F, area.extentY());
        assertEquals(2.0F, area.scale());
    }

    @Test
    void extentsCoverTheRotatedArea() {
        Matrix3x2f pose = new Matrix3x2f();
        PoseUtils.rotateAround(pose, 150.0F, 110.0F, 90.0F);
        BlurArea area = create(pose, 100.0F, 100.0F, 100.0F, 20.0F);

        assertEquals(50.0F, area.halfWidth(), 1.0E-3F);
        assertEquals(10.0F, area.halfHeight(), 1.0E-3F);
        assertEquals(10.0F, area.extentX(), 1.0E-3F);
        assertEquals(50.0F, area.extentY(), 1.0E-3F);
    }

    @Test
    void extentsReachExactlyToTheCornersOfATiltedArea() {
        Matrix3x2f pose = new Matrix3x2f().scale(1.5F, 0.75F);
        PoseUtils.rotateAndTilt(pose, 500.0F, 500.0F, 315.0F, -60.0F, 30.0F);
        BlurArea area = create(pose, 400.0F, 490.0F, 200.0F, 20.0F);

        float maxX = Float.NEGATIVE_INFINITY;
        float maxY = Float.NEGATIVE_INFINITY;
        for (float x : new float[]{400.0F, 600.0F}) {
            for (float y : new float[]{490.0F, 510.0F}) {
                maxX = Math.max(maxX, (pose.m00() * x) + (pose.m10() * y) + pose.m20());
                maxY = Math.max(maxY, (pose.m01() * x) + (pose.m11() * y) + pose.m21());
            }
        }
        assertEquals(maxX, area.centerX() + area.extentX(), 1.0E-2F);
        assertEquals(maxY, area.centerY() + area.extentY(), 1.0E-2F);
    }

    @Test
    void invisibleAreasGetIgnored() {
        Matrix3x2f pose = new Matrix3x2f();
        assertNull(create(pose, 0.0F, 0.0F, 0.0F, 10.0F));
        assertNull(create(pose, 0.0F, 0.0F, 10.0F, -5.0F));
        assertNull(create(pose, 0.0F, 0.0F, Float.NaN, 10.0F));
        assertNull(create(pose, Float.NaN, 0.0F, 10.0F, 10.0F));
        assertNull(create(pose, 0.0F, 0.0F, Float.POSITIVE_INFINITY, 10.0F));
        assertNull(BlurArea.of(pose, 0.0F, 0.0F, 10.0F, 10.0F, STYLE.withOpacity(0.0F), null, null));
        assertNotNull(BlurArea.of(pose, 0.0F, 0.0F, 10.0F, 10.0F, BlurStyle.of(0.0F).withTint(0xFFFFFFFF), null, null));
    }

    @Test
    void areasOutsideOfTheScissorGetIgnored() {
        Matrix3x2f pose = new Matrix3x2f();
        ScreenRectangle scissor = new ScreenRectangle(20, 20, 10, 10);
        ScissorShape empty = ScissorShape.ofRectangle(0.0F, 0.0F, 0.0F, 0.0F);

        assertNull(BlurArea.of(pose, 0.0F, 0.0F, 20.0F, 20.0F, STYLE, scissor, null));
        assertNull(BlurArea.of(pose, 0.0F, 0.0F, 25.0F, 25.0F, STYLE, scissor, empty));
        assertNotNull(BlurArea.of(pose, 0.0F, 0.0F, 25.0F, 25.0F, STYLE, scissor, null));
    }

    /** The rotation of such an area can't get inverted, so it would show up in its full size instead of not at all. */
    @Test
    void areaThatIsOnlySeenFromTheSideGetsIgnored() {
        Matrix3x2f pose = new Matrix3x2f();
        PoseUtils.rotateAndTilt(pose, 50.0F, 50.0F, 45.0F, 90.0F, 0.0F);

        assertNull(create(pose, 0.0F, 0.0F, 100.0F, 100.0F));
    }

    private static BlurArea create(Matrix3x2f pose, float x, float y, float width, float height) {
        return BlurArea.of(pose, x, y, width, height, STYLE, null, null);
    }

}
