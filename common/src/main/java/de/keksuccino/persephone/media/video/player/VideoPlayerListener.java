package de.keksuccino.persephone.media.video.player;

import de.keksuccino.persephone.media.video.container.Chapter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Gets told what a {@link VideoPlayer} does, see {@link VideoPlayer#addListener(VideoPlayerListener)}. All methods get called in the main thread at the start of a frame, in the order in which
 * everything happened. Nothing gets called anymore once the game started to close.
 *
 * <p>The calls come a bit later than everything really happened, so the player can be in another state already. Use the parameters instead of asking the player. Calls can also still come after
 * {@link VideoPlayer#close()}, at least the one for the change to {@link VideoPlayerState#CLOSED}. So the methods must not depend on something that gets freed together with the player.</p>
 */
public interface VideoPlayerListener {

    /**
     * The state of the player changed. If the old state is {@link VideoPlayerState#LOADING}, the video is loaded now and its first picture is ready, except if the new state is
     * {@link VideoPlayerState#FAILED} or {@link VideoPlayerState#CLOSED}.
     */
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
     * Another chapter started, or the video went to another chapter, for example with a seek or because it loops. Also gets called once the chapters of the video are known. Chapters that only last for a
     * moment can get left out, and chapters without a gap between them only cause one call.
     *
     * @param chapter NULL if there is no chapter at the new position.
     */
    default void onChapterChanged(@NotNull VideoPlayer player, @Nullable Chapter chapter) {
    }

    /**
     * The video can't get played. This can also happen in the middle of it, for example when the download of a web video stops. {@link VideoPlayer#getErrorMessage()} has the reason for the user, and
     * the error is in the log already.<br>
     * The player can't play anymore after this, so a new attempt needs a new player. The old one still has to get closed.
     */
    default void onFailed(@NotNull VideoPlayer player, @NotNull Exception error) {
    }

}
