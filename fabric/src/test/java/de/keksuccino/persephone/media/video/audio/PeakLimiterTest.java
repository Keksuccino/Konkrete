package de.keksuccino.persephone.media.video.audio;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.util.Arrays;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A constant signal shows the gain directly: its samples are the gain multiplied with {@link #LEVEL}.
 */
class PeakLimiterTest {

    private static final float LEVEL = 10000.0F;
    private static final int MILLISECOND = 48;

    private final PeakLimiter limiter = new PeakLimiter(1000 * MILLISECOND);

    @Test
    void nothingChangesWithoutPeaks() {
        float[][] samples = createSamples(5000);
        samples[1][2500] = -32767.0F;
        float[][] expected = Arrays.stream(samples).map(float[]::clone).toArray(float[][]::new);
        this.limiter.process(samples, 5000);
        assertArrayEquals(expected, samples);
    }

    @Test
    void gainGoesDownAndUpAroundAPeak() {
        float[][] samples = createSamples(400 * MILLISECOND);
        int peak = (20 * MILLISECOND) + 7;
        samples[0][peak] = 2.0F * 32767.0F;
        this.limiter.process(samples, samples[0].length);
        assertEquals(32767.0F, samples[0][peak], 1.0F);

        // Both channels have the same gain, otherwise the sound would move to the side
        assertEquals(LEVEL / 2.0F, samples[1][peak], 1.0F);
        // It's only lower for some milliseconds before the peak, and for a third of a second behind it
        assertEquals(LEVEL, samples[1][peak - (7 * MILLISECOND)]);
        assertTrue(samples[1][peak - (2 * MILLISECOND)] < LEVEL);
        assertEquals(LEVEL / 2.0F, samples[1][peak + (20 * MILLISECOND)], 1.0F);
        assertTrue(samples[1][peak + (200 * MILLISECOND)] < LEVEL);
        assertEquals(LEVEL, samples[1][peak + (300 * MILLISECOND)]);
        // No jumps
        for (int i = 1; i < samples[1].length; i++) assertEquals(samples[1][i - 1], samples[1][i], LEVEL * 0.0025F, "Sample " + i);
    }

    /**
     * Packets have all kinds of lengths. Only the first millisecond of a packet can be too loud, because the gain can't go down before it.
     */
    @ParameterizedTest
    @ValueSource(ints = {47, 64, 256, 960, 5760})
    void allSamplesGetIntoTheRange(int blockLength) {
        Random random = new Random(blockLength);
        float gain = 1.0F;
        for (int block = 0; block < (100_000 / blockLength); block++) {
            float[][] samples = createSamples(blockLength);
            float level = 80000.0F * random.nextFloat();
            for (int i = 0; i < blockLength; i++) samples[0][i] = (random.nextFloat() - 0.5F) * 2.0F * level;
            this.limiter.process(samples, blockLength);
            for (int i = MILLISECOND; i < blockLength; i++) assertTrue(Math.abs(samples[0][i]) < 32767.5F);
            assertTrue(Math.abs((samples[1][0] / LEVEL) - gain) < 0.03F);
            gain = samples[1][blockLength - 1] / LEVEL;
        }
    }

    @Test
    void brokenSamplesAreForgotten() {
        for (float broken : new float[] { Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, Float.MAX_VALUE }) {
            float[][] samples = createSamples(1000);
            samples[0][500] = broken;
            this.limiter.process(samples, 1000);
            samples = createSamples(1000 * MILLISECOND);
            this.limiter.process(samples, samples[0].length);
            assertEquals(LEVEL, samples[1][600 * MILLISECOND]);
        }
    }

    @Test
    void emptyBlocksAreAllowed() {
        this.limiter.process(createSamples(0), 0);
    }

    private static float[][] createSamples(int length) {
        float[][] samples = new float[2][length];
        for (float[] channel : samples) Arrays.fill(channel, LEVEL);
        return samples;
    }

}
