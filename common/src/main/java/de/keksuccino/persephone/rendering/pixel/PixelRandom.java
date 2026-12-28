package de.keksuccino.persephone.rendering.pixel;

import org.jetbrains.annotations.NotNull;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import java.util.random.RandomGenerator;

/**
 * A small and fast random number generator for art that code creates, like clouds, plants or particles. The same seed always gives the same numbers, so the art always looks the same.
 * It's the well-known "mulberry32" algorithm, so prototypes in other languages can use the same numbers.
 *
 * <p>None of the methods here must ever return something else for the same seed, because that would change how existing art looks. Not thread-safe.</p>
 */
public final class PixelRandom implements RandomGenerator {

    private int state;

    /**
     * Uses a random seed.
     */
    public PixelRandom() {
        this(ThreadLocalRandom.current().nextInt());
    }

    public PixelRandom(int seed) {
        this.state = seed;
    }

    /**
     * Starts from the beginning of the numbers for this seed.
     */
    public void setSeed(int seed) {
        this.state = seed;
    }

    @Override
    public int nextInt() {
        this.state += 0x6D2B79F5;
        int value = this.state;
        value = (value ^ (value >>> 15)) * (1 | value);
        value = (value + ((value ^ (value >>> 7)) * (61 | value))) ^ value;
        return value ^ (value >>> 14);
    }

    @Override
    public long nextLong() {
        return ((long)this.nextInt() << 32) | (this.nextInt() & 0xFFFFFFFFL);
    }

    /**
     * @return A value from 0 (inclusive) to 1 (exclusive).
     */
    @Override
    public float nextFloat() {
        // Floats can store 24 bits exactly. With more, the result could get rounded up to 1.
        return (this.nextInt() >>> 8) * 0x1p-24F;
    }

    /**
     * @return A value from {@code min} (inclusive) to {@code max} (exclusive).
     */
    public float range(float min, float max) {
        return min + (this.nextFloat() * (max - min));
    }

    /**
     * @return A whole number from {@code min} to {@code max}, both inclusive. Always {@code min} if {@code max} isn't greater.
     */
    public int rangeInt(int min, int max) {
        return (max > min) ? (min + (int)(this.nextFloat() * (max - min + 1))) : min;
    }

    /**
     * @param probability How likely it is to get {@code true}, from 0 (never) to 1 (always).
     */
    public boolean chance(float probability) {
        return this.nextFloat() < probability;
    }

    /**
     * @return -1 or 1, for example for a random direction.
     */
    public int sign() {
        return (this.nextFloat() < 0.5F) ? -1 : 1;
    }

    /**
     * @return An index for a list or an array with the given size, which has to be at least 1.
     */
    public int index(int size) {
        return (int)(this.nextFloat() * size);
    }

    @NotNull
    public <T> T pick(@NotNull List<? extends T> values) {
        return values.get(this.index(values.size()));
    }

    @NotNull
    public <T> T pick(T @NotNull [] values) {
        return values[this.index(values.length)];
    }

}
