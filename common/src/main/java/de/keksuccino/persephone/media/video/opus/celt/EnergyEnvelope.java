package de.keksuccino.persephone.media.video.opus.celt;

import de.keksuccino.persephone.media.video.opus.FrequencyTable;
import de.keksuccino.persephone.media.video.opus.RangeDecoder;
import org.jetbrains.annotations.NotNull;
import java.util.Arrays;

/**
 * The energy of every band (RFC 6716, section 4.3.2). It's stored as logarithm to the base of 2 of the amplitude, so one step is 6 dB, and relative to the average energy that a band has in typical
 * music.<br><br>
 *
 * A frame has the energies in three steps, with other values between them. The order is always the same:
 * <ol>
 *     <li>{@link #readCoarse(RangeDecoder, FrameSettings)} reads them in steps of 6 dB.</li>
 *     <li>{@link #readFine(RangeDecoder, FrameSettings, BitAllocation)} makes them more exact, with the bits that the {@link BitAllocation} planned for that.</li>
 *     <li>{@link #readFinal(RangeDecoder, FrameSettings, BitAllocation)} uses the bits that are left behind the spectrum.</li>
 * </ol>
 * After that, {@link #finishFrame(FrameSettings, boolean)} has to follow. Missing frames only need {@link #fade(int)}.
 */
final class EnergyEnvelope {

    /** The average energies. The specification only has them in its code. They have to be the same as in the encoder. */
    private static final float[] MEANS = {6.4375F, 6.25F, 5.75F, 5.3125F, 5.0625F, 4.8125F, 4.5F, 4.375F, 4.875F, 4.6875F, 4.5625F, 4.4375F, 4.875F, 4.625F, 4.3125F, 4.5F, 4.375F, 4.625F, 4.75F, 4.4375F, 3.75F};
    /** Energy of bands without any sound. */
    private static final float SILENCE = -28.0F;
    /** Energies below this don't make a difference for the prediction. */
    private static final float MIN_PREDICTED = -9.0F;
    /** Section 8 of RFC 8251: broken frames could cause infinite values without a limit. */
    private static final float MAX_ENERGY = 32.0F;
    /** How much of the energy in the last frame predicts the current one (alpha in the specification), for every size shift. */
    private static final float[] TIME_PREDICTION = {29440.0F / 32768.0F, 26112.0F / 32768.0F, 21248.0F / 32768.0F, 16384.0F / 32768.0F};
    /** How much of the differences in lower bands doesn't predict the next band (beta in the specification). */
    private static final float[] BAND_PREDICTION = {30147.0F / 32768.0F, 22282.0F / 32768.0F, 12124.0F / 32768.0F, 6554.0F / 32768.0F};
    private static final float INTRA_BAND_PREDICTION = 4915.0F / 32768.0F;
    /**
     * The probability models of the coarse energy (e_prob_model in the specification, which only has it in its code), for every size shift, first for normal and then for intra frames. Every band has two
     * values: the probability of 0 in units of 1/256, and how fast the probability gets smaller for higher values, also in units of 1/256.
     */
    private static final short[][] COARSE_MODELS = {
            {72, 127, 65, 129, 66, 128, 65, 128, 64, 128, 62, 128, 64, 128, 64, 128, 92, 78, 92, 79, 92, 78, 90, 79, 116, 41, 115, 40, 114, 40, 132, 26, 132, 26, 145, 17, 161, 12, 176, 10, 177, 11},
            {24, 179, 48, 138, 54, 135, 54, 132, 53, 134, 56, 133, 55, 132, 55, 132, 61, 114, 70, 96, 74, 88, 75, 88, 87, 74, 89, 66, 91, 67, 100, 59, 108, 50, 120, 40, 122, 37, 97, 43, 78, 50},
            {83, 78, 84, 81, 88, 75, 86, 74, 87, 71, 90, 73, 93, 74, 93, 74, 109, 40, 114, 36, 117, 34, 117, 34, 143, 17, 145, 18, 146, 19, 162, 12, 165, 10, 178, 7, 189, 6, 190, 8, 177, 9},
            {23, 178, 54, 115, 63, 102, 66, 98, 69, 99, 74, 89, 71, 91, 73, 91, 78, 89, 86, 80, 92, 66, 93, 64, 102, 59, 103, 60, 104, 60, 117, 52, 123, 44, 138, 35, 133, 31, 97, 38, 77, 45},
            {61, 90, 93, 60, 105, 42, 107, 41, 110, 45, 116, 38, 113, 38, 112, 38, 124, 26, 132, 27, 136, 19, 140, 20, 155, 14, 159, 16, 158, 18, 170, 13, 177, 10, 187, 8, 192, 6, 175, 9, 159, 10},
            {21, 178, 59, 110, 71, 86, 75, 85, 84, 83, 91, 66, 88, 73, 87, 72, 92, 75, 98, 72, 105, 58, 107, 54, 115, 52, 114, 55, 112, 56, 129, 51, 132, 40, 150, 33, 140, 29, 98, 35, 77, 42},
            {42, 121, 96, 66, 108, 43, 111, 40, 117, 44, 123, 32, 120, 36, 119, 33, 127, 33, 134, 34, 139, 21, 147, 23, 152, 20, 158, 25, 154, 26, 166, 21, 173, 16, 184, 13, 184, 10, 150, 13, 139, 15},
            {22, 178, 63, 114, 74, 82, 84, 83, 92, 82, 103, 62, 96, 72, 96, 67, 101, 73, 107, 72, 113, 55, 118, 52, 125, 52, 118, 52, 117, 55, 135, 49, 137, 39, 157, 32, 145, 29, 97, 33, 77, 40},
    };
    /** How much the background noise can get louder in 120 samples. */
    private static final float BACKGROUND_RISE = 0.001F;
    /** How much missing frames get quieter in 120 samples (150 dB per second), until only the background noise is left (12 dB per second). */
    private static final float FADE = 0.0625F;
    private static final float BACKGROUND_FADE = 0.005F;
    /** How much lower the prediction starts after a missing frame, for every size shift. Errors stay longer with shorter frames. */
    private static final float[] SAFETY = {1.5F, 0.5F, 0.0F, 0.0F};
    private static final int COARSE_MODEL_BITS = 15;
    /** Powers of 2 with the exponents 0, 1/32, 2/32... */
    private static final int POWER_STEPS = 32;
    private static final double[] POWERS = new double[POWER_STEPS];
    private static final double REST_SCALE = Math.log(2.0D) / POWER_STEPS;
    /** The probabilities of the values 0, -1 and 1, for frames that are nearly full. */
    private static final FrequencyTable SMALL_MODEL = FrequencyTable.of(2, 1, 1);

