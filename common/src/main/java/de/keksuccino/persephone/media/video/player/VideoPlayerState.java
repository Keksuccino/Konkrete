package de.keksuccino.persephone.media.video.player;

/**
 * What a {@link VideoPlayer} does right now.
 */
public enum VideoPlayerState {

    /** The video gets opened and its first picture gets decoded. Everything can be called already and gets done as soon as the video is loaded. */
    LOADING,
    /** The video is loaded and waits at its start, because it didn't get started yet or got stopped. */
    READY,
    PLAYING,
    /** The video is paused, or the position got changed while it didn't play. Also while it waits for the paused game, see {@link VideoPlayer#setPausingWithGame(boolean)}. */
    PAUSED,
    /**
     * The video should play, but has to wait for data, like after changing the position or when a web video gets downloaded too slowly. Also at the very start, until the decoder
     * is far enough to play without stuttering, while the first picture is on screen already. Goes on automatically.
     */
    BUFFERING,
    /** The video reached its end. */
    ENDED,
    /**
     * The video can't get played, or it stopped in the middle because of a problem, see {@link VideoPlayer#getErrorMessage()}. This is final: a new attempt needs a new player, and the old one still
     * has to get closed.
     */
    FAILED,
    CLOSED

}
