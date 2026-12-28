package de.keksuccino.persephone.rendering.pixel;

import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PixelLineTest {

    @Test
    void straightLinesAreASinglePart() {
        assertEquals(List.of("2 3 5 1"), split(2, 3, 6, 3));
        assertEquals(List.of("2 3 5 1"), split(6, 3, 2, 3));
        assertEquals(List.of("2 -1 1 4"), split(2, 2, 2, -1));
        assertEquals(List.of("4 4 1 1"), split(4, 4, 4, 4));
    }

    @Test
    void otherLinesUseThePartsWithTheMostPixels() {
        assertEquals(List.of("0 0 1 1", "1 1 1 1", "2 2 1 1"), split(0, 0, 2, 2));
        assertEquals(List.of("0 0 2 1", "2 1 3 1", "5 2 2 1"), split(0, 0, 6, 2));
        assertEquals(List.of("0 0 1 2", "1 2 1 3", "2 5 1 2"), split(0, 0, 2, 6));
    }

    @Test
    void linesInAllDirectionsHaveNoGapsAndNoDuplicates() {
        for (int endX = -9; endX <= 9; endX++) {
            for (int endY = -9; endY <= 9; endY++) {
                Set<Long> pixels = new HashSet<>();
                int[] count = new int[1];
                PixelLine.split(0, 0, endX, endY, (x, y, width, height) -> {
                    assertTrue((width == 1) || (height == 1));
                    for (int i = 0; i < Math.max(width, height); i++) {
                        pixels.add(((long)(x + ((height == 1) ? i : 0)) << 32) | ((y + ((height == 1) ? 0 : i)) & 0xFFFFFFFFL));
                        count[0]++;
                    }
                });
                int length = Math.max(Math.abs(endX), Math.abs(endY)) + 1;
                assertEquals(length, count[0]);
                assertEquals(length, pixels.size());
                assertTrue(pixels.contains(0L));
                assertTrue(pixels.contains(((long)endX << 32) | (endY & 0xFFFFFFFFL)));
            }
        }
    }

    private static List<String> split(int x0, int y0, int x1, int y1) {
        List<String> parts = new ArrayList<>();
        PixelLine.split(x0, y0, x1, y1, (x, y, width, height) -> parts.add(x + " " + y + " " + width + " " + height));
        return parts;
    }

}
