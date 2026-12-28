package de.keksuccino.persephone.rendering.texture;

import org.jetbrains.annotations.NotNull;

/**
 * Gets told when the animation of an {@link ImageTexture} starts and ends. Always runs in the main thread, while the texture gets rendered.
 */
public interface ImageTextureListener {

    /**
     * When the first frame gets shown, in every play.
     *
     * @param playsAgain If another play comes after this one.
     */
    default void onPlayStarted(@NotNull ImageTexture texture, boolean playsAgain) {
    }

    /**
     * When a play is over. It's fine to call {@link ImageTexture#restart()} here.
     *
     * @param playsAgain If another play comes after this one.
     */
    default void onPlayFinished(@NotNull ImageTexture texture, boolean playsAgain) {
    }

}
