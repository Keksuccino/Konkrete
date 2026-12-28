package de.keksuccino.persephone.rendering.glsl;

import net.minecraft.client.gui.navigation.ScreenRectangle;
import org.joml.Matrix3x2f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GlslAreaTest {

    private static final Matrix3x2f NO_POSE = new Matrix3x2f();

    @Test
    void positionsStartAtTheBottomLeft() {
        GlslArea area = GlslArea.create(NO_POSE, 10.0F, 20.0F, 100.0F, 50.0F, null, 2.0D, 800, 600);
        assertNotNull(area);
        assertPosition(area, 20, 600 - 40 - 100, 200, 100);
        assertEquals(40, area.top());
        assertVisible(area, 20, 460, 200, 100);
        assertEquals(0.0D, area.toLocalX(10.0D));
        assertEquals(0.0D, area.toLocalY(70.0D));
        assertEquals(100.0D, area.toLocalY(20.0D));
    }

    @Test
    void fractionalScalesRoundDown() {
        GlslArea area = GlslArea.create(NO_POSE, 5.0F, 5.0F, 7.0F, 3.0F, null, 1.5D, 800, 600);
        assertNotNull(area);
        assertPosition(area, 7, 600 - 7 - 4, 10, 4);
    }

    @Test
    void onlyThePartOnTheScreenIsVisible() {
        GlslArea area = GlslArea.create(NO_POSE, -10.0F, 580.0F, 50.0F, 50.0F, null, 1.0D, 800, 600);
        assertNotNull(area);
        assertPosition(area, -10, -30, 50, 50);
        assertVisible(area, 0, 0, 40, 20);
        assertNull(GlslArea.create(NO_POSE, 800.0F, 0.0F, 50.0F, 50.0F, null, 1.0D, 800, 600));
        assertNull(GlslArea.create(NO_POSE, 0.0F, -50.0F, 50.0F, 50.0F, null, 1.0D, 800, 600));
    }

    @Test
    void theScissorCutsTheVisiblePartButMovesNothing() {
        GlslArea area = GlslArea.create(NO_POSE, 0.0F, 0.0F, 100.0F, 100.0F, new ScreenRectangle(10, 20, 30, 40), 2.0D, 800, 600);
        assertNotNull(area);
        assertPosition(area, 0, 400, 200, 200);
        assertVisible(area, 20, 600 - 120, 60, 80);
        assertNull(GlslArea.create(NO_POSE, 0.0F, 0.0F, 10.0F, 10.0F, new ScreenRectangle(10, 0, 30, 40), 2.0D, 800, 600));
    }

    @Test
    void thePoseMovesAndScales() {
        GlslArea scaled = GlslArea.create(new Matrix3x2f().translate(10.0F, 20.0F).scale(2.0F, 3.0F), 5.0F, 5.0F, 10.0F, 10.0F, null, 1.0D, 800, 600);
        assertNotNull(scaled);
        assertPosition(scaled, 20, 600 - 35 - 30, 20, 30);
        GlslArea mirrored = GlslArea.create(new Matrix3x2f().translate(100.0F, 0.0F).scale(-1.0F, 1.0F), 5.0F, 5.0F, 10.0F, 10.0F, null, 1.0D, 800, 600);
        assertNotNull(mirrored);
        assertPosition(mirrored, 85, 585, 10, 10);
    }

    @Test
    void rotatedAreasKeepTheirCenterAndSize() {
        Matrix3x2f pose = new Matrix3x2f().translate(200.0F, 300.0F).rotate((float)Math.toRadians(90.0D)).translate(-200.0F, -300.0F);
        GlslArea area = GlslArea.create(pose, 150.25F, 290.25F, 100.0F, 20.0F, null, 1.0D, 800, 600);
        assertNotNull(area);
        assertEquals(100, area.width(), 1);
        assertEquals(20, area.height(), 1);
        assertEquals(200, area.x() + (area.width() / 2), 1);
        assertEquals(300, area.y() + (area.height() / 2), 1);
    }

    @Test
    void theBoundsCoverWhatReallyGetsDrawn() {
        Matrix3x2f quarterTurn = new Matrix3x2f().translate(200.0F, 300.0F).rotate((float)Math.toRadians(90.0D)).translate(-200.0F, -300.0F);
        for (Matrix3x2f pose : new Matrix3x2f[]{new Matrix3x2f().translate(10.3F, 20.7F).scale(1.5F), quarterTurn, new Matrix3x2f(quarterTurn).rotate(0.3F)}) {
            GlslArea area = GlslArea.create(pose, 100.0F, 290.0F, 200.0F, 20.0F, null, 1.0D, 2000, 2000);
            ScreenRectangle bounds = GlslArea.getBounds(pose, 100.0F, 290.0F, 200.0F, 20.0F, null);
            assertNotNull(area);
            assertNotNull(bounds);
            assertTrue((bounds.left() <= area.x()) && (bounds.right() >= (area.x() + area.width())), bounds + " " + area);
            assertTrue((bounds.top() <= area.top()) && (bounds.bottom() >= (area.top() + area.height())), bounds + " " + area);
            assertTrue((bounds.width() <= (area.width() + 2)) && (bounds.height() <= (area.height() + 2)), bounds + " " + area);
        }
        assertNull(GlslArea.getBounds(quarterTurn, 100.0F, 290.0F, 200.0F, 20.0F, new ScreenRectangle(0, 0, 50, 50)));
    }

    private static void assertPosition(GlslArea area, int x, int y, int width, int height) {
        assertEquals("%s %s %s %s".formatted(x, y, width, height), "%s %s %s %s".formatted(area.x(), area.y(), area.width(), area.height()));
    }

    private static void assertVisible(GlslArea area, int x, int y, int width, int height) {
        assertEquals("%s %s %s %s".formatted(x, y, width, height), "%s %s %s %s".formatted(area.visibleX(), area.visibleY(), area.visibleWidth(), area.visibleHeight()));
    }

}
