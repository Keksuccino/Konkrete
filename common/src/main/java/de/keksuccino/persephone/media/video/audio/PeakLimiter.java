package de.keksuccino.persephone.media.video.audio;

import org.jetbrains.annotations.NotNull;
import java.util.Arrays;

/**
 * Keeps mixed sound within the range of 16-bit samples. Channels that get added can become too loud together, and cutting off the peaks would crackle. So this makes the sound quieter around
 * such peaks, and only there: everything else stays exactly like it is.<br><br>
 *
 * How quiet it has to be gets calculated for segments of a millisecond. At the borders between them the gain fits to both segments, and it changes evenly in between, so there are no jumps. It already
 * goes down in the milliseconds before a peak, stays there for a moment, and goes up slowly afterwards. All of that is short enough that the loud sound hides it. All channels get the same gain,
 * otherwise the sound would move to the side.<br><br>
 *
 * The limiter doesn't delay the sound, so it only sees peaks in the current packet. If a packet starts with a peak that is louder than everything before, the gain has only the first millisecond to go
 * down, and what is too loud until then gets cut off by {@link PcmSamples#toSample(float)}.
 */
final class PeakLimiter {

    private static final float MAX_LEVEL = Short.MAX_VALUE;
    private static final int SEGMENTS_PER_SECOND = 1000;
    /** How much the gain can go down in a segment before a peak. Peaks that are twice as loud as allowed need 5 milliseconds for that. */
    private static final float ATTACK_STEP = 0.1F;
    /**
     * For how many segments a peak keeps the gain low. Bass has a peak in every half of its wave, which is 25 ms for the lowest audible tone. If the gain changed in between, it would change the shape of
     * the wave, and that's audible as distortion.
     */
    private static final int HOLD_SEGMENTS = 25;
    /** How much the gain goes up in a segment. After a peak that is twice as loud as allowed, it takes a quarter of a second. */
    private static final float RELEASE_STEP = 0.002F;
    /** All channels of 7.1 sound together can't need less. Broken files can have infinite values, and the gain would need forever to come back from 0. */
    private static final float MIN_GAIN = 0.1F;

    private final int maxSegmentLength;
    /** The gain at the borders of all segments of a block, including its start and its end. */
    private float[] gains = new float[0];
    /** The gain at the end of the last block. */
    private float gain = 1.0F;
    /** The largest gains that the last segments allow, as a ring. While {@link #gain} is 1, all of them are 1 too. */
    private final float[] recentLimits = new float[HOLD_SEGMENTS];
    /** Where the oldest one is, which gets replaced next. */
    private int oldestLimit;

    PeakLimiter(int sampleRate) {
        this.maxSegmentLength = Math.max(1, sampleRate / SEGMENTS_PER_SECOND);
        this.reset();
    }

    void reset() {
        this.gain = 1.0F;
        Arrays.fill(this.recentLimits, 1.0F);
    }

    /**
     * Makes the next block of samples quieter where it's necessary.
     *
     * @param channels The samples start at index 0. They have the range of 16-bit samples, but can be larger.
     * @param frames Number of samples per channel.
     */
    void process(float @NotNull [] @NotNull [] channels, int frames) {
        if ((frames == 0) || ((this.gain == 1.0F) && (getPeak(channels, 0, frames) <= MAX_LEVEL))) return;
        // The last segment is a bit shorter if they don't fit exactly
        int segments = ceilDivide(frames, this.maxSegmentLength);
        int segmentLength = ceilDivide(frames, segments);
        if (this.gains.length <= segments) this.gains = new float[segments + 1];
        this.calculateGains(channels, frames, segments, segmentLength);
        for (int segment = 0; segment < segments; segment++) {
            float from = this.gains[segment];
            float to = this.gains[segment + 1];
            if ((from == 1.0F) && (to == 1.0F)) continue;
            int start = segment * segmentLength;
            int length = Math.min(segmentLength, frames - start);
            for (float[] channel : channels) applyGain(channel, start, length, from, (to - from) / length);
        }
        this.gain = this.gains[segments];
    }

    private static int ceilDivide(int value, int divisor) {
        return ((value + divisor) - 1) / divisor;
    }

    /**
     * Calculates the gain at every border between two segments. It changes in a straight line until the next border. So if it's low enough for a segment at both of its ends, it is everywhere in between.
     */
    private void calculateGains(float @NotNull [] @NotNull [] channels, int frames, int segments, int segmentLength) {
        float[] gains = this.gains;
        // The start belongs to the last block, which was already played
        gains[0] = this.gain;
        // At the end of every segment: what the segment allows, and the ones before it that still count
        for (int segment = 0; segment < segments; segment++) {
            int start = segment * segmentLength;
            float peak = getPeak(channels, start, Math.min(start + segmentLength, frames));
            this.recentLimits[this.oldestLimit] = (peak > MAX_LEVEL) ? Math.max(MIN_GAIN, MAX_LEVEL / peak) : 1.0F;
            this.oldestLimit = (this.oldestLimit + 1) % HOLD_SEGMENTS;
            float allowed = 1.0F;
            for (float limit : this.recentLimits) allowed = Math.min(allowed, limit);
            gains[segment + 1] = allowed;
        }
        // What the segment behind the border allows. Everything else in the next value also counts at this border
        for (int i = 1; i < segments; i++) gains[i] = Math.min(gains[i], gains[i + 1]);
        for (int i = segments - 1; i > 0; i--) gains[i] = Math.min(gains[i], gains[i + 1] + ATTACK_STEP);
        for (int i = 1; i <= segments; i++) gains[i] = Math.min(gains[i], gains[i - 1] + RELEASE_STEP);
    }

    /**
     * Returns the largest absolute value. If there are NaN values, the result is NaN too, which compares like silence.
     */
    private static float getPeak(float @NotNull [] @NotNull [] channels, int start, int end) {
        float peak = 0.0F;
        for (float[] channel : channels) {
            for (int i = start; i < end; i++) peak = Math.max(peak, Math.abs(channel[i]));
        }
        return peak;
    }

    private static void applyGain(float @NotNull [] samples, int start, int length, float gain, float step) {
        for (int i = 0; i < length; i++) samples[start + i] *= gain + (step * i);
    }

}
