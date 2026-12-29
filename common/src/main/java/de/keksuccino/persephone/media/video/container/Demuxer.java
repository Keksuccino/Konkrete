package de.keksuccino.persephone.media.video.container;

import de.keksuccino.persephone.media.video.VideoFormatException;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.Closeable;
import java.io.IOException;

/**
 * Reads the packets of the video and audio track of a video file. The file never gets loaded completely, only packet by packet. All supported containers look the same from the outside, so nobody
 * needs to know which one a file uses.<br>
 * Broken parts of a file get skipped, and a file that is cut off just ends earlier. So after opening, exceptions only mean that the source couldn't get read.<br>
 * A demuxer has to be used by one thread at a time. Only {@link #close()} can get called by any thread, also to abort a waiting read. When a read of the source fails or gets aborted without
 * closing it, the demuxer stays usable: the packet can get read again, and a failed {@link #seek(long)} doesn't change the position.
 * <pre>{@code
 * try (Demuxer demuxer = Demuxers.open(new FileByteSource(file))) {
 *     for (Packet packet = demuxer.readPacket(); packet != null; packet = demuxer.readPacket()) {
 *         if (packet.isVideo()) videoDecoder.submit(packet.data(), packet.offset(), packet.size(), packet.timestampNanos());
 *     }
 * }
 * }</pre>
 */
public interface Demuxer extends Closeable {

    @NotNull
    VideoTrackInfo getVideoTrack();

    /**
     * Returns NULL if the video has no audio, or none that can get played.
     */
    @Nullable
    AudioTrackInfo getAudioTrack();

    /**
     * Tells why the video has no {@link #getAudioTrack()} even though the file contains audio, for example because it uses another codec. The video can still get played without sound. Returns NULL
     * if everything is fine.
     */
    @Nullable
    VideoFormatException getAudioProblem();

    /**
     * Returns the duration of the video, or -1 if the header of the file doesn't contain it. {@link #findDurationNanos()} can help then.
     */
    long getDurationNanos();

    /**
     * Like {@link #getDurationNanos()}, but if the duration isn't known, it gets searched in the rest of the file. Returns -1 as long as the source doesn't have the whole file. Doesn't change the
     * position.
     */
    long findDurationNanos() throws IOException;

    /**
     * Lets {@link #readPacket()} only return packets of one track from now on. The data of the other track doesn't get read then.
     *
     * @param track NULL for both tracks, which is the default.
     */
    void setTrack(@Nullable TrackType track);

    /**
     * Reads the next packet in the order of the file.
     *
     * @return NULL at the end of the video.
     */
    @Nullable
    Packet readPacket() throws IOException;

    /**
     * Returns the time of the key frame that {@link #seek(long)} would go to, without changing the position.
     */
    long findKeyFrame(long timestampNanos) throws IOException;

    /**
     * Goes to the last key frame of the video at or before the time, or to the first one if there is none before. The next video packet is that key frame. Audio packets can start earlier. They help
     * audio decoders that need some data before the sound is right.<br>
     * This only waits for a download if the time isn't downloaded yet.
     *
     * @return The time when the picture of the key frame appears. That's the timestamp of its packet, but if it's a hidden packet, it's the timestamp of the next one that isn't.
     */
    long seek(long timestampNanos) throws IOException;

}