    static {
        for (int i = 0; i < POWER_STEPS; i++) POWERS[i] = Math.pow(2.0D, i / (double) POWER_STEPS);
    }

    /** The energies of the current frame. Both channels are always valid, also for mono packets. */
    final float[][] energies = new float[2][Bands.COUNT];
    /** The energies of the last two frames that weren't transient, and lower if a transient frame after them had less. */
    private final float[][] lastEnergies = new float[2][Bands.COUNT];
    private final float[][] secondLastEnergies = new float[2][Bands.COUNT];
    /** Estimated energies of the background noise. They follow the energies down immediately, but up only slowly. */
    private final float[][] backgroundEnergies = new float[2][Bands.COUNT];
    private final float[] bandPredictions = new float[2];
    /** The last frame was missing. */
    private boolean uncertain;

    EnergyEnvelope() {
        this.reset();
    }

    void reset() {
        for (int channel = 0; channel < 2; channel++) {
            Arrays.fill(this.energies[channel], 0.0F);
            Arrays.fill(this.lastEnergies[channel], SILENCE);
            Arrays.fill(this.secondLastEnergies[channel], SILENCE);
            Arrays.fill(this.backgroundEnergies[channel], 0.0F);
        }
        this.uncertain = false;
    }

    /**
     * Reads the energy of every band in steps of 6 dB (section 4.3.2.1). They are stored as differences to a prediction, which comes from the last frame and from the lower bands of this one.
     */
    void readCoarse(@NotNull RangeDecoder range, @NotNull FrameSettings frame) {
        if (frame.channels == 1) {
            // The packet before this one could have been stereo
            for (int band = 0; band < Bands.COUNT; band++) this.energies[0][band] = Math.max(this.energies[0][band], this.energies[1][band]);
        }
        boolean intra = (FrameSettings.getFreeBits(range) >= 3) && range.readFlag(3);
        float timePrediction = intra ? 0.0F : TIME_PREDICTION[frame.sizeShift];
        float keptDifference = 1.0F - (intra ? INTRA_BAND_PREDICTION : BAND_PREDICTION[frame.sizeShift]);
        short[] model = COARSE_MODELS[(2 * frame.sizeShift) + (intra ? 1 : 0)];
        if (this.uncertain) this.limitPrediction(frame);
        this.bandPredictions[0] = 0.0F;
        this.bandPredictions[1] = 0.0F;
        for (int band = frame.startBand; band < frame.endBand; band++) {
            for (int channel = 0; channel < frame.channels; channel++) {
                int difference = readCoarseDifference(range, model, band);
                float[] energies = this.energies[channel];
                energies[band] = (timePrediction * Math.max(energies[band], MIN_PREDICTED)) + this.bandPredictions[channel] + difference;
                this.bandPredictions[channel] += keptDifference * difference;
            }
        }
    }

