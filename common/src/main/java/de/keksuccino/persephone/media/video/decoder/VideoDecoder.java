package de.keksuccino.persephone.media.video.decoder;

import de.keksuccino.persephone.media.video.VideoFormatException;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.Closeable;

/**
 * Decodes the pictures of a video in pure Java. {@link de.keksuccino.persephone.media.video.VideoDecoders#prepare} creates the decoder that fits to a video, and a
 * {@link de.keksuccino.persephone.media.video.container.Demuxer} reads the packets for it.<br><br>
 *
 * Most code doesn't need a decoder: {@link de.keksuccino.persephone.media.video.VideoReader} is much easier if only the pictures are needed, for example for thumbnails, and
 * {@link de.keksuccino.persephone.media.video.player.VideoPlayer} plays videos with sound.<br><br>
 *
 * The work happens on worker threads that all decoders share, so several frames get decoded at the same time. That's why the pictures don't come right after their packet:
 * <pre>{@code
 * try (VideoDecoder decoder = VideoDecoders.prepare(demuxer.getVideoTrack()).create()) {
 *     demuxer.selectTracks(demuxer.getVideoTrack().track());
 *     for (Packet packet = demuxer.readPacket(); packet != null; packet = demuxer.readPacket()) {
 *         decoder.submit(packet.data(), packet.offset(), packet.size(), packet.timestampNanos());
 *         for (DecodedPicture picture = decoder.poll(); picture != null; picture = decoder.poll()) {
 *             // Use the pixels here
 *             picture.release();
 *         }
 *     }
 *     // The last pictures aren't finished yet
 *     while (decoder.getPendingPictures() > 0) {
 *         DecodedPicture picture = decoder.await(1000L);
 *         // Use the pixels here too
 *         if (picture != null) picture.release();
 *     }
 * }
 * }</pre>
 * <ul>
 *     <li><b>Always {@link #close()} the decoder.</b> Otherwise, all of its frames stay in memory until the game exits, and the worker threads never end.</li>
 *     <li><b>Release every picture</b>, see {@link DecodedPicture#release()}.</li>
 *     <li>Don't use a decoder on the render thread, because {@link #submit} and {@link #await} wait for the worker threads.</li>
 *     <li>A decoder has to be used by one thread at a time. Only {@link #close()} can get called by any thread.</li>
 * </ul>
 */
public interface VideoDecoder extends Closeable {

    /**
     * Starts to decode the data of one video packet. Its pictures come later, through {@link #poll()} or {@link #await(long)}. If too many frames are in the works already, this waits until one of
     * them is done.<br><br>
     *
     * Finished pictures keep their memory until they get picked up, so do that after every packet. If 1000 pictures or 512 MB of them are waiting, there is an exception and nothing gets decoded until
     * the next key frame.<br><br>
     *
     * <b>After an exception</b>, {@link VideoFormatException#getProblem()} tells what to do:
     * <ul>
     *     <li>{@link de.keksuccino.persephone.media.video.VideoFormatException.Problem#BROKEN_DATA}: only a part of the video is broken, so go on with the next packet. There are no pictures of broken
     *     frames and the ones that need them, so there may be none at all before the next key frame.</li>
     *     <li>Everything else: the video isn't supported, so give up.</li>
     * </ul>
     * Worker threads find some problems later, so the exception can also belong to older data. The new data gets decoded anyway then. Submitting 0 bytes after the last picture tells about problems of
     * the last packets.
     *
     * @param data The content of one video {@link de.keksuccino.persephone.media.video.container.Packet}, without any headers of the file format. Must not get changed anymore, because worker threads
     *             read it later.
     * @param offset Index of the first byte of the packet.
     * @param size Number of bytes of the packet.
     * @param timestamp Gets passed on to the pictures of the packet. The decoder doesn't use it, so it can have any unit.
     * @throws VideoFormatException If a part of the video is broken, or if the video isn't supported.
     */
    void submit(byte @NotNull [] data, int offset, int size, long timestamp) throws VideoFormatException;

