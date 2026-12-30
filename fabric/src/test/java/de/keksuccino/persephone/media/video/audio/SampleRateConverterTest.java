package de.keksuccino.persephone.media.video.audio;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import java.util.Arrays;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SampleRateConverterTest {

    /**
     * A tone has to stay the same tone, only a bit later.
     *
     * @param delay Half of the filter in input samples.
     */
    @ParameterizedTest
    @CsvSource({"44100, 48000, 15000, 32", "48000, 44100, 15000, 34.8299319", "22050, 44100, 9000, 32", "8000, 48000, 3000, 32", "96000, 48000, 1000, 64", "44056, 44100, 440, 32", "192000, 44100, 10000, 140"})
    void tonesStayTheSame(int inputRate, int outputRate, double frequency, double delay) {
        // The filter has a multiple of 4 samples
        double half = 2.0D * Math.ceil((delay / 2.0D) - 1.0e-6D);
        float[][] input = new float[1][inputRate / 10];
        for (int i = 0; i < input[0].length; i++) input[0][i] = (float) Math.sin((2.0D * Math.PI * frequency * i) / inputRate);
        float[] output = convertAll(new SampleRateConverter(inputRate, outputRate, 1), input, outputRate, 1000)[0];
        assertEquals(outputRate / 10, output.length, 1.0D);
        for (int i = output.length / 2; i < output.length; i++) {
            double time = (i / (double) outputRate) - (half / inputRate);
            assertEquals(Math.sin(2.0D * Math.PI * frequency * time), output[i], 0.0005D, "Sample " + i);
        }
    }

    @Test
    void tooHighFrequenciesGetRemoved() {
        float[][] input = new float[1][9600];
        // 24 kHz is the limit of the new rate
        for (int i = 0; i < input[0].length; i++) input[0][i] = (float) Math.sin((2.0D * Math.PI * 26000.0D * i) / 96000.0D);
        float[] output = convertAll(new SampleRateConverter(96000, 48000, 1), input, 48000, 500)[0];
        for (int i = 200; i < output.length; i++) assertEquals(0.0D, output[i], 0.0002D);
    }

    /**
     * Pieces of any length have to give the same samples as a single one, without gaps or additional samples.
     */
    @ParameterizedTest
    @CsvSource({"44100, 48000", "48000, 32000", "8000, 44100", "655350, 8000", "11025, 11024"})
    void blocksFitTogether(int inputRate, int outputRate) {
        Random random = new Random(1L);
        float[][] input = new float[2][20000];
        for (float[] channel : input) {
            for (int i = 0; i < channel.length; i++) channel[i] = random.nextFloat() - 0.5F;
        }
        SampleRateConverter converter = new SampleRateConverter(inputRate, outputRate, 2);
        float[][] expected = convertAll(converter, input, outputRate, input[0].length);
        assertEquals(Math.ceil((20000.0D * outputRate) / inputRate), expected[0].length);
        for (int blockLength : new int[] { 1, 63, 1152 }) {
            converter.reset();
            assertArrayEquals(expected, convertAll(converter, input, outputRate, blockLength));
        }
    }

    @Test
    void constantSignalsStayConstant() {
        float[][] input = new float[1][5000];
        Arrays.fill(input[0], 0.5F);
        float[] output = convertAll(new SampleRateConverter(44100, 48000, 1), input, 48000, 5000)[0];
        for (int i = 100; i < output.length; i++) assertEquals(0.5F, output[i], 1.0e-6F);
    }

    private static float[][] convertAll(SampleRateConverter converter, float[][] input, int outputRate, int blockLength) {
        int maxCount = SampleRateConverter.getMaxOutput(blockLength, converter.inputRate, outputRate);
        float[][] block = new float[input.length][maxCount];
        float[][] output = new float[input.length][SampleRateConverter.getMaxOutput(input[0].length, converter.inputRate, outputRate) + 1];
        int length = 0;
        for (int start = 0; start < input[0].length; start += blockLength) {
            int from = start;
            int frames = Math.min(blockLength, input[0].length - start);
            float[][] part = Arrays.stream(input).map(channel -> Arrays.copyOfRange(channel, from, from + frames)).toArray(float[][]::new);
            int count = converter.convert(part, frames, block);
            assertTrue(count <= maxCount);
            for (int channel = 0; channel < input.length; channel++) System.arraycopy(block[channel], 0, output[channel], length, count);
            length += count;
        }
        int count = length;
        return Arrays.stream(output).map(channel -> Arrays.copyOf(channel, count)).toArray(float[][]::new);
    }

}
