package de.keksuccino.persephone.rendering.pixel;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PixelSpriteTest {

    private static final int A = 0xFF112233;
    private static final int B = 0x80445566;
    private static final PixelPalette PALETTE = PixelPalette.builder().rgb('a', 0x00112233).rgb('b', 0xFF445566, 0x80).build();
    private static final PixelSprite SPRITE = PixelSprite.of("ab.", "?aa");

    @Test
    void charactersWithoutAColorAreTransparent() {
        assertArrayEquals(new int[]{A, B, 0, 0, A, A}, SPRITE.toPixels(PALETTE));
        assertEquals(B, SPRITE.getColor(PALETTE, 1, 0));
        assertEquals('?', SPRITE.getCode(0, 1));
    }

    @Test
    void rotatesToTheRight() {
        PixelSprite rotated = SPRITE.rotateClockwise();
        assertEquals(2, rotated.getWidth());
        assertEquals(3, rotated.getHeight());
        assertArrayEquals(new int[]{0, A, A, B, A, 0}, rotated.toPixels(PALETTE));
    }

    @Test
    void codeCanCreateSprites() {
        assertArrayEquals(SPRITE.toPixels(PALETTE), PixelSprite.of(3, 2, "ab.?aa".toCharArray()).toPixels(PALETTE));
    }

    @Test
    void rejectsBrokenSprites() {
        assertThrows(IllegalArgumentException.class, () -> PixelSprite.of("ab", "a"));
        assertThrows(IllegalArgumentException.class, PixelSprite::of);
        assertThrows(IllegalArgumentException.class, () -> PixelSprite.of("", ""));
        assertThrows(IllegalArgumentException.class, () -> PixelSprite.of("a\u00E9"));
        assertThrows(IllegalArgumentException.class, () -> PixelSprite.of(2, 2, new char[3]));
        assertThrows(IllegalArgumentException.class, () -> PixelPalette.builder().rgb('\u00E9', 0));
    }

    @Test
    void palettesWithTheSameColorsAreEqual() {
        PixelPalette same = PixelPalette.builder().argb('a', A).argb('b', B).build();
        assertEquals(PALETTE, same);
        assertEquals(PALETTE.hashCode(), same.hashCode());
        assertEquals(PALETTE, PALETTE.toBuilder().build());
        PixelPalette changed = PALETTE.withColor('a', -1);
        assertNotEquals(PALETTE, changed);
        assertEquals(-1, changed.getColor('a'));
        assertEquals(A, PALETTE.getColor('a'));
        assertEquals(0, PALETTE.getColor('\u00E9'));
    }

}
