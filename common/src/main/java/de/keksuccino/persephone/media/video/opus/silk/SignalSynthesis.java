package de.keksuccino.persephone.media.video.opus.silk;

import org.jetbrains.annotations.NotNull;
import java.util.Arrays;

/**
 * Makes the samples of one channel out of its excitation (section 4.2.7.9). For voiced frames, the long-term prediction adds the repeating parts of the signal, and then the short-term prediction gives
 * it the right spectrum.<br><br>
 *
 * The specification describes this with real numbers. This class uses integers with fixed fractional bits and rounds the same way as encoders do, so the errors of the predictions don't add up. Sums
 * are allowed to overflow, which only happens with broken frames.
 */
final class SignalSynthesis {

    /** Samples before a frame that are still available, enough for the largest pitch lag and both filters. */
    static final int HISTORY = 320;
    private static final int MAX_ORDER = LineSpectrumCodebook.MAX_ORDER;
    /** The long-term prediction filter reaches this far to both sides of the lag. */
    private static final int LTP_REACH = 2;
    private static final int ONE_Q16 = 1 << 16;

    /** The finished samples: {@link #HISTORY} old ones and then the ones of the last frame. */
    final short[] samples = new short[HISTORY + SilkDecoder.MAX_FRAME_LENGTH];
    /** The samples before they get multiplied with the gain and clamped (Q14): {@link #MAX_ORDER} old ones and then the ones of the last frame. The old ones are always for the last gain. */
    private final int[] unscaled = new int[MAX_ORDER + SilkDecoder.MAX_FRAME_LENGTH];
    /** The input of the short-term prediction (Q15), at the same places as {@link #samples}. Only filled as far as something needs it. */
    final int[] residual = new int[HISTORY + SilkDecoder.MAX_FRAME_LENGTH];
    /** Samples in the last frame. */
    private int length;
    /** The gain of the last subframe (Q16). */
    private int gain = ONE_Q16;

    void reset() {
        Arrays.fill(this.samples, (short) 0);
        Arrays.fill(this.unscaled, 0);
        this.length = 0;
        this.gain = ONE_Q16;
    }

    /**
     * Makes space for a new frame behind the history.
     */
    void startFrame(int length) {
        System.arraycopy(this.samples, this.length, this.samples, 0, HISTORY);
        System.arraycopy(this.unscaled, this.length, this.unscaled, 0, MAX_ORDER);
        this.length = length;
    }

    /**
     * Decodes a frame to {@link #samples}.
     *
     * @param gains The gain of every subframe (Q16).
     * @param firstCoefficients The coefficients of the short-term prediction filter for the first two subframes (Q12). It's the same object as the second one if the frame has only one filter.
     * @param excitation The excitation (Q14), which gets overwritten.
     */
    void decode(@NotNull Bandwidth bandwidth, @NotNull FrameParameters parameters, int subframes, int @NotNull [] gains, int @NotNull [] firstCoefficients, int @NotNull [] coefficients, int @NotNull [] excitation) {
        int subframeLength = bandwidth.subframeLength;
        int order = bandwidth.lineSpectrumCodebook.order;
        this.startFrame(subframes * subframeLength);
        for (int subframe = 0; subframe < subframes; subframe++) {
            int start = subframe * subframeLength;
            int[] filter = (subframe < 2) ? firstCoefficients : coefficients;
            int gainChange = this.changeGain(gains[subframe], start);
            if (parameters.signalType == FrameParameters.VOICED) {
                int lag = parameters.lags[subframe];
                if (subframe == 0) {
                    this.restoreResidual(start, lag, filter, order, FixedPoint.multiplyQ16(this.getInverseGain(), parameters.historyScale) << 2);
                } else if ((subframe == 2) && (firstCoefficients != coefficients)) {
                    this.restoreResidual(start, lag, filter, order, this.getInverseGain());
                } else if (gainChange != ONE_Q16) {
                    int end = HISTORY + start;
                    for (int i = end - lag - LTP_REACH; i < end; i++) this.residual[i] = FixedPoint.multiplyQ16(this.residual[i], gainChange);
                }
                this.predictLongTerm(excitation, start, subframeLength, lag, parameters.filters[subframe]);
            }
            this.predictShortTerm(excitation, start, subframeLength, filter, order);
        }
    }

    /**
     * Converts the history of the short-term prediction to a new gain.
     *
     * @return The old gain divided by the new one (Q16).
     */
    int changeGain(int gain, int start) {
        if (gain == this.gain) return ONE_Q16;
        int change = FixedPoint.divideQ16(this.gain, gain);
        this.gain = gain;
        for (int i = start; i < (start + MAX_ORDER); i++) this.unscaled[i] = FixedPoint.multiplyQ16(this.unscaled[i], change);
        return change;
    }

    /**
     * The inverse of the last gain (Q31).
     */
    int getInverseGain() {
        return FixedPoint.inverse(this.gain, 47);
    }