    /**
     * Returns the next picture in the order of the video if it's finished, otherwise NULL. Never waits. The picture has to get released with {@link DecodedPicture#release()} once nobody needs it
     * anymore, also if it doesn't get shown.
     */
    @Nullable
    DecodedPicture poll();

    /**
     * Waits until the next picture in the order of the video is finished, and returns it. The picture has to get released with {@link DecodedPicture#release()} once nobody needs it anymore, also if
     * it doesn't get shown.
     *
     * @param timeoutMillis How long to wait at most. With 0, this doesn't wait at all, like {@link #poll()}.
     * @return NULL if there is no picture left that the decoder works on, if the time is over, or if the decoder gets closed. {@link #getPendingPictures()} tells if there are still some coming.
     * @throws InterruptedException If the thread gets interrupted while it waits.
     */
    @Nullable
    DecodedPicture await(long timeoutMillis) throws InterruptedException;

    /**
     * How many pictures of the submitted data didn't get returned yet, no matter if they are finished already.
     */
    int getPendingPictures();

    /**
     * Forgets all reference frames, so decoding starts again at the next key frame, and everything in front of it gets left out. Pictures that didn't get returned yet stay, unlike with {@link #reset()}.<br>
     * Has to get called when the next data doesn't belong to the one before, like at the start of the next round of a video that loops. Some videos got cut in the middle and don't start with a key frame. Their first frames
     * would use the last ones of the round before, which looks completely broken.
     */
    void restart();

    /**
     * Forgets everything, to go on at another position of the video. The next data should start with a key frame. Everything in front of the next key frame gets left out, because it needs frames from
     * before the reset.<br>
     * Pictures that got returned already stay valid until they get released, all others are gone. The degradation doesn't change.
     */
    void reset();

    /**
     * How much quality the decoder may give up when the computer is too slow for the video. After going back, the pictures can still have small errors until the next key frame, see
     * {@link de.keksuccino.persephone.media.video.decoder.frame.VideoFrame#exact}.<br>
     * The default is {@link Degradation#NONE}. Then all pictures are exact, no matter how slow the computer is. A change only counts for data that gets submitted afterwards, and stays until the next one, so it can be
     * different for every packet.
     */
    void setDegradation(@NotNull Degradation degradation);

    /**
     * Tells when the pictures of a playing video are needed. Then the video that needs them first comes first, and if the system doesn't protect the game from busy threads, only as many of them work as necessary. The default is that
     * all threads decode everything as fast as possible, which is right for everything else, like jumping to another position.<br>
     * This never changes the pictures. The clock of the video and the one of the computer drift apart, so call it again from time to time, for example with every packet.
     *
     * @param timestamp The timestamp that belongs to this moment, also if no picture has exactly this one.
     * @param nanosPerUnit How many nanoseconds pass while the timestamps grow by 1.
     * @param reserveNanos How much earlier than on screen the pictures should be finished. That's for everything that takes longer than expected. With a reserve close to the time for which the data gets submitted in advance,
     *                     more threads work than necessary.
     */
    void setPace(long timestamp, double nanosPerUnit, long reserveNanos);

    /**
     * Makes all threads decode as fast as possible again, for example after a jump. Does nothing if there is no pace.
     */
    void clearPace();

    /**
     * How many nanoseconds it probably takes until a packet would be finished if it got submitted now and all threads worked. The decoder learns that from the frames before, with the {@link Degradation} they had.
     * Other videos count too, but only as far as their pictures are needed earlier.
     *
     * @param size Number of bytes of the packet.
     * @param timestamp The one that the packet would get submitted with.
     */
    long estimateNanos(int size, long timestamp);

    /**
     * The part of the time that all threads have to work on average, so that all videos with a {@link #setPace pace} get their pictures in time. Above 1, the computer is too slow. It's an estimate too, and 0 if nothing is
     * known yet.
     */
    double getLoad();

    /**
     * Stops decoding and frees everything. Works on any thread, also to abort a call of {@link #submit} or {@link #await} that waits on another one.<br>
     * Pictures that got returned already stay valid until they get released, all others are gone. Afterwards, {@link #submit} does nothing, and {@link #poll()} and {@link #await} return NULL. Closing
     * it again does nothing.
     */
    @Override
    void close();

}
