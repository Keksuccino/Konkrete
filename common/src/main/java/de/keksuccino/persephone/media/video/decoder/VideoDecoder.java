package de.keksuccino.persephone.media.video.decoder;

import de.keksuccino.persephone.media.video.VideoFormatException;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.Closeable;

/**
 * Decodes the pictures of a video in pure Java. The work happens on worker threads that all decoders share, so several frames get decoded at the same time.<br>
 * A decoder has to be used by one thread at a time. Only {@link #close()} can get called by any thread.
 * <pre>{@code
 * decoder.submit(packet.data(), packet.offset(), packet.size(), packet.timestampNanos());
 * for (DecodedPicture picture = decoder.poll(); picture != null; picture = decoder.poll()) {
 *     // Use the pixels here
 *     picture.release();
 * }
 * }</pre>
 * After the last packet, {@link #await(long)} returns the rest of the pictures.
 */
public interface VideoDecoder extends Closeable {

    /**
     * Starts to decode the data of one video packet. Waits while too many frames are in the works already.<br>
     * Finished pictures keep their memory until they get picked up with {@link #poll()} or {@link #await(long)}, so don't submit much more data while pictures are waiting.
     *
     * @param data Must not get changed anymore, because worker threads read it later.
     * @param timestamp Gets passed on to the pictures of the packet.
     * @throws VideoFormatException If the video isn't supported or broken. Worker threads find some problems later, so the exception can also belong to older data. The new data gets
     *                              decoded anyway then. There are no pictures of broken frames and the ones that need them, so it can take until the next key frame until
     *                              there are pictures again. Submitting 0 bytes after the last picture tells about problems of the last packets.
     */
    void submit(byte @NotNull [] data, int offset, int size, long timestamp) throws VideoFormatException;

    /**
     * Returns the next picture in the order of the video if it's finished, otherwise NULL.
     */
    @Nullable
    DecodedPicture poll();

    /**
     * Waits until the next picture is finished.
     *
     * @return NULL if there is no picture left that the decoder works on, or if the time is over.
     */
    @Nullable
    DecodedPicture await(long timeoutMillis) throws InterruptedException;

    /**
     * How many submitted pictures didn't get returned yet.
     */
    int getPendingPictures();

    /**
     * Throws all frames away, to go on at another position of the video. The next data has to start with a key frame.
     */
    void reset();

    /**
     * How much quality the decoder may give up when the computer is too slow for the video. Only frames that no other frame uses as reference get worse or left out, so
     * errors never add up.
     */
    void setDegradation(@NotNull Degradation degradation);

    @Override
    void close();

}
