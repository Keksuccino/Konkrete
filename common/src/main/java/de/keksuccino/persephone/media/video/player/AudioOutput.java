package de.keksuccino.persephone.media.video.player;

import org.jetbrains.annotations.NotNull;

/**
 * Plays 16-bit samples that get queued in small buffers. Only one thread at a time uses it. Normally, that's the audio thread, but {@link #release()} also gets called by the thread that destroys the
 * OpenAL context, see {@link AudioThread#releaseOutputs()}.
 */
interface AudioOutput {

    /**
     * Has to get called before every use of the other methods, because the audio device can go away and come back at any time.
     */
    @NotNull
    Status prepare(int sampleRate, int channels);

    /**
     * How many samples per channel one buffer should have.
     */
    int getBufferFrames();

    /**
     * How many more buffers fit into the queue.
     */
    int getFreeBuffers();

    /**
     * Adds one buffer to the end of the queue. Only gets called while {@link #getFreeBuffers()} isn't 0.
     *
     * @param samples Interleaved if there are two channels: left, right, left, right. They have to get copied, because the caller uses the same array again for the next buffer.
     * @param frames Number of samples per channel, not more than {@link #getBufferFrames()}. The array can be longer, but the rest of it doesn't belong to this buffer.
     */
    void queue(short @NotNull [] samples, int frames);

    /**
     * Starts or resumes playing. Also starts again after the output ran out of samples. Does nothing while it plays.
     */
    void play();

    void pause();

    /**
     * Stops and throws all queued samples away.
     */
    void flush();

    /**
     * How many samples per channel of the ones that got queued since the last flush can be heard until now. Moves in steps.
     */
    long getPlayedFrames();

    /**
     * Like {@link #getPlayedFrames()}, but also counts samples that the audio device already has, so it's too late to change them. That can be a lot earlier than when they can be heard, for example with wireless
     * headphones.
     */
    long getMixedFrames();

    /**
     * If everything that got queued got played, so the output stopped.
     */
    boolean isDry();

    /**
     * Applies the current volume. Gets called all the time while something plays.
     */
    void updateVolume();

    /**
     * Also changes the pitch.
     */
    void setSpeed(float speed);

    /**
     * Frees everything. The output can get prepared again afterwards.
     */
    void release();

    enum Status {

        /** Everything that got queued before is still there. */
        READY,
        /** The output works, but it's a new one, so it doesn't have the samples that got queued before. */
        RECREATED,
        /** There is no working audio device at the moment. */
        UNAVAILABLE

    }

}
