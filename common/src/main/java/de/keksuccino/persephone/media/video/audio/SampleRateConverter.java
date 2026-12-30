package de.keksuccino.persephone.media.video.audio;

import org.jetbrains.annotations.NotNull;
import java.util.Arrays;

/**
 * Changes the sample rate of sound, for tracks whose rate changes in the middle or is too high for playing.<br><br>
 *
 * Samples describe a smooth curve. The value of that curve at any time is the sum of all samples around it, each one weighted with a sinc function that has its center at that time. The function never
 * ends, so a {@link KaiserWindow} fades it out after some samples. For a lower sample rate, the function gets stretched. That removes the frequencies that don't fit into the new rate, which would come out as
 * other, wrong tones. The table has the weights for some times between two samples, and what lies between these gets interpolated.<br><br>
 *
 * Every value needs samples from before and after it. So the output comes half a filter length too late, less than a millisecond for normal rates. The number of samples is always exact: it never
 * differs by more than one from what the length of the input needs.
 */
final class SampleRateConverter {

    /** How many samples count for a value, before the stretching for lower rates. More of them keep more of the highest frequencies. */
    private static final int MIN_TAPS = 64;
    /** The highest frequency that stays, as a part of what the lower one of both rates can have. The filter needs the rest to get down to silence. */
    private static final double CUTOFF = 0.94D;
    /** The shape of the window, for wrong frequencies that are 80 dB quieter. */
    private static final double WINDOW_SHAPE = 7.86D;
    /** Between two samples. Interpolating between them causes errors below -100 dB. */
    private static final int MAX_PHASES = 512;
    private static final int MIN_PHASES = 16;

    final int inputRate;
    /** For every output sample, the time goes on by {@link #step} divided by this, measured in input samples. */
    private final int divisor;
    private final int step;
    private final int taps;
    private final int phases;
    /** The weights for all phases one after another, and once more the first phase, moved by one sample. */
    private final float[] weights;
    /** The last samples of every channel, and behind them the new ones. */
    private final float[][] input;
    /** Time of the next output sample behind the last input sample that it needs, multiplied with {@link #divisor}. It can be larger than the divisor, then the next samples aren't there yet. */
    private long time;

    SampleRateConverter(int inputRate, int outputRate, int channels) {
        this.inputRate = inputRate;
        int common = getCommonDivisor(inputRate, outputRate);
        this.divisor = outputRate / common;
        this.step = inputRate / common;
        double ratio = Math.min(1.0D, outputRate / (double) inputRate);
        // A multiple of 4, see interpolate
        this.taps = 4 * (int) Math.ceil(MIN_TAPS / (4.0D * ratio));
        // A stretched function changes more slowly, so it needs fewer phases
        this.phases = Math.max(MIN_PHASES, (int) Math.ceil(MAX_PHASES * ratio));
        this.weights = createWeights(this.taps, this.phases, CUTOFF * ratio);
        this.input = new float[channels][this.taps - 1];
    }

    private static int getCommonDivisor(int a, int b) {
        return (b == 0) ? a : getCommonDivisor(b, a % b);
    }

    private static float @NotNull [] createWeights(int taps, int phases, double cutoff) {
        float[] weights = new float[taps * (phases + 1)];
        double[] row = new double[taps];
        double center = taps / 2.0D;
        for (int phase = 0; phase <= phases; phase++) {
            double sum = 0.0D;
            for (int tap = 0; tap < taps; tap++) {
                double distance = (tap + 1) - center - (phase / (double) phases);
                double angle = Math.PI * cutoff * distance;
                row[tap] = KaiserWindow.getValue(distance / center, WINDOW_SHAPE) * ((angle == 0.0D) ? 1.0D : (Math.sin(angle) / angle));
                sum += row[tap];
            }
            // All phases need the same sum, otherwise a constant signal wouldn't stay constant
            for (int tap = 0; tap < taps; tap++) weights[(phase * taps) + tap] = (float) (row[tap] / sum);
        }
        return weights;
    }

    /**
     * How many samples per channel come out at most.
     */
    static int getMaxOutput(int frames, int inputRate, int outputRate) {
        return Math.toIntExact((((long) frames * outputRate) + inputRate - 1L) / inputRate);
    }

    void reset() {
        for (float[] channel : this.input) Arrays.fill(channel, 0.0F);
        this.time = 0L;
    }

    /**
     * Converts the next samples.
     *
     * @param samples The samples of every channel, from index 0 on.
     * @param frames Number of samples per channel.
     * @param output Gets the samples from index 0 on. Needs space for {@link #getMaxOutput(int, int, int)}.
     * @return Number of samples per channel that got written. It's different from call to call, but always right for all calls together.
     */
    int convert(float @NotNull [] @NotNull [] samples, int frames, float @NotNull [] @NotNull [] output) {
        int history = this.taps - 1;
        int count = 0;
        long time = this.time;
        for (int channel = 0; channel < samples.length; channel++) {
            if (this.input[channel].length < (history + frames)) this.input[channel] = Arrays.copyOf(this.input[channel], history + frames);
            float[] input = this.input[channel];
            System.arraycopy(samples[channel], 0, input, history, frames);
            float[] target = output[channel];
            count = 0;
            time = this.time;
            for (long end = (long) frames * this.divisor; time < end; time += this.step) {
                int position = (int) (time / this.divisor);
                double phase = ((time % this.divisor) * (double) this.phases) / this.divisor;
                int row = (int) phase;
                target[count++] = interpolate(input, position, this.weights, row * this.taps, this.taps, (float) (phase - row));
            }
            System.arraycopy(input, frames, input, 0, history);
        }
        this.time = time - ((long) frames * this.divisor);
        return count;
    }

    /**
     * Adds up the weighted samples. The weights are between the ones of two phases.
     *
     * @param first Index of the weights of the first phase. The ones of the second phase are right behind them.
     * @param fraction 0 for the first phase, 1 for the second one.
     */
    private static float interpolate(float @NotNull [] input, int position, float @NotNull [] weights, int first, int taps, float fraction) {
        // Four sums, so an addition doesn't have to wait for the one before it
        float sum0 = 0.0F;
        float sum1 = 0.0F;
        float sum2 = 0.0F;
        float sum3 = 0.0F;
        int second = first + taps;
        for (int i = 0; i < taps; i += 4) {
            sum0 += input[position + i] * (weights[first + i] + (fraction * (weights[second + i] - weights[first + i])));
            sum1 += input[position + i + 1] * (weights[first + i + 1] + (fraction * (weights[second + i + 1] - weights[first + i + 1])));
            sum2 += input[position + i + 2] * (weights[first + i + 2] + (fraction * (weights[second + i + 2] - weights[first + i + 2])));
            sum3 += input[position + i + 3] * (weights[first + i + 3] + (fraction * (weights[second + i + 3] - weights[first + i + 3])));
        }
        return (sum0 + sum1) + (sum2 + sum3);
    }

}
