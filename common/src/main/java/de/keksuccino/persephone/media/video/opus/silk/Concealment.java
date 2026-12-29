package de.keksuccino.persephone.media.video.opus.silk;

import org.jetbrains.annotations.NotNull;

/**
 * Invents the spectrum and the excitation of missing frames of one channel (section 4.4). The specification leaves the method open.<br><br>
 *
 * There are two kinds of gaps. Encoders leave out frames while nobody speaks (DTX), and only send one from time to time. The background noise has to continue then, and it's known from the frames that
 * the encoder marked as inactive. After all other frames, something got lost. Their sound goes on for a moment and quickly fades out.
 */
final class Concealment {

    /** Gaps are made of steps of 2.5 ms. The sound changes a bit with every one of them. */
    static final int STEPS_PER_SUBFRAME = 2;
    /**
     * The gain of all missing frames (Q16). The rounding errors of the synthesis get multiplied with it, so with the gain of a loud frame, they would stay audible after everything else is gone.
     * It can't be much smaller, because the samples have to fit into 32 bits after dividing them by it.
     */
    static final int GAIN = 8 << 16;
    /** How much of the last sound is left after one step. */
    private static final float SOUND_DECAY = 0.95F;
    /** The same for its repeating part. It fades faster, because an exact repetition sounds like a buzzer after a while. */
    private static final float CYCLE_DECAY = 0.92F;
    /** The same for the background noise. After an inactive frame, it only starts to fade after half a second, because encoders never leave out more than 400 ms. */
    private static final float NOISE_DECAY = 0.96F;
    private static final int NOISE_STEPS = 200;
    /** How fast the known background noise follows the inactive frames. It follows faster if they are quieter, because the first ones after speech can still have the rest of it. */
    private static final float NOISE_RISE = 0.2F;
    private static final float NOISE_FALL = 0.4F;
    /** The root mean square of random numbers from -1 to 1 is 1 divided by this. */
    private static final float UNIFORM_NOISE_SCALE = (float) Math.sqrt(3.0D);
    private static final float ONE_Q30 = 1 << 30;
    /** The excitation (Q14) that becomes a sample of 1 with {@link #GAIN}, without the filter. */
    private static final float UNIT = (float) (1 << 14) / (GAIN >> 16);

    /** The LSFs of the background noise (Q15). They are only valid if {@link #noiseKnown} is set. */
    private final float[] noiseFrequencies = new float[LineSpectrumCodebook.MAX_ORDER];
    /** The root mean square of the samples of the background noise. */
    private float noiseLevel;
    private boolean noiseKnown;
    /** The end of the last excitation (Q14). It's exactly one cycle of a voiced sound. */
    private final float[] sound = new float[SignalSynthesis.HISTORY];
    private int soundLength;
    private int soundPosition;
    /** The root mean square of {@link #sound}. */
    private float soundLevel;
    /** How much weaker the excitation has to be than the samples, for the filter of the last frame. */
    private float soundFilterScale;
    /** What is left of the last sound, of its repeating part, and of the background noise, from 1 to 0. */
    private float soundShare;
    private float cycleShare;
    private float noiseShare;
    /** Steps in the current gap. */
    private int steps;
    /** After this many steps, the background noise starts to fade. */
    private int noiseSteps;
    private int seed;

    void reset() {
        this.noiseKnown = false;
        this.noiseLevel = 0.0F;
        this.seed = 0;
    }

    /**
     * Has to be called for every inactive frame.
     *
     * @param frequencies The LSFs of the frame.
     */
    void learnNoise(short @NotNull [] samples, int start, int length, int @NotNull [] frequencies) {
        long energy = 0L;
        for (int i = start; i < (start + length); i++) energy += samples[i] * samples[i];
        float level = (float) Math.sqrt((double) energy / length);
        float speed = !this.noiseKnown ? 1.0F : (level > this.noiseLevel) ? NOISE_RISE : NOISE_FALL;
        this.noiseKnown = true;
        this.noiseLevel += (level - this.noiseLevel) * speed;
        for (int i = 0; i < this.noiseFrequencies.length; i++) this.noiseFrequencies[i] += (frequencies[i] - this.noiseFrequencies[i]) * speed;
    }

    /**
     * Starts a gap.
     *
     * @param signalType The type of the last frame.
     * @param residual The input that the short-term prediction needs for the last samples (Q15).
     * @param end Where they end.
     * @param length How many of them matter. For voiced sounds, that's exactly one cycle.
     */
    void start(int signalType, int @NotNull [] residual, int end, int length) {
        float energy = 0.0F;
        for (int i = 0; i < length; i++) {
            float value = residual[end - length + i] * 0.5F;
            this.sound[i] = value;
            energy += value * value;
        }
        this.soundLength = length;
        this.soundPosition = 0;
        this.soundLevel = (float) Math.sqrt(energy / length);
        this.soundShare = 1.0F;
        this.cycleShare = (signalType == FrameParameters.VOICED) ? 1.0F : 0.0F;
        this.noiseShare = 1.0F;
        this.steps = 0;
        this.noiseSteps = (signalType == FrameParameters.INACTIVE) ? NOISE_STEPS : 0;
    }

    /**
     * Calculates the LSFs for the next step.
     *
     * @param last The ones of the last frame.
     */
    void createFrequencies(int @NotNull [] last, int @NotNull [] output, int order) {
        for (int i = 0; i < order; i++) output[i] = this.noiseKnown ? (int) (this.noiseFrequencies[i] + ((last[i] - this.noiseFrequencies[i]) * this.soundShare)) : last[i];
    }

    /**
     * Creates the excitation of the next step (Q14).
     *
     * @param inversePredictionGain See {@link PredictionFilter#getInverseGain()}.
     */
    void createExcitation(int @NotNull [] output, int offset, int length, int inversePredictionGain) {
        // An excitation of random numbers with this level gives samples with a level of 1
        float filterScale = (float) Math.sqrt(inversePredictionGain / ONE_Q30);
        // The first step still has the filter of the last frame
        if (this.steps == 0) this.soundFilterScale = filterScale;
        this.soundShare *= SOUND_DECAY;
        this.cycleShare *= CYCLE_DECAY;
        if (++this.steps > this.noiseSteps) this.noiseShare *= NOISE_DECAY;
        // Random numbers fill up what the repeating part doesn't have, and the background noise fills up what the sound doesn't have. The energies get added, because these signals are independent.
        // The filter of the background noise can amplify more than the one of the sound, which must not get louder.
        float soundScale = Math.min(filterScale / this.soundFilterScale, 1.0F);
        float soundLevel = this.soundLevel * soundScale;
        float noiseLevel = this.noiseLevel * filterScale * UNIT;
        float energy = (soundLevel * soundLevel * square(this.soundShare, this.cycleShare)) + (noiseLevel * noiseLevel * square(this.noiseShare, this.soundShare));
        float randomScale = ((float) Math.sqrt(energy) * UNIFORM_NOISE_SCALE) / -(float) Integer.MIN_VALUE;
        float cycleScale = this.cycleShare * soundScale;
        for (int i = offset; i < (offset + length); i++) {
            this.seed = Excitation.nextRandom(this.seed);
            output[i] = (int) ((this.seed * randomScale) + (this.sound[this.soundPosition] * cycleScale));
            if (++this.soundPosition == this.soundLength) this.soundPosition = 0;
        }
    }

    private static float square(float share, float smallerShare) {
        return (share * share) - (smallerShare * smallerShare);
    }

}