    /**
     * Calculates the input that the current short-term prediction filter would have needed for the samples before a subframe (section 4.2.7.9.1). The filter can be a different one than the one that
     * these samples were made with.
     *
     * @param start Where the subframe starts in the frame.
     * @param lag How many samples are needed. There are two more, because the long-term prediction filter needs them.
     * @param scale Factor for the result, the inverse of the gain (Q31).
     */
    void restoreResidual(int start, int lag, int @NotNull [] filter, int order, int scale) {
        short[] samples = this.samples;
        int end = HISTORY + start;
        for (int i = end - lag - LTP_REACH; i < end; i++) {
            int prediction = 0;
            for (int k = 0; k < order; k++) prediction += samples[i - 1 - k] * filter[k];
            int value = FixedPoint.clamp16(FixedPoint.roundedShift((samples[i] << 12) - prediction, 12));
            this.residual[i] = FixedPoint.multiplyQ16(scale, value);
        }
    }

    /**
     * Adds the repeating part of a voiced signal to the excitation: what the {@link #residual} had one pitch lag before, weighted with 5 factors (section 4.2.7.9.1). The result is also the new
     * {@link #residual}, so the next period can build on it.
     */
    private void predictLongTerm(int @NotNull [] excitation, int start, int length, int lag, byte @NotNull [] taps) {
        int[] residual = this.residual;
        int tap0 = taps[0] << 7;
        int tap1 = taps[1] << 7;
        int tap2 = taps[2] << 7;
        int tap3 = taps[3] << 7;
        int tap4 = taps[4] << 7;
        int position = HISTORY + start;
        for (int i = 0; i < length; i++) {
            int source = position + i - lag;
            int prediction = 2 + FixedPoint.multiplyQ16(residual[source + 2], tap0) + FixedPoint.multiplyQ16(residual[source + 1], tap1) + FixedPoint.multiplyQ16(residual[source], tap2) + FixedPoint.multiplyQ16(residual[source - 1], tap3) + FixedPoint.multiplyQ16(residual[source - 2], tap4);
            int value = excitation[start + i] + (prediction << 1);
            excitation[start + i] = value;
            residual[position + i] = value << 1;
        }
    }

    /**
     * Calculates the finished {@link #samples}: every one is the excitation plus the weighted sum of the 10 or 16 samples before it, multiplied with the gain (section 4.2.7.9.2). Call
     * {@link #changeGain(int, int)} before if the gain is another one than for the samples before, otherwise the prediction gets too loud or too quiet.
     *
     * @param start Where to start in the frame.
     * @param filter The weights (Q12). The array always needs space for 16 of them, also with an order of 10.
     * @param order How many samples count for the prediction, 10 or 16.
     */
    void predictShortTerm(int @NotNull [] excitation, int start, int length, int @NotNull [] filter, int order) {
        int[] unscaled = this.unscaled;
        short[] samples = this.samples;
        int gain = this.gain >> 6;
        boolean wide = order == MAX_ORDER;
        int tap0 = filter[0];
        int tap1 = filter[1];
        int tap2 = filter[2];
        int tap3 = filter[3];
        int tap4 = filter[4];
        int tap5 = filter[5];
        int tap6 = filter[6];
        int tap7 = filter[7];
        int tap8 = filter[8];
        int tap9 = filter[9];
        int tap10 = filter[10];
        int tap11 = filter[11];
        int tap12 = filter[12];
        int tap13 = filter[13];
        int tap14 = filter[14];
        int tap15 = filter[15];
        int last = unscaled[MAX_ORDER + start - 1];
        for (int i = start; i < (start + length); i++) {
            int position = MAX_ORDER + i;
            // This is the hottest loop of the decoder. Every sample needs the one before it, so that one gets added at the very end, and the rest can be calculated earlier.
            int prediction = (order >> 1) + FixedPoint.multiplyQ16(unscaled[position - 2], tap1) + FixedPoint.multiplyQ16(unscaled[position - 3], tap2) + FixedPoint.multiplyQ16(unscaled[position - 4], tap3) + FixedPoint.multiplyQ16(unscaled[position - 5], tap4) + FixedPoint.multiplyQ16(unscaled[position - 6], tap5) + FixedPoint.multiplyQ16(unscaled[position - 7], tap6) + FixedPoint.multiplyQ16(unscaled[position - 8], tap7) + FixedPoint.multiplyQ16(unscaled[position - 9], tap8) + FixedPoint.multiplyQ16(unscaled[position - 10], tap9);
            if (wide) prediction += FixedPoint.multiplyQ16(unscaled[position - 11], tap10) + FixedPoint.multiplyQ16(unscaled[position - 12], tap11) + FixedPoint.multiplyQ16(unscaled[position - 13], tap12) + FixedPoint.multiplyQ16(unscaled[position - 14], tap13) + FixedPoint.multiplyQ16(unscaled[position - 15], tap14) + FixedPoint.multiplyQ16(unscaled[position - 16], tap15);
            prediction += FixedPoint.multiplyQ16(last, tap0);
            last = excitation[i] + (prediction << 4);
            // Only happens with broken frames
            if ((((prediction << 4) >> 4) != prediction) || (((excitation[i] ^ last) & ((prediction << 4) ^ last)) < 0)) last = FixedPoint.clamp32((long) excitation[i] + FixedPoint.clampedShift(prediction, 4));
            unscaled[position] = last;
            samples[HISTORY + i] = (short) FixedPoint.clamp16(FixedPoint.roundedShift(FixedPoint.multiplyQ16(last, gain), 8));
        }
    }

}
