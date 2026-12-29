package de.keksuccino.persephone.media.video.opus.silk;

import org.jetbrains.annotations.NotNull;
import java.util.Arrays;

/**
 * Converts one channel to 48 kHz (section 4.2.9). The specification leaves the method open, but not the delay, because the CELT part of hybrid frames has to fit to the result.<br><br>
 *
 * The first step doubles the sample rate with two chains of all-pass filters, one for the samples at the old positions and one for the ones between them. The second step interpolates between these
 * samples with short filters. The delay of both together with {@link Bandwidth#resamplerDelay} is the one of table 54.
 */
final class Resampler {

    static final int OUTPUT_KILOHERTZ = 48;
    /** The coefficients of the all-pass filters (Q16). */
    private static final int EVEN_1 = 1746;
    private static final int EVEN_2 = 14986;
    private static final int EVEN_3 = 39083;
    private static final int ODD_1 = 6854;
    private static final int ODD_2 = 25769;
    private static final int ODD_3 = 55542;
    /** Samples that the interpolation needs for one output sample. */
    private static final int TAPS = 8;
    private static final int PHASES = 12;
    /** The first half of the interpolation filters for the positions 0/12 to 11/12 between two samples (Q15). The second half is the mirrored first half of the opposite position. */
    private static final int[][] FILTERS = {
            {189, -600, 617, 30567},
            {117, -159, -1070, 29704},
            {52, 221, -2392, 28276},
            {-4, 529, -3350, 26341},
            {-48, 758, -3956, 23973},
            {-80, 905, -4235, 21254},
            {-99, 972, -4222, 18278},
            {-107, 967, -3957, 15143},
            {-103, 896, -3487, 11950},
            {-91, 773, -2865, 8798},
            {-71, 611, -2143, 5784},
            {-46, 425, -1375, 2996}
    };
    private static final int MAX_DELAY = 16;

    /** Input samples that the last call didn't use yet. */
    private final short[] delayed = new short[MAX_DELAY];
    /** What the all-pass filters remember (Q10), first the three for even and then the three for odd positions. */
    private final int[] states = new int[6];
    /** The samples with the doubled sample rate: the last {@link #TAPS} ones from before, and then the ones of this call. */
    private final short[] doubled = new short[TAPS + (2 * SilkDecoder.MAX_FRAME_LENGTH)];

    void reset() {
        Arrays.fill(this.delayed, (short) 0);
        Arrays.fill(this.states, 0);
        Arrays.fill(this.doubled, 0, TAPS, (short) 0);
    }

    /**
     * Continues with everything that the other one got so far.
     */
    void copyFrom(@NotNull Resampler other) {
        System.arraycopy(other.delayed, 0, this.delayed, 0, MAX_DELAY);
        System.arraycopy(other.states, 0, this.states, 0, this.states.length);
        System.arraycopy(other.doubled, 0, this.doubled, 0, TAPS);
    }

    /**
     * Converts the next samples of the channel. They continue right behind the ones of the last call.
     *
     * @param length At least the delay of the bandwidth. The output has 48 / kilohertz times as many samples.
     */
    void resample(@NotNull Bandwidth bandwidth, short @NotNull [] input, int length, float @NotNull [] output, int outputOffset) {
        int delay = bandwidth.resamplerDelay;
        this.doubleRate(this.delayed, delay, TAPS);
        this.doubleRate(input, length - delay, TAPS + (2 * delay));
        System.arraycopy(input, length - delay, this.delayed, 0, delay);
        this.interpolate(bandwidth.kilohertz, length, output, outputOffset);
        System.arraycopy(this.doubled, 2 * length, this.doubled, 0, TAPS);
    }

    private void doubleRate(short @NotNull [] input, int length, int position) {
        int even1 = this.states[0];
        int even2 = this.states[1];
        int even3 = this.states[2];
        int odd1 = this.states[3];
        int odd2 = this.states[4];
        int odd3 = this.states[5];
        for (int i = 0; i < length; i++) {
            int value = input[i] << 10;
            int change = FixedPoint.multiplyQ16(value - even1, EVEN_1);
            int first = even1 + change;
            even1 = value + change;
            change = FixedPoint.multiplyQ16(first - even2, EVEN_2);
            int second = even2 + change;
            even2 = first + change;
            change = FixedPoint.multiplyQ16(second - even3, EVEN_3);
            this.doubled[position + (2 * i)] = (short) FixedPoint.clamp16(FixedPoint.roundedShift(even3 + change, 10));
            even3 = second + change;

            change = FixedPoint.multiplyQ16(value - odd1, ODD_1);
            first = odd1 + change;
            odd1 = value + change;
            change = FixedPoint.multiplyQ16(first - odd2, ODD_2);
            second = odd2 + change;
            odd2 = first + change;
            change = FixedPoint.multiplyQ16(second - odd3, ODD_3);
            this.doubled[position + (2 * i) + 1] = (short) FixedPoint.clamp16(FixedPoint.roundedShift(odd3 + change, 10));
            odd3 = second + change;
        }
        this.states[0] = even1;
        this.states[1] = even2;
        this.states[2] = even3;
        this.states[3] = odd1;
        this.states[4] = odd2;
        this.states[5] = odd3;
    }

    private void interpolate(int kilohertz, int length, float @NotNull [] output, int outputOffset) {
        short[] doubled = this.doubled;
        int ratio = OUTPUT_KILOHERTZ / kilohertz;
        for (int j = 0; j < ratio; j++) {
            // The distance between two output samples is kilohertz / 24 of the one between two doubled ones
            int distance = (j * kilohertz * PHASES) / (OUTPUT_KILOHERTZ / 2);
            int[] left = FILTERS[distance % PHASES];
            int[] right = FILTERS[PHASES - 1 - (distance % PHASES)];
            int start = distance / PHASES;
            for (int i = 0; i < length; i++) {
                int position = start + (2 * i);
                int sum = (doubled[position] * left[0]) + (doubled[position + 1] * left[1]) + (doubled[position + 2] * left[2]) + (doubled[position + 3] * left[3]);
                sum += (doubled[position + 4] * right[3]) + (doubled[position + 5] * right[2]) + (doubled[position + 6] * right[1]) + (doubled[position + 7] * right[0]);
                output[outputOffset + (i * ratio) + j] = FixedPoint.clamp16(FixedPoint.roundedShift(sum, 15));
            }
        }
    }

}
