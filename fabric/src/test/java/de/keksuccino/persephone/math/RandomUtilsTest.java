package de.keksuccino.persephone.math;

import org.junit.jupiter.api.Test;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.function.BooleanSupplier;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

class RandomUtilsTest {

    private final SplittableRandom random = new SplittableRandom(42L);

    @Test
    void integersIncludeBothEnds() {
        Set<Integer> results = new HashSet<>();
        for (int i = 0; i < 1_000; i++) results.add(RandomUtils.randomInt(this.random, -1, 2));
        assertEquals(Set.of(-1, 0, 1, 2), results);
        assertEquals(5, RandomUtils.randomInt(5, 5));
        assertEquals(5, RandomUtils.randomInt(5, 1));
    }

    @Test
    void hugeRangesWork() {
        Set<Long> topResults = new HashSet<>();
        for (int i = 0; i < 1_000; i++) {
            assertTrue(RandomUtils.randomInt(this.random, 0, Integer.MAX_VALUE) >= 0);
            assertTrue(Math.abs((long) RandomUtils.randomInt(this.random, -2_000_000_000, 2_000_000_000)) <= 2_000_000_000L);
            assertTrue(RandomUtils.randomLong(this.random, 0L, Long.MAX_VALUE) >= 0L);
            topResults.add((long) RandomUtils.randomInt(this.random, Integer.MAX_VALUE - 1, Integer.MAX_VALUE));
            topResults.add(RandomUtils.randomLong(this.random, Long.MAX_VALUE - 1L, Long.MAX_VALUE));
        }
        assertEquals(Set.of(Integer.MAX_VALUE - 1L, (long) Integer.MAX_VALUE, Long.MAX_VALUE - 1L, Long.MAX_VALUE), topResults);
        assertDoesNotThrow(() -> RandomUtils.randomInt(Integer.MIN_VALUE, Integer.MAX_VALUE));
        assertDoesNotThrow(() -> RandomUtils.randomLong(Long.MIN_VALUE, Long.MAX_VALUE));
    }

    @Test
    void decimalsStayInTheRange() {
        double floatSum = 0.0D;
        double doubleSum = 0.0D;
        for (int i = 0; i < 10_000; i++) {
            float floatValue = RandomUtils.randomFloat(this.random, -1.0F, 1.0F);
            double doubleValue = RandomUtils.randomDouble(this.random, 5.0D, 6.0D);
            assertTrue((floatValue >= -1.0F) && (floatValue < 1.0F) && (doubleValue >= 5.0D) && (doubleValue < 6.0D));
            floatSum += floatValue;
            doubleSum += doubleValue;
        }
        assertEquals(0.0D, floatSum / 10_000.0D, 0.03D);
        assertEquals(5.5D, doubleSum / 10_000.0D, 0.015D);
        assertEquals(3.0F, RandomUtils.randomFloat(3.0F, 3.0F));
        assertEquals(3.0D, RandomUtils.randomDouble(3.0D, 1.0D));
    }

    @Test
    void decidesByProbability() {
        int hits = 0;
        int signs = 0;
        for (int i = 0; i < 10_000; i++) {
            assertFalse(RandomUtils.chance(this.random, 0.0D));
            assertTrue(RandomUtils.chance(this.random, 1.0D));
            if (RandomUtils.chance(this.random, 0.25D)) hits++;
            int sign = RandomUtils.randomSign(this.random);
            assertEquals(1, Math.abs(sign));
            signs += sign;
        }
        assertEquals(2_500, hits, 200);
        assertEquals(0, signs, 400);
    }

    @Test
    void picksEveryValue() {
        Set<String> results = new HashSet<>();
        for (int i = 0; i < 200; i++) {
            results.add(RandomUtils.pick(this.random, List.of("a", "b")));
            results.add(RandomUtils.pick(this.random, new String[]{"c", "d"}));
        }
        assertEquals(Set.of("a", "b", "c", "d"), results);
        assertThrows(NoSuchElementException.class, () -> RandomUtils.pick(List.of()));
        assertThrows(NoSuchElementException.class, () -> RandomUtils.pick(new String[0]));
        assertThrows(NoSuchElementException.class, () -> RandomUtils.pickWeighted(List.<String>of(), String::length));
    }

    @Test
    void picksByWeight() {
        this.assertPicks(new int[]{0, 1_000, 0, 3_000, 0, 6_000, 0}, new double[]{Double.POSITIVE_INFINITY, 1.0D, 0.0D, 3.0D, Double.NaN, 6.0D, -5.0D});
        // Without any valid weight, all values are equally likely
        this.assertPicks(new int[]{5_000, 5_000}, new double[]{0.0D, -1.0D});
        this.assertPicks(new int[]{10_000}, new double[]{Double.MIN_VALUE});
    }

    @Test
    void methodsWithoutGeneratorUseTheWholeRange() {
        // Every check stops as soon as it saw both halves, so it only could fail by chance once in 2^1000 runs
        assertSeesBoth(() -> RandomUtils.randomInt(0, 1) == 1);
        assertSeesBoth(() -> RandomUtils.randomLong(0L, 1L) == 1L);
        assertSeesBoth(() -> RandomUtils.randomFloat(0.0F, 1.0F) < 0.5F);
        assertSeesBoth(() -> RandomUtils.randomDouble(0.0D, 1.0D) < 0.5D);
        assertSeesBoth(() -> RandomUtils.chance(0.5D));
        assertSeesBoth(() -> RandomUtils.randomSign() == 1);
        assertSeesBoth(() -> RandomUtils.pick(List.of(true, false)));
        assertSeesBoth(() -> RandomUtils.pick(new Boolean[]{true, false}));
        assertSeesBoth(() -> RandomUtils.pickWeighted(List.of(true, false), value -> 1.0D));
    }

    private static void assertSeesBoth(BooleanSupplier decision) {
        boolean first = decision.getAsBoolean();
        for (int i = 0; i < 1_000; i++) {
            if (decision.getAsBoolean() != first) return;
        }
        fail("Always " + first);
    }

    private void assertPicks(int[] expected, double[] weights) {
        List<Integer> indexes = IntStream.range(0, weights.length).boxed().toList();
        int[] picks = new int[weights.length];
        for (int i = 0; i < 10_000; i++) picks[RandomUtils.pickWeighted(this.random, indexes, index -> weights[index])]++;
        for (int i = 0; i < expected.length; i++) assertEquals(expected[i], picks[i], (expected[i] == 0) ? 0 : 250, Arrays.toString(picks));
    }

    @Test
    void sameSeedGivesTheSameResults() {
        SplittableRandom first = new SplittableRandom(7L);
        SplittableRandom second = new SplittableRandom(7L);
        for (int i = 0; i < 100; i++) assertEquals(RandomUtils.randomInt(first, 0, 1_000_000), RandomUtils.randomInt(second, 0, 1_000_000));
    }

}
