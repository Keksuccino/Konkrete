package de.keksuccino.persephone.media.video.opus.celt;

import org.junit.jupiter.api.Test;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PeriodicExtensionTest {

    private static final int OVERLAP = 120;
    private static final int FILTER_PERIOD = 240;
    private static final float FILTER_GAIN = 0.75F;

    private final ChannelOutput output = new ChannelOutput();
    private final ChannelOutput[] outputs = {this.output};
    private final PeriodicExtension extension = new PeriodicExtension();

    /**
     * A tone has to go on through a gap and into the frame after it, as if nothing was missing.
     */
    @Test
    void tonesContinue() {
        // The filter is active, so the overlap of the last block isn't filtered yet
        this.output.postFilter.apply(new float[PostFilter.MAX_DISTANCE + (2 * OVERLAP)], PostFilter.MAX_DISTANCE, 2 * OVERLAP, FILTER_PERIOD, FILTER_GAIN, 1);
        for (int i = -ChannelOutput.HISTORY; i < 0; i++) this.output.signal[this.output.position + i] = getTone(i);
        for (int i = 0; i < (OVERLAP / 2); i++) this.output.signal[this.output.position + i] = (ChannelOutput.WINDOW[OVERLAP - 1 - i] * getUnfilteredTone(i)) + (ChannelOutput.WINDOW[i] * getUnfilteredTone(OVERLAP - 1 - i));
        assertTrue(this.extension.start(this.outputs));

        this.extension.write(this.outputs, 480, 0.8F);
        this.checkFrame(0, 480, 1.0F, 0.8F);
        this.extension.write(this.outputs, 120, 1.0F);
        this.checkFrame(480, 120, 0.8F, 0.8F);
        this.extension.write(this.outputs, 960, 0.5F);
        this.checkFrame(600, 960, 0.8F, 0.4F);

        // The start of the next frame. The filter is off, because the end of the gap is filtered already.
        int time = 1560;
        for (int i = 0; i < (OVERLAP / 2); i++) this.output.signal[this.output.position + OVERLAP - 1 - i] = 0.4F * ((ChannelOutput.WINDOW[OVERLAP - 1 - i] * getTone(time + OVERLAP - 1 - i)) - (ChannelOutput.WINDOW[i] * getTone(time + i)));
        this.output.overlap(0);
        this.output.postFilter.apply(this.output.signal, this.output.position, OVERLAP, FILTER_PERIOD, 0.0F, 0);
        // The gap would have been even quieter there
        this.checkFrame(time, OVERLAP, 0.4F, 0.375F);
    }

    /**
     * If the last period isn't the same as the one before it, every repetition would start with a jump.
     */
    @Test
    void changingTonesHaveNoJumps() {
        for (int i = -ChannelOutput.HISTORY; i < 0; i++) this.output.signal[this.output.position + i] = 1000.0F * (float) (Math.exp(i / 600.0D) * Math.cos((2.0D * Math.PI * i) / 200.0D));
        assertTrue(this.extension.start(this.outputs));
        this.extension.write(this.outputs, 960, 1.0F);
        double largestStep = 0.0D;
        // The overlap at the start fades in
        for (int i = OVERLAP; i < 960; i++) largestStep = Math.max(largestStep, Math.abs(this.output.signal[this.output.position + i] - this.output.signal[this.output.position + i - 1]));
        assertTrue(largestStep < 60.0D, "Step of " + largestStep);
    }

    @Test
    void noiseIsNotPeriodic() {
        Random random = new Random(1L);
        for (int i = 0; i < ChannelOutput.HISTORY; i++) this.output.signal[this.output.position - 1 - i] = 1000.0F * (float) random.nextGaussian();
        assertFalse(this.extension.start(this.outputs));
    }

    /**
     * @param time Time of the first sample.
     */
    private void checkFrame(int time, int samples, float startLevel, float endLevel) {
        float[] signal = this.output.signal;
        for (int i = 0; i < samples; i++) {
            float level = startLevel + ((endLevel - startLevel) * (i / (float) samples));
            // Blocks with different levels can't cancel their mirrored parts completely
            assertEquals(level * getTone(time + i), signal[this.output.position + i], 40.0F, "Sample " + (time + i));
        }
        this.output.finishFrame(samples, new float[samples], 0);
    }

    /**
     * 1000 times a few harmonics of a tone with a period of 240 samples.
     */
    private static float getTone(int time) {
        double phase = (2.0D * Math.PI * time) / 240.0D;
        return (float) (1000.0D * (Math.cos(phase) + (0.5D * Math.sin(2.0D * phase)) + (0.3D * Math.cos(5.0D * phase))));
    }

    private static float getUnfilteredTone(int time) {
        int source = time - FILTER_PERIOD;
        return getTone(time) - (FILTER_GAIN * ((0.4638671875F * getTone(source)) + (0.2680664062F * (getTone(source - 1) + getTone(source + 1)))));
    }

}
