package de.keksuccino.persephone.rendering.texture;

import org.jetbrains.annotations.NotNull;

/**
 * Gets told when the animation of an {@link ImageTexture} starts and ends, see {@link ImageTexture.Builder#listener(ImageTextureListener)}.
 *
 * <p><b>Never wait for these events alone, because the end can also come without one:</b></p>
 * <ul>
 *     <li>Images without an animation never call the listener.</li>
 *     <li>There is no event if the texture fails or gets closed, or if the animation stops because its file changed.</li>
 *     <li>If nobody renders the texture for a while, several plays can end with a single event, and a play can go on without a start event, because its first frame got skipped.</li>
 * </ul>
 * <p>{@link ImageTexture#isFinished()} and {@link ImageTexture#getState()} work for all images, and {@link ImageTexture#getCompletedPlayCycles()}
 * has the exact number of plays.</p>
 *
 * <p>Always runs in the main thread, inside of {@link ImageTexture#getTextureLocation()}, so slow code delays the frame. Exceptions only get
 * logged.</p>
 */
public interface ImageTextureListener {

    /**
     * Gets called when the first frame of a play gets shown. Every loop is a play of its own.
     *
     * @param playsAgain If another play comes after this one.
     */
    default void onPlayStarted(@NotNull ImageTexture texture, boolean playsAgain) {
    }

    /**
     * Gets called when a play is over. Every loop is a play of its own. It's fine to restart or close the texture here.
     *
     * @param playsAgain If another play comes after this one.
     */
    default void onPlayFinished(@NotNull ImageTexture texture, boolean playsAgain) {
    }

}
