package de.keksuccino.persephone.media.video.ac3;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

class TransientRepairTest {

    private static final int FRAME = 1536;

    /**
     * The transient is at 1480 + 256 samples. The noise starts with the block in front of its block, so 456 samples earlier. Another 100 samples and the fade also get replaced.
     */
    @ParameterizedTest
    @ValueSource(ints = { 256, 512, 768, 1536 })
    void replacesTheNoiseWithEarlierSamples(int frameSamples) {
        float[] samples = createRamp(3 * FRAME);
        process(new TransientRepair(), samples, frameSamples, 0, 1480, 100);
        int end = 1736;
        int start = end - (456 + 100 + 256);
        int distance = (256 + 456) - 100;
        for (int i = 0; i < samples.length; i++) {
            if ((i < start) || (i >= end)) {
                assertEquals(i, samples[i], "Sample " + i);
            } else if ((i >= (start + 256)) && (i < (end - 128))) {
                assertEquals(i - distance, samples[i], "Sample " + i);
            }
        }
        // Both fades are half finished in their middle
        assertEquals((start + 128) - (0.5D * distance), samples[start + 128], 3.0D);
        assertEquals((end - 64) - (0.5D * distance), samples[end - 64], 5.0D);
        for (int i = start + 1; i < (start + 256); i++) assertEquals(samples[i - 1], samples[i], 5.0F);
    }

    /** At 1024, the first sample of the copy is the first one of the frame. With earlier positions, it would have to come from the frame before. */
    @Test
    void copiesNeverComeFromTheFrameBefore() {
        float[] expected = createRamp(3 * FRAME);
        float[] samples = expected.clone();
        process(new TransientRepair(), samples, FRAME, FRAME, 1020, 0);
        assertArrayEquals(expected, samples);
        process(new TransientRepair(), samples, FRAME, FRAME, 1024, 0);
        assertEquals((FRAME + 1100) - 512, samples[FRAME + 1100]);
    }

    @Test
    void resetForgetsPartsThatAreNotOverYet() {
        float[] expected = createRamp(2 * FRAME);
        TransientRepair repair = new TransientRepair();
        process(repair, Arrays.copyOf(expected, FRAME), FRAME, 0, 2400, 0);
        repair.reset();
        float[] samples = expected.clone();
        process(repair, samples, FRAME, 0, FrameSettings.NO_TRANSIENT, 0);
        assertArrayEquals(expected, samples);
    }

    /** Numbers that always count down would overflow after a few hours. */
    @Test
    void worksAfterManyHours() {
        TransientRepair repair = new TransientRepair();
        FrameSettings settings = new FrameSettings();
        settings.setStandard();
        float[][] channels = { new float[256] };
        // With 48000 Hz, that's more than 12 hours
        for (long i = 0L; i <= (1L << 31); i += 256L) repair.process(channels, 1, 256, settings);
        float[] samples = createRamp(3 * FRAME);
        process(repair, samples, 256, 0, 1480, 100);
        float[] expected = createRamp(3 * FRAME);
        process(new TransientRepair(), expected, 256, 0, 1480, 100);
        assertArrayEquals(expected, samples);
    }

    /** Broken frames could have any position. */
    @Test
    void neverChangesWhatIsAlreadyPlayed() {
        float[] expected = createRamp(4 * FRAME);
        for (int position = 0; position < 4096; position += 4) {
            float[] samples = expected.clone();
            process(new TransientRepair(), samples, FRAME, FRAME, position, 255);
            assertArrayEquals(Arrays.copyOf(expected, FRAME), Arrays.copyOf(samples, FRAME));
        }
    }

    /**
     * Processes all samples in frames.
     *
     * @param frame Where the frame with the transient starts.
     */
    private static void process(TransientRepair repair, float[] samples, int frameSamples, int frame, int position, int length) {
        FrameSettings settings = new FrameSettings();
        for (int start = 0; start < samples.length; start += frameSamples) {
            settings.setStandard();
            if (start == frame) {
                settings.transients[1] = position;
                settings.transientLengths[1] = length;
            }
            float[][] channels = { new float[frameSamples], Arrays.copyOfRange(samples, start, start + frameSamples) };
            repair.process(channels, 2, frameSamples, settings);
            assertArrayEquals(new float[frameSamples], channels[0]);
            System.arraycopy(channels[1], 0, samples, start, frameSamples);
        }
    }

    private static float[] createRamp(int length) {
        float[] samples = new float[length];
        for (int i = 0; i < length; i++) samples[i] = i;
        return samples;
    }

}
