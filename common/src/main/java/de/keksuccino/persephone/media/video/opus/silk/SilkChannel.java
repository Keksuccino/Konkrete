package de.keksuccino.persephone.media.video.opus.silk;

import de.keksuccino.persephone.media.video.opus.RangeDecoder;
import org.jetbrains.annotations.NotNull;

/**
 * Decodes the frames of one coded channel (sections 4.2.7.3 to 4.2.7.9): the mid or the side channel of stereo packets, or the only one of mono packets.
 */
final class SilkChannel {

    /** The largest index of a gain. */
    private static final int MAX_GAIN = 63;

    private final FrameParameters parameters = new FrameParameters();
    private final Excitation excitation = new Excitation();
    private final SignalSynthesis synthesis = new SignalSynthesis();
    private final PredictionFilter predictionFilter = new PredictionFilter();
    private final Concealment concealment = new Concealment();
    /** The LSFs of the last frame. */
    private int[] previousFrequencies = new int[LineSpectrumCodebook.MAX_ORDER];
    private int[] frequencies = new int[LineSpectrumCodebook.MAX_ORDER];
    private final int[] interpolatedFrequencies = new int[LineSpectrumCodebook.MAX_ORDER];
    private final int[] coefficients = new int[LineSpectrumCodebook.MAX_ORDER];
    private final int[] interpolatedCoefficients = new int[LineSpectrumCodebook.MAX_ORDER];
    /** The index of the last gain. */
    private int gainIndex;
    private final int[] gains = new int[SilkDecoder.MAX_SUBFRAMES];
    private final int[] excitationSamples = new int[SilkDecoder.MAX_FRAME_LENGTH];
    /** If there was no frame since the last reset. */
    private boolean first = true;
    /** The type of the last frame, and the pitch lag at its end if it was voiced. {@link #parameters} can already have the ones of a redundant frame. */
    private int lastSignalType;
    private int lag;
    /** If the last frame was missing. */
    private boolean gap;

    /**
     * Forgets all frames so far. The side channel also needs this when it comes back after frames that didn't have one. Missing frames are something else, they need {@link #conceal(Bandwidth, int)}.
     */
    void reset() {
        this.synthesis.reset();
        this.concealment.reset();
        this.gainIndex = 0;
        this.first = true;
    }

    /**
     * The samples of the last frame, starting at {@link SignalSynthesis#HISTORY}.
     */
    short @NotNull [] getSamples() {
        return this.synthesis.samples;
    }

    /**
     * Reads a frame without creating its samples. Frames that nobody needs can't be left out completely, because only reading them tells where the next values start. See {@link FrameParameters#read}
     * for the parameters.
     */
    void skip(@NotNull RangeDecoder range, @NotNull Bandwidth bandwidth, int subframes, boolean active, boolean conditional, boolean scaled) {
        this.parameters.read(range, bandwidth, subframes, active, conditional, scaled);
        this.excitation.read(range, this.parameters, subframes * bandwidth.subframeLength);
    }

    /**
     * Reads a frame and creates its samples, which {@link #getSamples()} returns after that. See {@link FrameParameters#read} for the parameters.
     */
    void decode(@NotNull RangeDecoder range, @NotNull Bandwidth bandwidth, int subframes, boolean active, boolean conditional, boolean scaled) {
        this.skip(range, bandwidth, subframes, active, conditional, scaled);
        this.createGains(subframes);
        int[] firstCoefficients = this.createCoefficients(bandwidth.lineSpectrumCodebook);
        this.excitation.create(this.parameters, this.excitationSamples, subframes * bandwidth.subframeLength);
        this.synthesis.decode(bandwidth, this.parameters, subframes, this.gains, firstCoefficients, this.coefficients, this.excitationSamples);
        if (this.parameters.signalType == FrameParameters.INACTIVE) this.concealment.learnNoise(this.synthesis.samples, SignalSynthesis.HISTORY, subframes * bandwidth.subframeLength, this.previousFrequencies);
        this.first = false;
        this.gap = false;
        this.lastSignalType = this.parameters.signalType;
        this.lag = this.parameters.lags[subframes - 1];
    }

