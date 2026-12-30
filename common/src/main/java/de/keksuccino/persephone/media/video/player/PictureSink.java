package de.keksuccino.persephone.media.video.player;

import de.keksuccino.persephone.media.video.decoder.DecodedPicture;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.Closeable;

/**
 * Shows pictures. The {@link PlaybackEngine} never calls two methods at the same time, apart from {@link #close()}.
 */
interface PictureSink extends Closeable {

    /**
     * Copies the pixels of the picture, so uploading it takes less time later. Replaces a staged picture that didn't get uploaded. Can get called by any thread.
     */
    void stage(@NotNull DecodedPicture picture);

    /**
     * Shows the staged picture. Only gets called by the render thread.
     *
     * @param picture The staged picture itself at the first try, NULL for all later ones. The pixels are there already, but if the GPU can't show them, they have to get prepared again in another way. It gets released right after the call.
     * @return Everything except for {@link UploadResult#LATEST} means that it has to get called again in the next frame, for example because the GPU is too busy.
     */
    @NotNull
    UploadResult uploadStaged(@Nullable DecodedPicture picture);

    @Override
    void close();

}
