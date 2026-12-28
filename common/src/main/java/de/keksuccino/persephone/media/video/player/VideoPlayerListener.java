package de.keksuccino.persephone.media.video.player;

import org.jetbrains.annotations.NotNull;

/**
 * Gets told what a {@link VideoPlayer} does. All methods get called in the main thread at the start of a frame, in the order in which everything happened. Nothing gets called anymore
 * once the game started to close.
 */
public interface VideoPlayerListener {

    default void onStateChanged(@NotNull VideoPlayer player, @NotNull VideoPlayerState oldState, @NotNull VideoPlayerState newState) {
    }

    /**
     * The video reached its end and goes on at its start, because looping is enabled.
     *
     * @param completedPlayCycles How many times the video got played completely since it got stopped the last time.
     */
    default void onLooped(@NotNull VideoPlayer player, int completedPlayCycles) {
    }

    /**
     * The video reached its end and stopped.
     */
    default void onEnded(@NotNull VideoPlayer player) {
    }

    /**
     * The video can't get played. {@link VideoPlayer#getErrorMessage()} has the reason for the user.
     */
    default void onFailed(@NotNull VideoPlayer player, @NotNull Exception error) {
    }

}
