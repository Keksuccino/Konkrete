package de.keksuccino.persephone.rendering.blur;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BlurStyleTest {

    private static final int BLACK = 0xFF000000;
    private static final int WHITE = 0xFFFFFFFF;
    private static final int HALF_BLACK = 0x80000000;

    @ParameterizedTest
    @ValueSource(floats = {-1.0F, Float.NaN, Float.NEGATIVE_INFINITY})
    void invalidNumbersCountAsZero(float invalid) {
        BlurStyle style = BlurStyle.of(invalid).withOpacity(invalid).withHeader(invalid, WHITE);

        assertEquals(BlurStyle.of(0.0F).withOpacity(0.0F).withHeader(0.0F, WHITE), style);
        assertTrue(style.withEllipse(invalid).isEllipse());
    }

    @Test
    void opacityAndExponentAreLimited() {
        assertEquals(1.0F, BlurStyle.of(4.0F).withOpacity(3.0F).opacity());
        assertTrue(Float.isFinite(BlurStyle.of(4.0F).withEllipse(Float.POSITIVE_INFINITY).ellipseExponent()));
    }

    @Test
    void lastShapeWins() {
        assertFalse(BlurStyle.of(4.0F).withEllipse().withCorners(3.0F).isEllipse());
        assertTrue(BlurStyle.of(4.0F).withCorners(3.0F).withEllipse().isEllipse());
    }

    @Test
    void stylesThatChangeNothingAreInvisible() {
        BlurStyle nothing = BlurStyle.of(0.0F);

        assertFalse(nothing.isVisible());
        assertFalse(BlurStyle.of(4.0F).withOpacity(0.0F).isVisible());
        assertFalse(nothing.withHeader(0.0F, WHITE).isVisible());
        assertTrue(BlurStyle.of(4.0F).isVisible());
        assertTrue(nothing.withTint(HALF_BLACK).isVisible());
        assertTrue(nothing.withHeader(5.0F, HALF_BLACK).isVisible());
    }

    @Test
    void blurIsOnlyNeededWhereATintDoesNotHideIt() {
        BlurStyle opaque = BlurStyle.of(4.0F).withTint(BLACK);

        assertFalse(opaque.showsBlur());
        assertFalse(opaque.withHeader(5.0F, WHITE).showsBlur());
        assertFalse(BlurStyle.of(0.0F).withTint(HALF_BLACK).showsBlur());
        assertTrue(opaque.withTint(HALF_BLACK).showsBlur());
        assertTrue(opaque.withHeader(5.0F, HALF_BLACK).showsBlur());
    }

}
