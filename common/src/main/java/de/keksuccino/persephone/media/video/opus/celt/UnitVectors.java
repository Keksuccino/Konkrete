package de.keksuccino.persephone.media.video.opus.celt;

import org.jetbrains.annotations.NotNull;

/**
 * Calculations with the normalized spectrum. Every band of it is a vector with the length 1.
 */
final class UnitVectors {

    /** Avoids a division by 0. */
    private static final float MIN_ENERGY = 1.0e-15F;
    /** Mid and side cancel each other out if a channel has less energy than this. */
    private static final float MIN_CHANNEL_ENERGY = 6.0e-4F;

    private UnitVectors() {
    }

    /**
     * The next number of the generator for all kinds of noise.
     */
    static int nextRandom(int seed) {
        return (seed * 1664525) + 1013904223;
    }

    /**
     * Fills a vector with noise and scales it to a length.
     *
     * @return The new state of the generator.
     */
    static int fillWithNoise(float @NotNull [] vector, int start, int size, float length, int seed) {
        for (int i = start; i < (start + size); i++) {
            seed = nextRandom(seed);
            vector[i] = seed >> 20;
        }
        normalize(vector, start, size, length);
        return seed;
    }

    /**
     * Scales a vector to a length.
     */
    static void normalize(float @NotNull [] vector, int start, int size, float length) {
        float scale = length / (float) Math.sqrt(getProduct(vector, start, vector, start, size) + MIN_ENERGY);
        for (int i = start; i < (start + size); i++) vector[i] *= scale;
    }

    /**
     * The sum of the products of all values.
     */
    static float getProduct(float @NotNull [] first, int firstStart, float @NotNull [] second, int secondStart, int size) {
        float sum0 = 0.0F;
        float sum1 = 0.0F;
        float sum2 = 0.0F;
        float sum3 = 0.0F;
        int i = 0;
        for (; i <= (size - 4); i += 4) {
            sum0 += first[firstStart + i] * second[secondStart + i];
            sum1 += first[firstStart + i + 1] * second[secondStart + i + 1];
            sum2 += first[firstStart + i + 2] * second[secondStart + i + 2];
            sum3 += first[firstStart + i + 3] * second[secondStart + i + 3];
        }
        for (; i < size; i++) sum0 += first[firstStart + i] * second[secondStart + i];
        return (sum0 + sum1) + (sum2 + sum3);
    }

    /**
     * Converts mid and side to left and right, which both get the length 1.
     *
     * @param mid The mid channel with the length 1. It gets replaced with the left one.
     * @param side The side channel with its real length. It gets replaced with the right one.
     * @param midGain The real length of the mid channel.
     */
    static void joinStereo(float @NotNull [] mid, float @NotNull [] side, int start, int size, float midGain) {
        float product = 2.0F * midGain * getProduct(mid, start, side, start, size);
        float energies = (midGain * midGain) + getProduct(side, start, side, start, size);
        float leftEnergy = energies - product;
        float rightEnergy = energies + product;
        if ((leftEnergy < MIN_CHANNEL_ENERGY) || (rightEnergy < MIN_CHANNEL_ENERGY)) {
            System.arraycopy(mid, start, side, start, size);
            return;
        }
        float leftScale = 1.0F / (float) Math.sqrt(leftEnergy);
        float rightScale = 1.0F / (float) Math.sqrt(rightEnergy);
        for (int i = start; i < (start + size); i++) {
            float midValue = midGain * mid[i];
            float sideValue = side[i];
            mid[i] = leftScale * (midValue - sideValue);
            side[i] = rightScale * (midValue + sideValue);
        }
    }

}
