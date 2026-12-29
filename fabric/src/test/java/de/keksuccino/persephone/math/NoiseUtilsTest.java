package de.keksuccino.persephone.math;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class NoiseUtilsTest {

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 2, -1, 123456789})
    void hashesAreSpreadEvenlyAndIndependent(int seed) {
        int[] buckets = new int[10];
        double correlationX = 0.0D;
        double correlationY = 0.0D;
        double correlationSeed = 0.0D;
        for (int x = -100; x < 100; x++) {
            for (int y = -100; y < 100; y++) {
                float value = NoiseUtils.hash(x, y, seed);
                buckets[(int) (value * 10.0F)]++;
                correlationX += (value - 0.5D) * (NoiseUtils.hash(x + 1, y, seed) - 0.5D);
                correlationY += (value - 0.5D) * (NoiseUtils.hash(x, y + 1, seed) - 0.5D);
                correlationSeed += (value - 0.5D) * (NoiseUtils.hash(x, y, seed + 1) - 0.5D);
            }
        }
        for (int bucket : buckets) assertEquals(4_000, bucket, 400);
        // Identical values would give 1/12 (0.083) here
        assertEquals(0.0D, correlationX / 40_000.0D, 0.004D);
        assertEquals(0.0D, correlationY / 40_000.0D, 0.004D);
        assertEquals(0.0D, correlationSeed / 40_000.0D, 0.004D);
    }

    @Test
    void differentSeedsNeverLookSimilar() {
        // A hash that uses the seed only once has very similar patterns for these seeds
        for (int[] seeds : new int[][]{{289, 382}, {0, 1}, {1, 2}, {-1, 1}}) {
            double correlation = 0.0D;
            for (int i = 0; i < 10_000; i++) correlation += (NoiseUtils.hash(i % 100, i / 100, seeds[0]) - 0.5D) * (NoiseUtils.hash(i % 100, i / 100, seeds[1]) - 0.5D);
            assertEquals(0.0D, correlation / 10_000.0D, 0.005D);
        }
    }

    @Test
    void sameInputGivesTheSameResultEverywhere() {
        // Things that get built from these values have to look the same after every start and on every computer
        assertEquals(List.of(0.5081244F, 0.76827455F, 0.5445527F, 0.8625991F), List.of(NoiseUtils.hash(1, 0), NoiseUtils.hash(0, 1), NoiseUtils.hash(-17, 23), NoiseUtils.hash(5, 5, 42)));
    }

    @Test
    void noiseBlendsSmoothlyInBothDirections() {
        float left = MathUtils.lerp(NoiseUtils.hash(-3, -8), NoiseUtils.hash(-3, -7), MathUtils.smoothstep(0.25F));
        float right = MathUtils.lerp(NoiseUtils.hash(-2, -8), NoiseUtils.hash(-2, -7), MathUtils.smoothstep(0.25F));
        assertEquals(MathUtils.lerp(left, right, MathUtils.smoothstep(0.75F)), NoiseUtils.valueNoise(-2.25F, -7.75F), 1.0E-6F);
    }

    @Test
    void noiseIsSmoothAndMatchesTheHashAtWholeCoordinates() {
        assertEquals(NoiseUtils.hash(-3, 7, 5), NoiseUtils.valueNoise(-3.0F, 7.0F, 5));
        assertEquals(NoiseUtils.valueNoise(1.3F, 2.7F, 0), NoiseUtils.valueNoise(1.3F, 2.7F));
        assertEquals(NoiseUtils.hash(4, -2, 0), NoiseUtils.hash(4, -2));
        float last = NoiseUtils.valueNoise(-10.0F, 0.5F, 5);
        for (int i = 1; i <= 2_000; i++) {
            float value = NoiseUtils.valueNoise(-10.0F + (i / 100.0F), 0.5F, 5);
            assertTrue((value >= 0.0F) && (value <= 1.0F));
            assertEquals(last, value, 0.016F);
            last = value;
        }
    }

    @ParameterizedTest
    @CsvSource({"0,0", "1,0.5", "2,1", "3,0.5", "4,0", "-1,0.5", "-2,1", "10,1"})
    void triangleWaveGoesUpAndDown(double value, double expected) {
        assertEquals(expected, NoiseUtils.triangleWave(value, 4.0D));
    }

    @Test
    void triangleWaveIsExactForBigValues() {
        long timestamp = 1_800_000_000_000L;
        assertEquals(0.0D, NoiseUtils.triangleWave(timestamp, 2000L));
        assertEquals(0.25D, NoiseUtils.triangleWave(timestamp + 250L, 2000L));
        assertEquals(0.0D, NoiseUtils.triangleWave(0x1p52 + 1.0D, 1.0D));
    }

}
