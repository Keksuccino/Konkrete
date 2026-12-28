package de.keksuccino.persephone.media.image;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;

/**
 * The data of an image isn't the same anymore as when it got loaded, for example because someone changed the file, or it can't get read anymore.
 * This doesn't only affect a single frame like broken data does, so the image can't get used anymore.
 */
public final class ImageSourceChangedException extends IOException {

    public ImageSourceChangedException(@NotNull String message) {
        super(message);
    }

    public ImageSourceChangedException(@NotNull String message, @Nullable Throwable cause) {
        super(message, cause);
    }

}
