package de.keksuccino.persephone.media.video.ac3;

import org.jetbrains.annotations.NotNull;
import java.util.Arrays;

/**
 * Transient pre-noise processing (section E.2.7 of the specification), which only E-AC-3 has. A transient is a sudden loud sound, like a drum. With low bitrates, its block is noisy, and the part of
 * the block in front of the sound is quiet, so the noise is easy to hear there. The encoder tells where that happens, and the decoder replaces this part with a copy of the sound from a bit
 * earlier.<br><br>
 *
 * A frame often has a transient that only comes in the next one. That needs no delay: the replaced part never starts in front of the frame that tells it, and the copies always come from sound that is
 * already finished.
 */
final class TransientRepair {

    private static final int BLOCK = BlockSynthesis.BLOCK_SAMPLES;
    /** How many samples the change to the copy takes (TC1). */
    private static final int FADE_IN = 256;
    /** The same for the change back to the original (TC2). */
    private static final int FADE_OUT = 128;
    /** The share of the copy during the change to it. The change back is twice as fast, so it only uses every second value. */
    private static final float[] FADE = createFade();
    /** The copies can come from that many samples earlier. */
    private static final int MAX_DISTANCE = (3 * BLOCK) - 1;

    /** The original samples of every channel: the ones before the frame, and the frame itself if something gets replaced in it. */
    private final float[][] originals = new float[ChannelMode.MAX_CHANNELS][MAX_DISTANCE + (FrameReader.MAX_BLOCKS * BLOCK)];
    /** The last part that has to get replaced in every channel, as number of samples from the start of the frame. There is nothing to do if the end isn't above 0. */
    private final int[] starts = new int[ChannelMode.MAX_CHANNELS];
    private final int[] ends = new int[ChannelMode.MAX_CHANNELS];
    /** From how many samples earlier the copies for it come. */
    private final int[] distances = new int[ChannelMode.MAX_CHANNELS];

    /**
     * The specification leaves the curve to the decoder. This is half of a Hann window, which Apple's decoder also uses.
     */
    private static float @NotNull [] createFade() {
        float[] fade = new float[FADE_IN];
        for (int i = 0; i < FADE_IN; i++) fade[i] = (float) (0.5D - (0.5D * Math.cos((Math.PI * (i + 1)) / (FADE_IN + 1))));
        return fade;
    }

    /**
     * Forgets the last frames. Has to be called before the frames continue at another position.
     */
    void reset() {
        Arrays.fill(this.ends, 0);
    }

    /**
     * Repairs the finished samples of a frame.
     *
     * @param samples The samples of every channel.
     * @param channels Number of channels without the one for low frequencies.
     * @param count Number of samples per channel.
     * @param settings Tells the transients of the frame.
     */
    void process(float @NotNull [] @NotNull [] samples, int channels, int count, @NotNull FrameSettings settings) {
        for (int channel = 0; channel < channels; channel++) {
            float[] originals = this.originals[channel];
            boolean exists = settings.transients[channel] != FrameSettings.NO_TRANSIENT;
            if (!exists && (this.ends[channel] <= 0) && (count >= MAX_DISTANCE)) {
                // The normal case. Only the end of the frame is important for the next one
                System.arraycopy(samples[channel], count - MAX_DISTANCE, originals, 0, MAX_DISTANCE);
                continue;
            }
            System.arraycopy(samples[channel], 0, originals, MAX_DISTANCE, count);
            this.replace(channel, samples[channel], count);
            // Normally, only frames with less than 6 blocks can tell the next transient before the last part is over. It gets left out then, which is hard to hear
            if (exists && (this.ends[channel] <= count)) {
                this.start(channel, settings.transients[channel], settings.transientLengths[channel]);
                this.replace(channel, samples[channel], count);
            }
            if (this.ends[channel] > 0) {
                this.starts[channel] -= count;
                this.ends[channel] -= count;
            }
            System.arraycopy(originals, count, originals, 0, MAX_DISTANCE);
        }
    }

    /**
     * Calculates which part has to get replaced for a new transient.
     */
    private void start(int channel, int position, int length) {
        // The specification counts from the first decoded sample of the frame. But in real files, the sudden sounds always come one block later, because encoders count from their first new sample, and
        // every block overlaps with the one after it. Apple's decoder uses the same position
        int end = position + BLOCK;
        // The noise starts together with the block in front of the one with the transient
        int noise = BLOCK + (position % BLOCK);
        int start = end - (noise + length + FADE_IN);
        int distance = (FADE_IN + noise) - length;
        this.ends[channel] = 0;
        // Encoders tell transients so early that the copy never has to come from a frame before this one. Apple's decoder also ignores all others
        if (distance > start) return;
        this.starts[channel] = start;
        this.ends[channel] = end;
        this.distances[channel] = distance;
    }

    /**
     * Replaces everything that belongs to the current frame.
     */
    private void replace(int channel, float @NotNull [] samples, int count) {
        float[] originals = this.originals[channel];
        int start = this.starts[channel];
        int fadeOut = this.ends[channel] - FADE_OUT;
        int source = MAX_DISTANCE - this.distances[channel];
        for (int i = Math.max(0, start); i < Math.min(count, this.ends[channel]); i++) {
            float share = 1.0F;
            if ((i - start) < FADE_IN) {
                share = FADE[i - start];
            } else if (i >= fadeOut) {
                share = 1.0F - FADE[2 * (i - fadeOut)];
            }
            samples[i] += (originals[source + i] - samples[i]) * share;
        }
    }

}
