package de.keksuccino.persephone.media.video.av1.parse;

import org.junit.jupiter.api.Test;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;

/** All lengths have to work, and nothing around the run may change. */
class RunsTest {

    @Test
    void fillsOnlyTheRun() {
        for (int length = 1; length <= 40; length++) {
            byte[] bytes = new byte[50];
            Runs.fill(bytes, 5, length, 0x1C3);
            int[] ints = new int[50];
            Runs.fill(ints, 5, length, -7);
            byte[] expectedBytes = new byte[50];
            Arrays.fill(expectedBytes, 5, 5 + length, (byte) 0xC3);
            int[] expectedInts = new int[50];
            Arrays.fill(expectedInts, 5, 5 + length, -7);
            assertArrayEquals(expectedBytes, bytes);
            assertArrayEquals(expectedInts, ints);
        }
    }

    @Test
    void fillsOnlyTheRectangle() {
        for (int width = 1; width <= 20; width++) {
            byte[] actual = new byte[32 * 8];
            Runs.fillRows(actual, 32 + 5, 32, width, 6, 0xC3);
            byte[] expected = new byte[32 * 8];
            for (int row = 1; row < 7; row++) {
                Arrays.fill(expected, (row * 32) + 5, (row * 32) + 5 + width, (byte) 0xC3);
            }
            assertArrayEquals(expected, actual);
        }
    }

}
