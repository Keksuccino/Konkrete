package de.keksuccino.persephone.media.video.decoder.job;

import de.keksuccino.persephone.media.video.decoder.DecodedPicture;
import de.keksuccino.persephone.media.video.decoder.VideoColors;
import de.keksuccino.persephone.media.video.decoder.frame.VideoFrame;
import de.keksuccino.persephone.media.video.decoder.grain.FilmGrainParams;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A picture that waits until its frame is decoded and all pictures in front of it got returned to the user of the decoder.<br><br>
 *
 * The pictures of a decoder leave its queue in the order of the video. Once the first one is {@link #isComplete() complete}, the decoder calls either {@link #toPicture()} or, if it
 * {@link #isFailed() failed}, {@link #cancel()}. Every picture gets exactly one of these two calls. All methods get called with the {@link DecoderThreads#lock lock} of the threads.
 */
public final class OutputPicture {

    @NotNull
    private final VideoFrame frame;
    private final int width;
    private final int height;
    private final long timestamp;
    @NotNull
    private final VideoColors colors;
    @Nullable
    private final FilmGrainParams grain;

    /**
     * @param frame The picture retains it, the caller keeps its own reference.
     * @param width Size of the visible part in luma pixels.
     * @param timestamp The one from {@link ThreadedDecoder#submit}.
     * @param grain See {@link DecodedPicture#grain}.
     */
    public OutputPicture(@NotNull VideoFrame frame, int width, int height, long timestamp, @NotNull VideoColors colors, @Nullable FilmGrainParams grain) {
        this.frame = frame;
        this.width = width;
        this.height = height;
        this.timestamp = timestamp;
        this.colors = colors;
        this.grain = grain;
        frame.retain();
    }

    /**
     * How much memory the pixels of the picture need. Pictures can share their frame, which doesn't matter for this number.
     */
    long getBytes() {
        return this.frame.getBytes();
    }

    /**
     * If the picture can leave the queue. That's also the case if decoding its frame failed.
     */
    boolean isComplete() {
        return this.frame.isFinished();
    }

    /**
     * If there won't be a picture, because decoding it failed. The decoder only asks this once {@link #isComplete()} is true, and leaves the picture out then.
     */
    boolean isFailed() {
        return this.frame.failed;
    }

    /**
     * Creates the picture for the user of the decoder. It takes over the reference to the frame.
     */
    @NotNull
    DecodedPicture toPicture() {
        return new DecodedPicture(this.frame, this.width, this.height, this.timestamp, this.colors, this.grain);
    }

    /**
     * Throws the picture away and releases its frame. The decoder calls this for pictures that failed, and for all that wait when it gets reset or closed.
     */
    void cancel() {
        this.frame.release();
    }

}
