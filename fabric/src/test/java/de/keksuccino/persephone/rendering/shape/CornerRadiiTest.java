package de.keksuccino.persephone.rendering.shape;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CornerRadiiTest {

    @Test
    void invalidRadiiAreSharp() {
        assertEquals(CornerRadii.NONE, new CornerRadii(-1.0F, Float.NaN, Float.NEGATIVE_INFINITY, -0.0F));
        assertSame(CornerRadii.NONE, CornerRadii.all(Float.NaN));
        assertTrue(new CornerRadii(-1.0F, 0.0F, 0.0F, 0.0F).isNone());
    }

    @Test
    void clampLimitsEveryCornerToHalfOfTheShorterSide() {
        assertEquals(new CornerRadii(2.0F, 5.0F, 0.0F, 5.0F), new CornerRadii(2.0F, 8.0F, 0.0F, 6.0F).clamp(30.0F, 10.0F));
        assertEquals(CornerRadii.all(5.0F), CornerRadii.FULL.clamp(10.0F, 30.0F));
        assertEquals(CornerRadii.NONE, CornerRadii.all(3.0F).clamp(-4.0F, 10.0F));
    }

    @Test
    void operationsWithoutEffectCreateNothing() {
        CornerRadii corners = new CornerRadii(1.0F, 2.0F, 3.0F, 4.0F);
        assertSame(corners, corners.clamp(8.0F, 20.0F));
        assertSame(corners, corners.scale(1.0F));
        assertSame(corners, corners.grow(0.0F));
        CornerRadii uniform = CornerRadii.all(3.0F);
        assertSame(uniform, uniform.flipHorizontally());
        assertSame(uniform, uniform.flipVertically());
    }

    @Test
    void infiniteRadiiStayValid() {
        assertEquals(CornerRadii.FULL, CornerRadii.FULL.scale(3.0F));
        assertEquals(CornerRadii.FULL, CornerRadii.FULL.grow(-5.0F));
        assertEquals(CornerRadii.NONE, CornerRadii.FULL.scale(0.0F));
    }

    @Test
    void growKeepsSharpCornersSharp() {
        CornerRadii corners = new CornerRadii(4.0F, 0.0F, 1.0F, 4.0F);
        assertEquals(new CornerRadii(6.0F, 0.0F, 3.0F, 6.0F), corners.grow(2.0F));
        assertEquals(new CornerRadii(2.0F, 0.0F, 0.0F, 2.0F), corners.grow(-2.0F));
    }

    @Test
    void flipsSwapTheRightCorners() {
        CornerRadii corners = new CornerRadii(1.0F, 2.0F, 3.0F, 4.0F);
        assertEquals(new CornerRadii(2.0F, 1.0F, 4.0F, 3.0F), corners.flipHorizontally());
        assertEquals(new CornerRadii(4.0F, 3.0F, 2.0F, 1.0F), corners.flipVertically());
    }

}
