package de.keksuccino.persephone.media.video.mp3;

import org.junit.jupiter.api.Test;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

class PolyphaseFilterbankTest {

    private static final int GRANULES = 5;
    private static final int STEPS = GRANULES * 18;

    /**
     * Compares the result with the steps in the specification (figure 2). There are enough of them to go around the ring of the history several times.
     */
    @Test
    void samplesMatchFormulas() {
        Random random = new Random(1L);
        float[] subbands = new float[STEPS * 32];
        for (int i = 0; i < subbands.length; i++) subbands[i] = random.nextFloat() - 0.5F;
        float[] samples = transform(new PolyphaseFilterbank(), subbands);
        double[] v = new double[1024];
        for (int step = 0; step < STEPS; step++) {
            System.arraycopy(v, 0, v, 64, 1024 - 64);
            for (int i = 0; i < 64; i++) {
                v[i] = 0.0D;
                for (int k = 0; k < 32; k++) v[i] += Math.cos(((16 + i) * ((2 * k) + 1) * Math.PI) / 64.0D) * subbands[(step * 32) + k];
            }
            for (int i = 0; i < 32; i++) {
                double expected = 0.0D;
                for (int j = 0; j < 8; j++) {
                    expected += v[(j * 128) + i] * PolyphaseFilterbank.WINDOW[2 * j][i];
                    expected += v[(j * 128) + 96 + i] * PolyphaseFilterbank.WINDOW[(2 * j) + 1][i];
                }
                assertEquals(expected, samples[(step * 32) + i], 0.1D, "Step " + step + ", sample " + i);
            }
        }
    }

    /**
     * Encoders split the sound into subbands with the same window. Both together have to give back the original sound, except for a tiny error. A wrong value in the window makes it much larger.
     */
    @Test
    void splitSoundComesBack() {
        Random random = new Random(2L);
        double[] sound = new double[STEPS * 32];
        for (int i = 0; i < sound.length; i++) sound[i] = random.nextDouble() - 0.5D;
        float[] subbands = new float[sound.length];
        for (int step = 0; step < STEPS; step++) {
            double[] y = new double[64];
            for (int i = 0; i < 512; i++) {
                int position = (step * 32) + 31 - i;
                // The window for splitting is 32 times lower and has no factor for 16-bit samples
                if (position >= 0) y[i & 63] += sound[position] * (PolyphaseFilterbank.WINDOW[i / 32][i % 32] / (32.0D * 32768.0D));
            }
            for (int k = 0; k < 32; k++) {
                for (int i = 0; i < 64; i++) subbands[(step * 32) + k] += (float) (Math.cos((((2 * k) + 1) * (i - 16) * Math.PI) / 64.0D) * y[i]);
            }
        }
        float[] samples = transform(new PolyphaseFilterbank(), subbands);
        // Both filters together have a delay of 481 samples
        for (int i = 481; i < samples.length; i++) assertEquals(sound[i - 481] * 32768.0D, samples[i], 3.0D, "Sample " + i);
    }

    @Test
    void resetForgetsEverything() {
        float[] subbands = new float[STEPS * 32];
        subbands[subbands.length - 20] = 1.0F;
        PolyphaseFilterbank filterbank = new PolyphaseFilterbank();
        transform(filterbank, subbands);
        filterbank.reset();
        assertArrayEquals(new float[subbands.length], transform(filterbank, new float[subbands.length]));
    }

    private static float[] transform(PolyphaseFilterbank filterbank, float[] subbands) {
        float[] samples = new float[subbands.length];
        float[] granule = new float[576];
        for (int start = 0; start < subbands.length; start += granule.length) {
            System.arraycopy(subbands, start, granule, 0, granule.length);
            filterbank.transform(granule, samples, start);
        }
        return samples;
    }

}
