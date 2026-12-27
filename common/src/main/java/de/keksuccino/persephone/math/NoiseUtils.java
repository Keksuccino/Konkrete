package de.keksuccino.persephone.math;

/**
 * Patterns that look random, but always give the same result for the same input. They need no memory, so they are perfect for
 * things that have to look the same in every frame, like clouds or small differences between particles.
 */
public final class NoiseUtils {

    private NoiseUtils() {
    }

    /**
     * Works like {@link #hash(int, int, int)} with a seed of 0.
     */
    public static float hash(int x, int y) {
        return hashMixed(x, y, 0);
    }

    /**
     * @return A random-looking value from 0 (inclusive) to 1 (exclusive) for the given coordinates. Has no similarity to the values next to it, see {@link #valueNoise(float, float, int)}.
     */
    public static float hash(int x, int y, int seed) {
        return hashMixed(x, y, mixSeed(seed));
    }

    /**
     * Works like {@link #valueNoise(float, float, int)} with a seed of 0.
     */
    public static float valueNoise(float x, float y) {
        return valueNoiseMixed(x, y, 0);
    }

    /**
     * Smooth noise for soft, natural shapes. It has a random value at all whole-number coordinates and blends between them.
     * Multiply the coordinates with a small number to get big, soft shapes, or with a bigger one to get small details.
     *
     * @return A value from 0 to 1.
     */
    public static float valueNoise(float x, float y, int seed) {
        return valueNoiseMixed(x, y, mixSeed(seed));
    }

    /**
     * Goes up and down with a constant speed, like a sine wave with straight lines.<br>
     * There is deliberately no float version. Java would prefer it for timestamps in longs, and floats are way too inaccurate for them.
     *
     * @param period The distance between two low points. Can't be 0.
     * @return A value from 0 to 1. It is 0 at the start of every period and 1 in the middle.
     */
    public static double triangleWave(double value, double period) {
        double periods = value / period;
        return 2.0D * Math.abs(periods - Math.rint(periods));
    }

    private static float valueNoiseMixed(float x, float y, int mixedSeed) {
        int left = MathUtils.floorToInt(x);
        int top = MathUtils.floorToInt(y);
        float progressX = MathUtils.smoothstep(x - left);
        float progressY = MathUtils.smoothstep(y - top);
        float topValue = MathUtils.lerp(hashMixed(left, top, mixedSeed), hashMixed(left + 1, top, mixedSeed), progressX);
        float bottomValue = MathUtils.lerp(hashMixed(left, top + 1, mixedSeed), hashMixed(left + 1, top + 1, mixedSeed), progressX);
        return MathUtils.lerp(topValue, bottomValue, progressY);
    }

    private static float hashMixed(int x, int y, int mixedSeed) {
        // The seed has to be used twice in different ways. With only one of them, the patterns of some seeds look very similar.
        int hash = (((x * 374761393) + (y * 668265263)) ^ mixedSeed) + Integer.rotateLeft(mixedSeed, 16);
        hash = (hash ^ (hash >>> 13)) * 1274126177;
        hash ^= hash >>> 16;
        // Floats can store 24 bits exactly. With more, the result could get rounded up to 1.
        return (hash >>> 8) * 0x1p-24F;
    }

    /**
     * Seeds are often numbers like 1, 2 and 3, which only differ in a few bits. This spreads the difference over all bits.
     *
     * @return Always 0 for a seed of 0. The methods without a seed rely on that.
     */
    private static int mixSeed(int seed) {
        int mixed = seed;
        mixed = (mixed ^ (mixed >>> 16)) * 0x85EBCA6B;
        mixed = (mixed ^ (mixed >>> 13)) * 0xC2B2AE35;
        return mixed ^ (mixed >>> 16);
    }

}
