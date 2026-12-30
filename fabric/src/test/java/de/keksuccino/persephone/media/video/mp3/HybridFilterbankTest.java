package de.keksuccino.persephone.media.video.mp3;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

class HybridFilterbankTest {

    private static final int LINES = 576;

    /**
     * Compares two granules with the formulas of the specification (section 4.3.12), so the overlap between them is a part of it.
     */
    @ParameterizedTest
    @CsvSource({"0, 0, 0", "1, 0, 0", "2, 0, 0", "3, 0, 0", "1, 2, 2", "2, 2, 2", "3, 2, 2", "2, 2, 4", "0, 2, 0", "1, 2, 0", "2, 3, 0"})
    void samplesMatchFormulas(int firstType, int secondType, int mixedSubbands) {
        HybridFilterbank filterbank = new HybridFilterbank();
        Random random = new Random(1L);
        double[] overlap = new double[LINES];
        float[] samples = new float[LINES];
        for (int blockType : new int[] { firstType, secondType }) {
            // The highest subbands are silent
            int end = 500 + random.nextInt(20);
            float[] spectrum = new float[LINES];
            for (int line = 0; line < end; line++) spectrum[line] = random.nextFloat() - 0.5F;
            double[] expected = transform(spectrum, blockType, (blockType == GranuleInfo.NORMAL_BLOCK) ? 0 : mixedSubbands, overlap);
            filterbank.transform(spectrum, end, createInfo(blockType, mixedSubbands), samples);
            for (int i = 0; i < LINES; i++) assertEquals(expected[i], samples[i], 5.0e-6D, "Type " + blockType + ", time " + (i / 32) + ", subband " + (i % 32));
        }
    }

    /**
     * The end of the spectrum only saves time.
     */
    @Test
    void silentSubbandsOnlyHaveTheOverlap() {
        HybridFilterbank filterbank = new HybridFilterbank();
        HybridFilterbank other = new HybridFilterbank();
        Random random = new Random(2L);
        for (int end : new int[] { 576, 300, 37, 0, 0, 18, 576, 0 }) {
            float[] spectrum = new float[LINES];
            for (int line = 0; line < end; line++) spectrum[line] = random.nextFloat();
            float[] samples = new float[LINES];
            float[] otherSamples = new float[LINES];
            samples[LINES - 1] = 1.0F;
            GranuleInfo info = createInfo(random.nextBoolean() ? GranuleInfo.SHORT_BLOCKS : GranuleInfo.NORMAL_BLOCK, 0);
            other.transform(spectrum.clone(), LINES, info, otherSamples);
            filterbank.transform(spectrum, end, info, samples);
            assertArrayEquals(otherSamples, samples, 1.0e-9F);
        }
    }

    private static GranuleInfo createInfo(int blockType, int mixedSubbands) {
        GranuleInfo info = new GranuleInfo();
        info.blockType = blockType;
        info.mixedSubbands = (blockType == GranuleInfo.NORMAL_BLOCK) ? 0 : mixedSubbands;
        return info;
    }

    private static double[] transform(float[] spectrum, int blockType, int mixedSubbands, double[] overlap) {
        double[] lines = new double[LINES];
        for (int i = 0; i < LINES; i++) lines[i] = spectrum[i];
        int longSubbands = (blockType == GranuleInfo.SHORT_BLOCKS) ? mixedSubbands : 32;
        double[] c = { -0.6D, -0.535D, -0.33D, -0.185D, -0.095D, -0.041D, -0.0142D, -0.0037D };
        for (int subband = 1; subband < longSubbands; subband++) {
            for (int i = 0; i < 8; i++) {
                double length = Math.sqrt(1.0D + (c[i] * c[i]));
                double lower = lines[(18 * subband) - 1 - i];
                double upper = lines[(18 * subband) + i];
                lines[(18 * subband) - 1 - i] = (lower - (upper * c[i])) / length;
                lines[(18 * subband) + i] = (upper + (lower * c[i])) / length;
            }
        }
        double[] samples = new double[LINES];
        for (int subband = 0; subband < 32; subband++) {
            double[] block = new double[36];
            int type = (subband < mixedSubbands) ? GranuleInfo.NORMAL_BLOCK : blockType;
            if (type == GranuleInfo.SHORT_BLOCKS) {
                for (int number = 0; number < 3; number++) {
                    for (int i = 0; i < 12; i++) block[6 + (6 * number) + i] += Math.sin((Math.PI / 12.0D) * (i + 0.5D)) * transformLines(lines, (18 * subband) + number, 3, 6, i);
                }
            } else {
                for (int i = 0; i < 36; i++) block[i] = getLongWindow(type, i) * transformLines(lines, 18 * subband, 1, 18, i);
            }
            for (int i = 0; i < 18; i++) {
                double sign = (((i & subband) & 1) != 0) ? -1.0D : 1.0D;
                samples[(32 * i) + subband] = sign * (overlap[(18 * subband) + i] + block[i]);
                overlap[(18 * subband) + i] = block[18 + i];
            }
        }
        return samples;
    }

    private static double transformLines(double[] lines, int first, int step, int count, int i) {
        double sum = 0.0D;
        for (int k = 0; k < count; k++) sum += lines[first + (k * step)] * Math.cos((Math.PI / (4 * count)) * ((2 * i) + 1 + count) * ((2 * k) + 1));
        return sum;
    }

    private static double getLongWindow(int type, int i) {
        double normal = Math.sin((Math.PI / 36.0D) * (i + 0.5D));
        if (type == GranuleInfo.START_BLOCK) {
            if (i < 18) return normal;
            if (i < 24) return 1.0D;
            return (i < 30) ? Math.sin((Math.PI / 12.0D) * ((i - 18) + 0.5D)) : 0.0D;
        }
        if (type == GranuleInfo.STOP_BLOCK) {
            if (i < 6) return 0.0D;
            if (i < 12) return Math.sin((Math.PI / 12.0D) * ((i - 6) + 0.5D));
            return (i < 18) ? 1.0D : normal;
        }
        return normal;
    }

}
