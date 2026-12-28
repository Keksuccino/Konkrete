package de.keksuccino.persephone.rendering.pixel;

import org.junit.jupiter.api.Test;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PixelRandomTest {

    /**
     * Existing art depends on exactly these numbers.
     */
    @Test
    void theNumbersForASeedNeverChange() {
        PixelRandom random = new PixelRandom(7);
        for (int expected : new int[]{50271532, 266108690, -99180962, -1292661866, -2055376921}) assertEquals(expected, random.nextInt());
        random.setSeed(7);
        for (int expected : new int[]{196373, 1039487, 16389790, 11727755, 8748399}) assertEquals(expected / 16777216.0F, random.nextFloat());
        random.setSeed(7);
        assertEquals(10.0F + ((196373 / 16777216.0F) * 5.0F), random.range(10.0F, 15.0F));
        assertEquals(0, random.rangeInt(0, 9));
        assertEquals(1, random.sign());
        assertEquals(2, random.index(4));
        assertEquals("b", random.pick(List.of("a", "b")));
    }

    @Test
    void allMethodsStayInsideOfTheirRange() {
        PixelRandom random = new PixelRandom(42);
        for (int i = 0; i < 10_000; i++) {
            float value = random.nextFloat();
            assertTrue((value >= 0.0F) && (value < 1.0F));
            int whole = random.rangeInt(-2, 3);
            assertTrue((whole >= -2) && (whole <= 3));
            assertTrue(random.index(4) < 4);
        }
        assertEquals(7, random.rangeInt(7, 7));
        assertEquals(7, random.rangeInt(7, 5));
    }

}
