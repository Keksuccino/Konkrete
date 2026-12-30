package de.keksuccino.persephone.media.video.decoder.grain;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GrainStrengthTest {

    /**
     * Most videos with film grain have two points at both ends. The fast way is only for lines, so it would be a waste if it didn't get used for them. Only very steep ones don't work with more than 8 bits.
     */
    @ParameterizedTest
    @ValueSource(ints = {8, 10, 12})
    void linesAreStraight(int bitDepth) {
        GrainStrength strength = new GrainStrength(bitDepth);
        for (int first = 0; first < 256; first += 5) {
            for (int last = 0; last < 256; last += 5) {
                strength.prepare(2, new int[] {0, 255}, new int[] {first, last});
                if ((bitDepth == 8) || (Math.abs(last - first) < 128)) assertTrue(strength.straight, first + " to " + last);
                assertEquals(first, strength.table[0]);
                assertEquals(last, strength.table[strength.table.length - 1]);
            }
        }
        strength.prepare(0, new int[0], new int[0]);
        assertTrue(strength.straight);
        strength.prepare(1, new int[] {100}, new int[] {30});
        assertTrue(strength.straight);
        strength.prepare(2, new int[] {50, 200}, new int[] {10, 20});
        assertFalse(strength.straight);
        strength.prepare(3, new int[] {0, 128, 255}, new int[] {10, 200, 20});
        assertFalse(strength.straight);
    }

    /**
     * Pictures with the same function as the last one skip most of the work.
     */
    @ParameterizedTest
    @ValueSource(ints = {8, 10})
    void theLastFunctionDoesNotStay(int bitDepth) {
        int[] values = {0, 100, 255};
        GrainStrength strength = new GrainStrength(bitDepth);
        for (int[] strengths : new int[][] {{0, 0, 0}, {9, 90, 7}, {9, 90, 7}, {9, 91, 7}, {5, 5, 5}, {9, 90, 7}, {3, 3, 3}}) {
            strength.prepare(3, values, strengths);
            assertEquals(strengths[0] == strengths[1], strength.straight);
            for (int i = 0; i < 3; i++) assertEquals(strengths[i], strength.table[values[i] << (bitDepth - 8)]);
            if ((bitDepth == 8) && !strength.straight) assertEquals(strengths[1] | (strengths[2] << 8), strength.pairs[100 | (255 << 8)]);
        }
    }

    static boolean isStraight(@NotNull FilmGrainParams params, int bitDepth) {
        GrainStrength strength = new GrainStrength(bitDepth);
        strength.prepare(params.numYPoints, params.pointYValue, params.pointYScaling);
        return strength.straight;
    }

}
