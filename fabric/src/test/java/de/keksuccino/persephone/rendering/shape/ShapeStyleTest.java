package de.keksuccino.persephone.rendering.shape;

import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ShapeStyleTest {

    private static final float EPSILON = 1.0E-4F;
    private static final int RED = 0xFFFF0000;
    private static final Identifier TEXTURE = Identifier.fromNamespaceAndPath("persephone", "test");

    @Test
    void changesKeepTheOriginalAndEverythingElse() {
        ShapeStyle original = ShapeStyle.filled(RED).withCorners(3.0F).withOutline(1.0F, 0xFF00FF00).withShadow(0xFF0000FF, 4.0F, 1.0F, 2.0F, 3.0F).withTexture(TEXTURE, 0.1F, 0.2F, 0.3F, 0.4F).withOpacity(0.5F);
        ShapeStyle changed = original.withFill(-1);
        assertEquals(RED, original.fillTopLeft);
        assertEquals(-1, changed.fillBottomRight);
        assertEquals(CornerRadii.all(3.0F), changed.corners);
        assertEquals(1.0F, changed.outlineThickness);
        assertEquals(0xFF00FF00, changed.outlineColor);
        assertEquals(0xFF0000FF, changed.shadowColor);
        assertEquals(4.0F, changed.shadowBlur);
        assertEquals(1.0F, changed.shadowOffsetX);
        assertEquals(2.0F, changed.shadowOffsetY);
        assertEquals(3.0F, changed.shadowSpread);
        assertEquals(TEXTURE, changed.texture);
        assertEquals(0.1F, changed.minU);
        assertEquals(0.2F, changed.minV);
        assertEquals(0.3F, changed.maxU);
        assertEquals(0.4F, changed.maxV);
        assertEquals(0.5F, changed.opacity);
    }

    @Test
    void cornersAndEllipsesReplaceEachOther() {
        ShapeStyle ellipse = ShapeStyle.filled(RED).withCorners(3.0F).withEllipse();
        assertEquals(2.0F, ellipse.ellipseExponent);
        assertEquals(0.0F, ellipse.withCorners(1.0F).ellipseExponent);
    }

    @Test
    void invalidExponentsNeverMakeARectangle() {
        for (float exponent : new float[]{Float.NaN, 0.0F, -3.0F}) assertTrue(ShapeStyle.filled(RED).withEllipse(exponent).ellipseExponent > 0.0F);
        assertTrue(Float.isFinite(ShapeStyle.filled(RED).withEllipse(Float.POSITIVE_INFINITY).ellipseExponent));
    }

    @Test
    void arcsHaveAMiddleAndAHalfLength() {
        assertArc(0.0F, 45.0F, ShapeStyle.filled(RED).withArc(-45.0F, 90.0F));
        // Counterclockwise from the top to the left
        assertArc(-135.0F, 45.0F, ShapeStyle.filled(RED).withArc(-90.0F, -90.0F));
        assertArc(90.0F, 180.0F, ShapeStyle.filled(RED).withArc(-90.0F, 360.0F));
        assertEquals((float)Math.PI, ShapeStyle.filled(RED).withArc(0.0F, 1000.0F).arcHalfLength);
    }

    @Test
    void endlessRotationKeepsArcAnglesSmall() {
        assertArc(100.0F, 5.0F, ShapeStyle.filled(RED).withArc((360.0F * 1000.0F) + 95.0F, 10.0F));
    }

    @Test
    void arcsTurnRectanglesIntoEllipsesButKeepOtherExponents() {
        assertEquals(2.0F, ShapeStyle.filled(RED).withArc(0.0F, 10.0F).ellipseExponent);
        assertEquals(4.0F, ShapeStyle.filled(RED).withEllipse(4.0F).withArc(0.0F, 10.0F).ellipseExponent);
    }

    @Test
    void texturesNeedAFillToBeVisible() {
        assertTrue(ShapeStyle.outlined(1.0F, RED).withTexture(TEXTURE).hasFill());
        assertEquals(RED, ShapeStyle.filled(RED).withTexture(TEXTURE).fillTopLeft);
    }

    @Test
    void detectsStylesThatDrawNothing() {
        assertTrue(ShapeStyle.filled(RED).isVisible());
        assertTrue(ShapeStyle.filled(0).withVerticalGradient(0, RED).isVisible());
        assertTrue(ShapeStyle.outlined(1.0F, RED).isVisible());
        assertTrue(ShapeStyle.filled(0).withGlow(RED, 3.0F).isVisible());
        assertFalse(ShapeStyle.filled(0x00FFFFFF).isVisible());
        assertFalse(ShapeStyle.outlined(0.0F, RED).isVisible());
        assertFalse(ShapeStyle.outlined(1.0F, 0).isVisible());
        assertFalse(ShapeStyle.filled(RED).withOpacity(0.0F).isVisible());
        assertFalse(ShapeStyle.filled(RED).withOpacity(Float.NaN).isVisible());
        assertFalse(ShapeStyle.filled(RED).withArc(20.0F, 0.0F).isVisible());
        // Only ellipses have arcs
        assertTrue(ShapeStyle.filled(RED).withArc(20.0F, 0.0F).withCorners(1.0F).isVisible());
    }

    private static void assertArc(float middle, float halfLength, ShapeStyle style) {
        assertEquals(Math.toRadians(middle), style.arcMiddle, EPSILON);
        assertEquals(Math.toRadians(halfLength), style.arcHalfLength, EPSILON);
    }

}
