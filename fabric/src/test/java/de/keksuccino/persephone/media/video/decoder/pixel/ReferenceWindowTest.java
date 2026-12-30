package de.keksuccino.persephone.media.video.decoder.pixel;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Motion vectors can point to any place inside or outside of a reference frame, and all pixels outside of it are copies of the closest one at its edge.
 */
class ReferenceWindowTest {

    private static final int ROUNDS = 3000;
    /** The largest area that the decoders need. */
    private static final int MAX_SIZE = 264;
    /** Filters load 8 bytes at once, so they can read so many bytes in front of and behind the area. */
    private static final int SLACK = 8;

    /**
     * @param pixelShift 0 for pixels with one byte, 1 for two.
     */
    @ParameterizedTest
    @ValueSource(ints = {0, 1})
    void pixelsOutsideOfTheFrameAreTheOnesAtItsEdge(int pixelShift) {
        Random random = new Random(1);
        // One object for all areas, like in the decoders, so nothing of the last area may stay
        ReferenceWindow window = new ReferenceWindow(pixelShift);
        int direct = 0;
        for (int round = 0; round < ROUNDS; round++) {
            int planeWidth = 1 + random.nextInt(random.nextBoolean() ? 9 : 80);
            int planeHeight = 1 + random.nextInt(random.nextBoolean() ? 9 : 80);
            int origin = random.nextInt(20);
            int stride = (planeWidth << pixelShift) + random.nextInt(20);
            byte[] plane = new byte[origin + (stride * planeHeight)];
            random.nextBytes(plane);
            byte[] before = plane.clone();
            boolean largest = (round % 100) == 0;
            int width = largest ? MAX_SIZE : (1 + random.nextInt(24));
            int height = largest ? MAX_SIZE : (1 + random.nextInt(24));
            // Most areas are anywhere from far away on one side to far away on the other one, and some are always inside of the frame if they fit
            int margin = (random.nextInt(4) == 0) ? 0 : 20;
            int x = randomPosition(random, planeWidth, width, margin);
            int y = randomPosition(random, planeHeight, height, margin);
            window.select(plane, origin, stride, planeWidth - 1, planeHeight - 1, x, y, width, height);
            boolean inside = (x >= 0) && (y >= 0) && ((x + width) <= planeWidth) && ((y + height) <= planeHeight);
            assertEquals(inside, ReferenceWindow.isInside(planeWidth - 1, planeHeight - 1, x, y, width, height));
            if (inside) {
                // Copying it would only take time
                assertSame(plane, window.pixels);
                direct++;
            } else {
                assertTrue(window.offset >= SLACK);
                assertTrue((window.offset + ((height - 1) * window.stride) + (width << pixelShift) + SLACK) <= window.pixels.length);
            }
            for (int row = 0; row < height; row++) {
                for (int column = 0; column < width; column++) {
                    int expected = origin + (Math.max(0, Math.min(planeHeight - 1, y + row)) * stride) + (Math.max(0, Math.min(planeWidth - 1, x + column)) << pixelShift);
                    int actual = window.offset + (row * window.stride) + (column << pixelShift);
                    for (int i = 0; i <= pixelShift; i++) {
                        if (window.pixels[actual + i] != plane[expected + i]) assertEquals(plane[expected + i], window.pixels[actual + i], planeWidth + "x" + planeHeight + ", area " + x + "," + y + " with " + width + "x" + height + ", pixel " + column + "," + row);
                    }
                }
            }
            assertArrayEquals(before, plane);
        }
        assertTrue(direct > (ROUNDS / 20));
    }

    private static int randomPosition(Random random, int planeSize, int size, int margin) {
        if ((margin == 0) && (size <= planeSize)) return random.nextInt(planeSize - size + 1);
        return random.nextInt(planeSize + size + (2 * margin)) - size - margin;
    }

}
