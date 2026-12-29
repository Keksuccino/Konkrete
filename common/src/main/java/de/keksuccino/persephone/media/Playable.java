package de.keksuccino.persephone.media;

/**
 * Something that plays over time, like a GIF or a video.
 */
public interface Playable {

    /**
     * Starts playing or continues after a pause. Starts again from the beginning if it already played until the end.
     * So don't call this in every frame, because something that should only play once would never end then.
     */
    void play();

    /**
     * If it plays, or will do so as soon as it's loaded. False while it's paused or stopped, and when it's over.
     */
    boolean isPlaying();

    /**
     * Stops at the current position. {@link #play()} continues from there.
     */
    void pause();

    /**
     * If it waits at its current position until {@link #play()} gets called. False after {@link #stop()}.
     */
    boolean isPaused();

    /**
     * Stops and goes back to the start.
     */
    void stop();

    /**
     * How many times it played until the end since the last {@link #stop()}. Every loop counts. Some implementations also
     * start at 0 again when {@link #play()} starts something again that was over.
     */
    int getCompletedPlayCycles();

}