    /**
     * Creates the samples of a missing frame. The next frame can continue right behind them, because the history of all filters goes on like in a real frame.
     *
     * @param length Any multiple of 2.5 ms, up to 20 ms.
     */
    void conceal(@NotNull Bandwidth bandwidth, int length) {
        this.synthesis.startFrame(length);
        // Everything is silent after a reset
        if (this.first) return;
        int order = bandwidth.lineSpectrumCodebook.order;
        if (!this.gap) {
            this.gap = true;
            // The limit for the next gain belongs to a frame that is missing now
            this.gainIndex = 0;
            int soundLength = (this.lastSignalType == FrameParameters.VOICED) ? this.lag : (2 * bandwidth.subframeLength);
            this.synthesis.changeGain(Concealment.GAIN, 0);
            this.synthesis.restoreResidual(0, soundLength, this.coefficients, order, this.synthesis.getInverseGain());
            this.concealment.start(this.lastSignalType, this.synthesis.residual, SignalSynthesis.HISTORY, soundLength);
        }
        int step = bandwidth.subframeLength / Concealment.STEPS_PER_SUBFRAME;
        for (int start = 0; start < length; start += step) {
            this.concealment.createFrequencies(this.previousFrequencies, this.interpolatedFrequencies, order);
            this.predictionFilter.createDamped(this.interpolatedFrequencies, order, this.interpolatedCoefficients);
            this.concealment.createExcitation(this.excitationSamples, start, step, this.predictionFilter.getInverseGain());
            this.synthesis.predictShortTerm(this.excitationSamples, start, step, this.interpolatedCoefficients, order);
        }
    }

    /**
     * Calculates the gain of every subframe (Q16) out of {@link FrameParameters#gains} (section 4.2.7.4). Every index depends on the one before: most are stored relative to it, and an absolute one
     * can't be more than 16 below it.
     */
    private void createGains(int subframes) {
        int index = this.gainIndex;
        for (int i = 0; i < subframes; i++) {
            int value = this.parameters.gains[i];
            if ((i == 0) && this.parameters.independentGain) {
                // The index is 0 after a reset and after a gap, so this limit has no effect then
                index = Math.max(value, index - 16);
            } else {
                index = Math.min(Math.max(Math.max((2 * value) - 16, index + value - 4), 0), MAX_GAIN);
            }
            int logarithm = ((0x1D1C71 * index) >> 16) + 2090;
            int power = 1 << (logarithm >> 7);
            int fraction = logarithm & 127;
            this.gains[i] = power + ((((-174 * fraction * (128 - fraction)) >> 16) + fraction) * (power >> 7));
        }
        this.gainIndex = index;
    }

    /**
     * Creates the coefficients for both halves of a frame.
     *
     * @return The ones for the first half. That's the same object as {@link #coefficients} if both halves have the same ones.
     */
    private int @NotNull [] createCoefficients(@NotNull LineSpectrumCodebook codebook) {
        int[] previous = this.previousFrequencies;
        int[] current = this.frequencies;
        codebook.decode(this.parameters.lineSpectrumIndex, this.parameters.lineSpectrumCorrections, current);
        this.predictionFilter.create(current, codebook.order, this.coefficients);
        this.previousFrequencies = current;
        this.frequencies = previous;
        int factor = this.parameters.interpolationFactor;
        if (this.first || (factor == FrameParameters.NO_INTERPOLATION)) return this.coefficients;
        // Section 4.2.7.5.5
        for (int i = 0; i < codebook.order; i++) this.interpolatedFrequencies[i] = previous[i] + ((factor * (current[i] - previous[i])) >> 2);
        this.predictionFilter.create(this.interpolatedFrequencies, codebook.order, this.interpolatedCoefficients);
        return this.interpolatedCoefficients;
    }

}
