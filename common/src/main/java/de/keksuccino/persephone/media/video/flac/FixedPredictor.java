package de.keksuccino.persephone.media.video.flac;

import org.jetbrains.annotations.NotNull;

/**
 * Undoes the fixed predictors (section 9.2.5). They guess that the sound goes on like it did before: with the same value (order 1), with the same slope (order 2), with the same change of the slope
 * (order 3) and so on. A subframe only stores how wrong these guesses are.<br><br>
 *
 * A stored value is the same as the difference between neighboring samples (order 1), the difference between two neighboring differences (order 2) and so on. So instead of calculating the predictions
 * with multiplications, this just adds everything up again.<br>
 * These sums can be larger than an int in between, but that doesn't matter. There are only additions, so an overflow never changes the lowest 32 bits, and the finished samples fit.
 */
final class FixedPredictor {

    private FixedPredictor() {
    }

    /**
     * @param samples The first samples, as many as the order, are finished already. Behind them are the stored differences, which get replaced with the samples.
     * @param order 0 to 4. There is nothing to do for 0.
     */
    static void restore(int @NotNull [] samples, int blockSize, int order) {
        switch (order) {
            case 1 -> restore1(samples, blockSize);
            case 2 -> restore2(samples, blockSize);
            case 3 -> restore3(samples, blockSize);
            case 4 -> restore4(samples, blockSize);
        }
    }

    private static void restore1(int @NotNull [] samples, int blockSize) {
        int sample = samples[0];
        for (int i = 1; i < blockSize; i++) {
            sample += samples[i];
            samples[i] = sample;
        }
    }

    private static void restore2(int @NotNull [] samples, int blockSize) {
        int sample = samples[1];
        int slope = sample - samples[0];
        for (int i = 2; i < blockSize; i++) {
            slope += samples[i];
            sample += slope;
            samples[i] = sample;
        }
    }

    private static void restore3(int @NotNull [] samples, int blockSize) {
        int sample = samples[2];
        int slope = sample - samples[1];
        int change = slope - (samples[1] - samples[0]);
        for (int i = 3; i < blockSize; i++) {
            change += samples[i];
            slope += change;
            sample += slope;
            samples[i] = sample;
        }
    }

    private static void restore4(int @NotNull [] samples, int blockSize) {
        int sample = samples[3];
        int slope = sample - samples[2];
        int previousSlope = samples[2] - samples[1];
        int change = slope - previousSlope;
        int changeOfChange = change - (previousSlope - (samples[1] - samples[0]));
        for (int i = 4; i < blockSize; i++) {
            changeOfChange += samples[i];
            change += changeOfChange;
            slope += change;
            sample += slope;
            samples[i] = sample;
        }
    }

}
