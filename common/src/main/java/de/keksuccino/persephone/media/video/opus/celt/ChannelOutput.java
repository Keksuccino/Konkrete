package de.keksuccino.persephone.media.video.opus.celt;

import de.keksuccino.persephone.media.video.audio.InverseMdct;
import org.jetbrains.annotations.NotNull;
import java.util.Arrays;

/**
 * Turns the results of the inverse MDCT into the samples of one output channel: overlaps the blocks (RFC 6716, section 4.3.7), applies the post-filter and the de-emphasis (section 4.3.7.2). It keeps
 * the samples of the last frames, which the post-filter and the concealment need. The de-emphasis undoes a filter of the encoder, which made high frequencies louder than low ones.<br><br>
 *
 * Every frame needs these steps in this order. A wrong order gives wrong sound, but no exception:
 * <ol>
 *     <li>{@link #startFrame(int)}</li>
 *     <li>Writing the results of the inverse MDCT to {@link #signal}</li>
 *     <li>{@link #overlap(int)} for every block</li>
 *     <li>{@link PostFilter#apply(float[], int, int, int, float, int)}</li>
 *     <li>{@link #finishFrame(int, float[], int)}</li>
 * </ol>
 *
 * Blocks only overlap by 120 samples, so the window is 1 in the middle of longer ones and 0 at both ends. The first and the last 60 different samples of a block (see {@link InverseMdct}) are the ones
 * that get mirrored and overlap with the blocks before and after it. So a block with N samples starts 60 samples after the start of its part of the signal, and ends 60 samples behind the end of it.
 */
final class ChannelOutput {

    /** The rising part of the window. The falling part is the same backwards. */
    static final float[] WINDOW = InverseMdct.createSlope(Bands.SHORT_BLOCK);
    /** The part of a block that gets mirrored. */
    static final int HALF_OVERLAP = Bands.SHORT_BLOCK / 2;
    /** How many of the last samples are always there. The concealment compares two parts of them that are up to {@link PostFilter#MAX_DISTANCE} samples long. */
    static final int HISTORY = 2 * PostFilter.MAX_DISTANCE;
    private static final float DE_EMPHASIS = 0.8500061035F;
    private static final float DE_EMPHASIS_2 = DE_EMPHASIS * DE_EMPHASIS;
    private static final float DE_EMPHASIS_3 = DE_EMPHASIS_2 * DE_EMPHASIS;
    private static final float DE_EMPHASIS_4 = DE_EMPHASIS_2 * DE_EMPHASIS_2;
    /** Keeps the filter away from extremely small numbers in silence, which are slow on many CPUs. */
    private static final float MIN_LEVEL = 1.0e-30F;

    /** The samples before the de-emphasis. */
    final float[] signal = new float[HISTORY + (4 * Bands.MAX_FRAME) + HALF_OVERLAP];
    /** Start of the current frame. The mirrored part of the last block is right there. */
    int position = HISTORY;
    final PostFilter postFilter = new PostFilter();
    private float lastSample;

    void reset() {
        Arrays.fill(this.signal, 0.0F);
        this.position = HISTORY;
        this.postFilter.reset();
        this.lastSample = 0.0F;
    }

    /**
     * Makes space for a frame. This can change {@link #position}, so only read it after this. The first block of the frame has to be written to {@link #signal} at {@code position + HALF_OVERLAP}, and
     * all others right behind it.
     */
    void startFrame(int samples) {
        if ((this.position + samples + HALF_OVERLAP) <= this.signal.length) return;
        System.arraycopy(this.signal, this.position - HISTORY, this.signal, 0, HISTORY + HALF_OVERLAP);
        this.position = HISTORY;
    }

    /**
     * Overlaps a block with the one before it.
     *
     * @param start Start of the block, relative to the frame.
     */
    void overlap(int start) {
        float[] signal = this.signal;
        int left = this.position + start;
        int right = left + WINDOW.length - 1;
        for (int i = 0; i < HALF_OVERLAP; i++) {
            float falling = signal[left];
            float rising = signal[right];
            float low = WINDOW[i];
            float high = WINDOW[WINDOW.length - 1 - i];
            signal[left++] = (falling * high) - (rising * low);
            signal[right--] = (falling * low) + (rising * high);
        }
    }

    /**
     * Writes the finished samples of the frame, and goes on to the next one.
     */
    void finishFrame(int samples, float @NotNull [] output, int outputStart) {
        float[] signal = this.signal;
        int start = this.position;
        float last = this.lastSample;
        // Every sample needs the one before it. Calculating 4 of them from the same one avoids most of the waiting for the last result.
        for (int i = 0; i < samples; i += 4) {
            float sum0 = signal[start + i] + MIN_LEVEL;
            float sum1 = signal[start + i + 1] + (DE_EMPHASIS * sum0);
            float sum2 = signal[start + i + 2] + (DE_EMPHASIS * sum1);
            float sum3 = signal[start + i + 3] + (DE_EMPHASIS * sum2);
            output[outputStart + i] = sum0 + (DE_EMPHASIS * last);
            output[outputStart + i + 1] = sum1 + (DE_EMPHASIS_2 * last);
            output[outputStart + i + 2] = sum2 + (DE_EMPHASIS_3 * last);
            last = sum3 + (DE_EMPHASIS_4 * last);
            output[outputStart + i + 3] = last;
        }
        this.lastSample = last;
        this.position = start + samples;
    }

}
