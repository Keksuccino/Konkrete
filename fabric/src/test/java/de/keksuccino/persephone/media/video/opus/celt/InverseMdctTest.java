package de.keksuccino.persephone.media.video.opus.celt;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;

class InverseMdctTest {

    /**
     * Compares the result with the formula in the specification.
     */
    @ParameterizedTest
    @CsvSource({"120, 1", "120, 8", "240, 1", "480, 1", "960, 1"})
    void resultMatchesFormula(int length, int step) {
        int first = step / 2;
        float[] spectrum = new float[first + (length * step)];
        Random random = new Random(1L);
        for (int i = 0; i < spectrum.length; i++) spectrum[i] = random.nextFloat() - 0.5F;
        float[] output = new float[length + 5];
        new InverseMdct(length).transform(spectrum, first, step, output, 5, new float[length]);
        for (int i = 0; i < length; i++) {
            double expected = 0.0D;
            for (int k = 0; k < length; k++) expected += spectrum[first + (k * step)] * Math.cos((Math.PI / length) * ((i + (length / 2) + 0.5D) + (length / 2.0D)) * (k + 0.5D));
            assertEquals(expected, output[5 + i], 1.0e-4D, "Sample " + i);
        }
    }

}
