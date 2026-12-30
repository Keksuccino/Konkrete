package de.keksuccino.persephone.media.video.player;

import org.jetbrains.annotations.NotNull;
import java.util.Arrays;

/**
 * A ring buffer for decoded audio that knows at which time every sample has to get played. One frame has one sample for every channel. Times are microseconds.<br>
 * The last frames that got read stay in the buffer for a while, so it's possible to go back to them.<br>
 * Not thread-safe.
 */
final class PcmBuffer {

    private final int sampleRate;
    private final int channels;
    /** How many frames can wait for getting read. */
    private final int capacity;
    /** How many frames stay in the buffer after they got read. */
    private final int history;
    /** The size of the ring. */
    private final int ringSize;
    private final short[] samples;
    /** Time of frame number 0. */
    private long startTime;
    /** Number of the next frame that gets read. */
    private long readFrame;
    /** Number of the next frame that gets written. */
    private long writeFrame;

    PcmBuffer(int sampleRate, int channels, int capacity, int history) {
        this.sampleRate = sampleRate;
        this.channels = channels;
        this.capacity = capacity;
        this.history = history;
        this.ringSize = capacity + history;
        this.samples = new short[this.ringSize * channels];
    }

    /**
     * Empties the buffer. The next written frame gets played at the given time.
     */
    void reset(long startTime) {
        this.startTime = startTime;
        this.readFrame = 0L;
        this.writeFrame = 0L;
    }

    int getSampleRate() {
        return this.sampleRate;
    }

    int getChannels() {
        return this.channels;
    }

    int getSize() {
        return (int) (this.writeFrame - this.readFrame);
    }

    int getFree() {
        // After going back, there are more frames than normal, and the ones before them still have to stay
        long kept = this.writeFrame - Math.max(0L, this.readFrame - this.history);
        return (int) Math.max(0L, Math.min(this.capacity - this.getSize(), this.ringSize - kept));
    }

    /**
     * Number of the frame that gets played at the time. Frames before the start of the buffer are negative.
     */
    long getFrame(long time) {
        return this.getFrameCount(time - this.startTime);
    }

    long getFrameCount(long duration) {
        return Math.round(duration * (double) this.sampleRate / 1_000_000.0D);
    }

    long getTime(long frame) {
        return this.startTime + Math.round(frame * 1_000_000.0D / this.sampleRate);
    }

    long getReadFrame() {
        return this.readFrame;
    }

    long getWriteFrame() {
        return this.writeFrame;
    }

    long getEndTime() {
        return this.getTime(this.writeFrame);
    }

    /**
     * Writes as many frames as there is space for.
     *
     * @return How many frames got written.
     */
    int write(short @NotNull [] source, int sourceFrame, int frames) {
        int count = Math.min(frames, this.getFree());
        int start = (int) (this.writeFrame % this.ringSize);
        int first = Math.min(count, this.ringSize - start);
        System.arraycopy(source, sourceFrame * this.channels, this.samples, start * this.channels, first * this.channels);
        System.arraycopy(source, (sourceFrame + first) * this.channels, this.samples, 0, (count - first) * this.channels);
        this.writeFrame += count;
        return count;
    }

    int writeSilence(long frames) {
        int count = (int) Math.min(frames, this.getFree());
        int start = (int) (this.writeFrame % this.ringSize);
        int first = Math.min(count, this.ringSize - start);
        Arrays.fill(this.samples, start * this.channels, (start + first) * this.channels, (short) 0);
        Arrays.fill(this.samples, 0, (count - first) * this.channels, (short) 0);
        this.writeFrame += count;
        return count;
    }

    /**
     * @return How many frames got read.
     */
    int read(short @NotNull [] target, int targetFrame, int frames) {
        int count = Math.min(frames, this.getSize());
        int start = (int) (this.readFrame % this.ringSize);
        int first = Math.min(count, this.ringSize - start);
        System.arraycopy(this.samples, start * this.channels, target, targetFrame * this.channels, first * this.channels);
        System.arraycopy(this.samples, 0, target, (targetFrame + first) * this.channels, (count - first) * this.channels);
        this.readFrame += count;
        return count;
    }

    /**
     * Throws all frames away that should get played before the time.
     */
    void skipTo(long time) {
        this.readFrame = Math.max(this.readFrame, Math.min(this.writeFrame, this.getFrame(time)));
    }

    /**
     * If this frame is still in the buffer, so it can get read again.
     */
    boolean canGoBackTo(long frame) {
        return (frame >= Math.max(0L, this.writeFrame - this.ringSize)) && (frame <= this.readFrame);
    }

    /**
     * Makes this frame the next one that gets read. Only allowed if {@link #canGoBackTo(long)} is true for it.
     */
    void goBackTo(long frame) {
        if (!this.canGoBackTo(frame)) throw new IllegalArgumentException("Frame " + frame + " isn't in the buffer anymore");
        this.readFrame = frame;
    }

    /**
     * Throws all frames away that should get played at the time or later, as long as they didn't get read yet.
     */
    void cutAt(long time) {
        this.writeFrame = Math.min(this.writeFrame, Math.max(this.readFrame, this.getFrame(time)));
    }

}