    /**
     * The next frame can expect changes from a missing one. Quiet errors are better than loud ones, so it starts with the lowest energies of the last frames.
     */
    private void limitPrediction(@NotNull FrameSettings frame) {
        for (int channel = 0; channel < frame.channels; channel++) {
            for (int band = frame.startBand; band < frame.endBand; band++) this.energies[channel][band] = Math.min(this.energies[channel][band], this.getRecentMinimum(frame.channels, channel, band)) - SAFETY[frame.sizeShift];
        }
    }

    private static int readCoarseDifference(@NotNull RangeDecoder range, short @NotNull [] model, int band) {
        int free = FrameSettings.getFreeBits(range);
        if (free >= COARSE_MODEL_BITS) return readLaplace(range, model[2 * band] << 7, model[(2 * band) + 1] << 6);
        if (free >= 2) {
            int symbol = SMALL_MODEL.read(range);
            return (symbol >> 1) ^ -(symbol & 1);
        }
        return ((free < 1) || range.readFlag(1)) ? -1 : 0;
    }

    /**
     * Reads a number with a Laplace distribution. The frequencies of 1, 2, 3... get smaller by a constant factor until they are 1, which they stay up to the end. -1, -2, -3... have the same ones.
     *
     * @param frequency The frequency of 0, out of 32768.
     * @param decay The factor between two frequencies, multiplied with 16384.
     */
    private static int readLaplace(@NotNull RangeDecoder range, int frequency, int decay) {
        int total = 1 << COARSE_MODEL_BITS;
        int code = range.readFrequency(total);
        if (code < frequency) {
            range.skip(0, frequency, total);
            return 0;
        }
        // At least 16 values on both sides have a frequency of 1 or more
        int low = frequency;
        int size = (((total - 32 - frequency) * (16384 - decay)) >> 15) + 1;
        int value = 1;
        while ((size > 1) && (code >= (low + (2 * size)))) {
            low += 2 * size;
            size = (((2 * size - 2) * decay) >> 15) + 1;
            value++;
        }
        if (size <= 1) {
            int steps = (code - low) >> 1;
            value += steps;
            low += 2 * steps;
        }
        boolean negative = code < (low + size);
        if (!negative) low += size;
        range.skip(low, Math.min(low + size, total), total);
        return negative ? -value : value;
    }

    /**
     * Makes the energies more exact than 6 dB, with as many raw bits for every band as {@link BitAllocation#fineBits} has (section 4.3.2.2).
     */
    void readFine(@NotNull RangeDecoder range, @NotNull FrameSettings frame, @NotNull BitAllocation allocation) {
        for (int band = frame.startBand; band < frame.endBand; band++) {
            int bits = allocation.fineBits[band];
            if (bits <= 0) continue;
            for (int channel = 0; channel < frame.channels; channel++) this.energies[channel][band] += readRefinement(range, bits, 1.0F);
        }
    }

    /**
     * Spends the bits that are left at the end of the frame on one more bit for the fine energy of as many bands as possible (section 4.3.2.2).
     */
    void readFinal(@NotNull RangeDecoder range, @NotNull FrameSettings frame, @NotNull BitAllocation allocation) {
        int free = FrameSettings.getFreeBits(range);
        for (int pass = 0; pass < 2; pass++) {
            boolean lowPriority = pass == 1;
            for (int band = frame.startBand; (band < frame.endBand) && (free >= frame.channels); band++) {
                int bits = allocation.fineBits[band];
                if ((bits >= BitAllocation.MAX_FINE_BITS) || (allocation.lowPriority[band] != lowPriority)) continue;
                for (int channel = 0; channel < frame.channels; channel++) this.energies[channel][band] += readRefinement(range, 1, 1.0F / (1 << bits));
                free -= frame.channels;
            }
        }
    }

