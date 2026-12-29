package de.keksuccino.persephone.math;

import org.jetbrains.annotations.NotNull;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.ToDoubleFunction;
import java.util.random.RandomGenerator;

/**
 * Random numbers and picks. The methods without a {@link RandomGenerator} are safe to use from all threads.<br>
 * Pass an own generator with a seed, like {@code new SplittableRandom(seed)}, to get the same results every time, for example for pictures that code draws. Not made for security-related things like tokens.
 */
public final class RandomUtils {

    private RandomUtils() {
    }

    // ---------------------------------------- Numbers ----------------------------------------

    /**
     * @return A number from {@code min} to {@code max}, both inclusive. Always {@code min} if {@code max} isn't greater.
     */
    public static int randomInt(int min, int max) {
        return randomInt(ThreadLocalRandom.current(), min, max);
    }

    /**
     * @param random Creates the random numbers. With the same seed, the results are the same every time.
     * @return A number from {@code min} to {@code max}, both inclusive. Always {@code min} if {@code max} isn't greater.
     */
    public static int randomInt(@NotNull RandomGenerator random, int min, int max) {
        if (min >= max) return min;
        // The end of the range is exclusive in Java, so ranges up to the biggest number need special handling
        if (max < Integer.MAX_VALUE) return random.nextInt(min, max + 1);
        return (min > Integer.MIN_VALUE) ? (random.nextInt(min - 1, max) + 1) : random.nextInt();
    }

    /**
     * @return A number from {@code min} to {@code max}, both inclusive. Always {@code min} if {@code max} isn't greater.
     */
    public static long randomLong(long min, long max) {
        return randomLong(ThreadLocalRandom.current(), min, max);
    }

    /**
     * @param random Creates the random numbers. With the same seed, the results are the same every time.
     * @return A number from {@code min} to {@code max}, both inclusive. Always {@code min} if {@code max} isn't greater.
     */
    public static long randomLong(@NotNull RandomGenerator random, long min, long max) {
        if (min >= max) return min;
        // Same as for integers
        if (max < Long.MAX_VALUE) return random.nextLong(min, max + 1L);
        return (min > Long.MIN_VALUE) ? (random.nextLong(min - 1L, max) + 1L) : random.nextLong();
    }

    /**
     * @return A number from {@code min} (inclusive) to {@code max} (exclusive). Always {@code min} if {@code max} isn't greater.
     * @throws IllegalArgumentException If one end of the range is infinite.
     */
    public static float randomFloat(float min, float max) {
        return randomFloat(ThreadLocalRandom.current(), min, max);
    }

    /**
     * @param random Creates the random numbers. With the same seed, the results are the same every time.
     * @return A number from {@code min} (inclusive) to {@code max} (exclusive). Always {@code min} if {@code max} isn't greater.
     * @throws IllegalArgumentException If one end of the range is infinite.
     */
    public static float randomFloat(@NotNull RandomGenerator random, float min, float max) {
        return (min < max) ? random.nextFloat(min, max) : min;
    }

    /**
     * @return A number from {@code min} (inclusive) to {@code max} (exclusive). Always {@code min} if {@code max} isn't greater.
     * @throws IllegalArgumentException If one end of the range is infinite.
     */
    public static double randomDouble(double min, double max) {
        return randomDouble(ThreadLocalRandom.current(), min, max);
    }

    /**
     * @param random Creates the random numbers. With the same seed, the results are the same every time.
     * @return A number from {@code min} (inclusive) to {@code max} (exclusive). Always {@code min} if {@code max} isn't greater.
     * @throws IllegalArgumentException If one end of the range is infinite.
     */
    public static double randomDouble(@NotNull RandomGenerator random, double min, double max) {
        return (min < max) ? random.nextDouble(min, max) : min;
    }

    // ---------------------------------------- Decisions ----------------------------------------

    /**
     * @param probability How likely it is to get {@code true}, from 0 (never) to 1 (always).
     */
    public static boolean chance(double probability) {
        return chance(ThreadLocalRandom.current(), probability);
    }

    /**
     * @param random Creates the random numbers. With the same seed, the results are the same every time.
     * @param probability How likely it is to get {@code true}, from 0 (never) to 1 (always).
     */
    public static boolean chance(@NotNull RandomGenerator random, double probability) {
        return random.nextDouble() < probability;
    }

    /**
     * @return -1 or 1, for example for a random direction.
     */
    public static int randomSign() {
        return randomSign(ThreadLocalRandom.current());
    }

    /**
     * Works like {@link #randomSign()}.
     */
    public static int randomSign(@NotNull RandomGenerator random) {
        return random.nextBoolean() ? 1 : -1;
    }

    // ---------------------------------------- Picking ----------------------------------------

    /**
     * @throws NoSuchElementException If the list is empty.
     */
    public static <T> T pick(@NotNull List<? extends T> values) {
        return pick(ThreadLocalRandom.current(), values);
    }

    /**
     * Works like {@link #pick(List)}.
     */
    public static <T> T pick(@NotNull RandomGenerator random, @NotNull List<? extends T> values) {
        return values.get(pickIndex(random, values.size()));
    }

    /**
     * @throws NoSuchElementException If the array is empty.
     */
    public static <T> T pick(T @NotNull [] values) {
        return pick(ThreadLocalRandom.current(), values);
    }

    /**
     * Works like {@link #pick(Object[])}.
     */
    public static <T> T pick(@NotNull RandomGenerator random, T @NotNull [] values) {
        return values[pickIndex(random, values.length)];
    }

    private static int pickIndex(@NotNull RandomGenerator random, int size) {
        if (size == 0) throw new NoSuchElementException("There is nothing to pick from");
        return random.nextInt(size);
    }

    /**
     * Picks a random value, but some are more likely than others. A value with a weight of 2 gets picked twice as often as one with a weight of 1.
     *
     * @param weight Returns the weight of a value. Values with a weight of 0 never get picked, unless all values are like that. Then they all have the same chance.
     *               Negative, infinite and {@code NaN} weights count as 0.
     * @throws NoSuchElementException If the list is empty.
     */
    public static <T> T pickWeighted(@NotNull List<? extends T> values, @NotNull ToDoubleFunction<? super T> weight) {
        return pickWeighted(ThreadLocalRandom.current(), values, weight);
    }

    /**
     * Works like {@link #pickWeighted(List, ToDoubleFunction)}.
     */
    public static <T> T pickWeighted(@NotNull RandomGenerator random, @NotNull List<? extends T> values, @NotNull ToDoubleFunction<? super T> weight) {
        T picked = null;
        double totalWeight = 0.0D;
        // Every value replaces the picked one with a chance of its share of the weights so far. In the end, that gives every value its share
        // of all weights, without having to sum them up first.
        for (T value : values) {
            double valueWeight = weight.applyAsDouble(value);
            if (!(valueWeight > 0.0D) || Double.isInfinite(valueWeight)) continue;
            totalWeight += valueWeight;
            if (random.nextDouble() < (valueWeight / totalWeight)) picked = value;
        }
        return (totalWeight > 0.0D) ? picked : pick(random, values);
    }

}
