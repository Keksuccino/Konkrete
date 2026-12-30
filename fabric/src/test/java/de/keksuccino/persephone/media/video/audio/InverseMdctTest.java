package de.keksuccino.persephone.media.video.audio;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InverseMdctTest {

    /**
     * Compares the result with the formula in the specification. The lengths need all kinds of steps in the FFT.
     */
    @ParameterizedTest
    @CsvSource({"8, 1", "16, 1", "32, 1", "64, 3", "1024, 1", "30, 1", "60, 1", "120, 1", "120, 8", "240, 1", "480, 1", "960, 1"})
    void resultMatchesFormula(int length, int step) {
        int first = step / 2;
        float[] spectrum = createSpectrum(first + (length * step));
        float[] output = new float[length + 5];
        new InverseMdct(length, 9.0D).transform(spectrum, first, step, output, 5, new float[length]);
        for (int i = 0; i < length; i++) {
            double expected = 0.0D;
            for (int k = 0; k < length; k++) expected += spectrum[first + (k * step)] * Math.cos((Math.PI / length) * ((i + (length / 2) + 0.5D) + (length / 2.0D)) * (k + 0.5D));
            assertEquals(9.0D * expected, output[5 + i], 1.0e-3D, "Sample " + i);
        }
    }

    @Test
    void spectrumCanBeReplaced() {
        InverseMdct mdct = new InverseMdct(128, 1.0D);
        float[] spectrum = createSpectrum(128);
        float[] expected = new float[128];
        mdct.transform(spectrum, 0, 1, expected, 0, new float[128]);
        mdct.transform(spectrum, 0, 1, spectrum, 0, new float[128]);
        assertArrayEquals(expected, spectrum);
    }

    /**
     * Without that, blocks would get louder or quieter where they overlap.
     */
    @Test
    void slopesKeepTheEnergy() {
        float[] slope = InverseMdct.createSlope(120);
        for (int i = 0; i < slope.length; i++) {
            assertEquals(1.0D, (slope[i] * slope[i]) + (slope[slope.length - 1 - i] * slope[slope.length - 1 - i]), 1.0e-6D);
            assertTrue((i == 0) || (slope[i] > slope[i - 1]) || (slope[i] > 0.9999F));
        }
    }

    /**
     * The spectrums of two blocks with the same window have to give back the samples that both blocks contain.
     */
    @Test
    void overlappedBlocksGiveTheOriginal() {
        int length = 64;
        float[] slope = InverseMdct.createSlope(length);
        float[] signal = createSpectrum(3 * length);
        InverseMdct mdct = new InverseMdct(length, 2.0D / length);
        float[][] blocks = new float[2][length];
        for (int block = 0; block < 2; block++) {
            for (int k = 0; k < length; k++) {
                double sum = 0.0D;
                for (int i = 0; i < (2 * length); i++) {
                    float window = (i < length) ? slope[i] : slope[(2 * length) - 1 - i];
                    sum += window * signal[(block * length) + i] * Math.cos((Math.PI / length) * (i + 0.5D + (length / 2.0D)) * (k + 0.5D));
                }
                blocks[block][k] = (float) sum;
            }
            mdct.transform(blocks[block], 0, 1, blocks[block], 0, new float[length]);
        }
        float[] output = new float[length + 3];
        InverseMdct.overlap(blocks[0], length / 2, blocks[1], slope, output, 3);
        for (int i = 0; i < length; i++) assertEquals(signal[length + i], output[3 + i], 1.0e-5F, "Sample " + i);
    }

    private static float[] createSpectrum(int length) {
        Random random = new Random(1L);
        float[] spectrum = new float[length];
        for (int i = 0; i < length; i++) spectrum[i] = random.nextFloat() - 0.5F;
        return spectrum;
    }

}
