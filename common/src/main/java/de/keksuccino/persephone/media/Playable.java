package de.keksuccino.persephone.media;

/**
 * Something that plays over time, like a GIF or a video.
 */
public interface Playable {

    /**
     * Starts playing or continues after a pause. Starts again from the beginning if it already played until the end.
     */
    void play();

    boolean isPlaying();

    /**
     * Stops at the current position. {@link #play()} continues from there.
     */
    void pause();

    boolean isPaused();

    /**
     * Stops and goes back to the start.
     */
    void stop();

    /**
     * How many times it played until the end since it got stopped the last time. Every loop counts.
     */
    int getCompletedPlayCycles();

}