    /**
     * Splits an interval into equal parts and returns the center of the stored one, relative to the center of the interval.
     */
    private static float readRefinement(@NotNull RangeDecoder range, int bits, float interval) {
        return ((((range.readRawBits(bits) + 0.5F) / (1 << bits)) - 0.5F) * interval);
    }

    /**
     * The lowest energy that a band had in the last two frames. Mono packets use the louder channel.
     */
    float getRecentMinimum(int channels, int channel, int band) {
        float last = this.lastEnergies[channel][band];
        float secondLast = this.secondLastEnergies[channel][band];
        if (channels == 1) {
            last = Math.max(last, this.lastEnergies[1][band]);
            secondLast = Math.max(secondLast, this.secondLastEnergies[1][band]);
        }
        return Math.min(last, secondLast);
    }

    /**
     * Moves the energies of the current frame to the history, which the next frames need. Has to be called after every frame that isn't missing, also after silent ones.
     * {@link #getRecentMinimum(int, int, int)} includes the current frame from then on, so {@link AntiCollapse} has to run before this.
     *
     * @param silent The frame had the silence flag, or no bits were left for its CELT part. Nothing else got read then.
     */
    void finishFrame(@NotNull FrameSettings frame, boolean silent) {
        if (silent) {
            for (int channel = 0; channel < frame.channels; channel++) Arrays.fill(this.energies[channel], SILENCE);
        }
        this.uncertain = false;
        if (frame.channels == 1) System.arraycopy(this.energies[0], 0, this.energies[1], 0, Bands.COUNT);
        for (int channel = 0; channel < 2; channel++) {
            float[] energies = this.energies[channel];
            float[] last = this.lastEnergies[channel];
            float[] secondLast = this.secondLastEnergies[channel];
            float[] background = this.backgroundEnergies[channel];
            for (int band = 0; band < Bands.COUNT; band++) {
                if ((band < frame.startBand) || (band >= frame.endBand)) {
                    energies[band] = 0.0F;
                    last[band] = SILENCE;
                    secondLast[band] = SILENCE;
                } else if (frame.isTransient) {
                    last[band] = Math.min(last[band], energies[band]);
                } else {
                    secondLast[band] = last[band];
                    last[band] = energies[band];
                }
                background[band] = Math.min(background[band] + (BACKGROUND_RISE * (1 << frame.sizeShift)), energies[band]);
            }
        }
    }

    /**
     * Lowers the energies for a missing frame. That also keeps the prediction for the next frame from getting too loud.
     *
     * @return How loud the frame is at its end, compared to its start, if there is no background noise.
     */
    float fade(int samples) {
        this.uncertain = true;
        int steps = samples / Bands.SHORT_BLOCK;
        for (int channel = 0; channel < 2; channel++) {
            float[] energies = this.energies[channel];
            float[] background = this.backgroundEnergies[channel];
            for (int band = 0; band < Bands.COUNT; band++) {
                background[band] -= steps * BACKGROUND_FADE;
                energies[band] = Math.max(energies[band] - (steps * FADE), Math.min(energies[band], background[band]));
            }
        }
        return (float) Math.pow(2.0D, -steps * FADE);
    }

    /**
     * The factor for the normalized spectrum of a band (section 4.3.6).
     */
    float getAmplitude(int channel, int band) {
        // Broken frames can also have extremely low energies
        float energy = Math.max(Math.min(this.energies[channel][band] + MEANS[band], MAX_ENERGY), -MAX_ENERGY);
        // The exponent consists of an integer, a number of small steps, and a rest, for which the start of the Taylor series is exact enough
        float position = energy * POWER_STEPS;
        int steps = (int) Math.floor(position);
        double rest = (position - steps) * REST_SCALE;
        double power = POWERS[steps & (POWER_STEPS - 1)] * (1.0D + (rest * (1.0D + (rest * (0.5D + (rest * (1.0D / 6.0D)))))));
        return (float) (power * Double.longBitsToDouble((Math.floorDiv(steps, POWER_STEPS) + 1023L) << 52));
    }

}
