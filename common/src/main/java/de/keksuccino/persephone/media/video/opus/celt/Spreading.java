package de.keksuccino.persephone.media.video.opus.celt;

import org.jetbrains.annotations.NotNull;

/**
 * Spreads the few pulses of a vector over its neighbors with rotations, because single pulses sound like tones (RFC 6716, section 4.3.4.3).
 */
final class Spreading {

    /** Table 59, starting with the spread value 1. */
    private static final int[] FACTORS = {15, 10, 5};
    /** Longer blocks get a second rotation. */
    private static final int MIN_LONG_BLOCK = 8;

    private Spreading() {
    }

    /**
     * @param size Length of the vector.
     * @param blocks The vector consists of this many blocks, which get rotated separately.
     * @param pulses Sum of all pulses of the vector. With many of them, no rotation is necessary.
     * @param spread The spread value of the frame.
     */
    static void apply(float @NotNull [] vector, int start, int size, int blocks, int pulses, int spread) {
        int blockSize = size / blocks;
        if (((2 * pulses) >= size) || (spread == FrameSettings.NO_SPREAD) || (blockSize < 2)) return;
        float gain = size / (float) (size + (FACTORS[spread - 1] * pulses));
        double angle = (Math.PI / 4.0D) * (gain * gain);
        float cos = (float) Math.cos(angle);
        float sin = (float) Math.sin(angle);
        int step = 0;
        if (blockSize >= MIN_LONG_BLOCK) {
            // The rounded square root of the block size
            step = 1;
            while ((((step * step) + step) * blocks) + (blocks >> 2) < size) step++;
        }
        for (int block = start; block < (start + size); block += blockSize) {
            if (step > 0) rotate(vector, block, blockSize, step, sin, cos);
            rotateNeighbors(vector, block, blockSize, cos, sin);
        }
    }

    /**
     * Rotates all pairs of neighbors, forwards and then backwards. Every pair needs a result of the pair before it.
     *
     * @param size At least 2.
     */
    private static void rotateNeighbors(float @NotNull [] vector, int start, int size, float cos, float sin) {
        int last = start + size - 1;
        float carried = vector[start];
        for (int i = start; i < last; i++) {
            float next = vector[i + 1];
            vector[i] = (cos * carried) - (sin * next);
            carried = (cos * next) + (sin * carried);
        }
        // The last pair doesn't get rotated twice
        vector[last] = carried;
        carried = vector[last - 1];
        for (int i = last - 2; i >= start; i--) {
            float first = vector[i];
            vector[i + 1] = (cos * carried) + (sin * first);
            carried = (cos * first) - (sin * carried);
        }
        vector[start] = carried;
    }

    /**
     * Rotates all pairs of values with a certain distance between them, forwards and then backwards. The specification wants 90 degrees minus the normal angle for this, which has the sine of the
     * normal angle as its cosine. <b>So it's right that {@link #apply} passes both the other way around.</b>
     */
    private static void rotate(float @NotNull [] vector, int start, int size, int distance, float cos, float sin) {
        int end = start + size - distance;
        for (int i = start; i < end; i++) {
            float first = vector[i];
            float second = vector[i + distance];
            vector[i + distance] = (cos * second) + (sin * first);
            vector[i] = (cos * first) - (sin * second);
        }
        for (int i = end - distance - 1; i >= start; i--) {
            float first = vector[i];
            float second = vector[i + distance];
            vector[i + distance] = (cos * second) + (sin * first);
            vector[i] = (cos * first) - (sin * second);
        }
    }

}
