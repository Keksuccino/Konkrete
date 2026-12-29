package de.keksuccino.persephone.media.video.container;

import de.keksuccino.persephone.media.video.VideoFormatException;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.Closeable;
import java.io.IOException;
import java.util.List;

/**
 * Reads the packets of a video file. The file never gets loaded completely, only packet by packet. All supported containers look the same from the outside, so nobody
 * needs to know which one a file uses.<br>
 * Broken parts of a file get skipped, and a file that is cut off just ends earlier. So after opening, exceptions only mean that the source couldn't get read.<br>
 * A demuxer has to be used by one thread at a time. Only {@link #close()} can get called by any thread, also to abort a waiting read. When a read of the source fails or gets aborted without
 * closing it, the demuxer stays usable: the packet can get read again, and a failed {@link #seek(long)} doesn't change the position.<br>
 * All times start at the beginning of the video, also if the ones in the file start later, see {@link #getStartOffsetNanos()}.
 * <pre>{@code
 * try (Demuxer demuxer = Demuxers.open(new FileByteSource(file))) {
 *     for (Packet packet = demuxer.readPacket(); packet != null; packet = demuxer.readPacket()) {
 *         if (packet.isVideo()) videoDecoder.submit(packet.data(), packet.offset(), packet.size(), packet.timestampNanos());
 *     }
 * }
 * }</pre>
 */
public interface Demuxer extends Closeable {

    /**
     * All video, audio and subtitle tracks in the order of the file, also the ones that can't get played.
     */
    @NotNull
    List<TrackInfo> getTracks();

    /**
     * The video track that gets played. Files with several ones are very rare, and only the best one can get played.
     */
    @NotNull
    VideoTrackInfo getVideoTrack();

    /**
     * The audio track that gets played if nobody chooses another one. Returns NULL if the video has no audio, or none that can get played.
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
     * All audio tracks that can get played, in the order of the file.
     */
    @NotNull
    List<AudioTrackInfo> getAudioTracks();

    /**
     * All subtitle tracks that can get played, in the order of the file.
     */
    @NotNull
    List<SubtitleTrackInfo> getSubtitleTracks();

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
     * The time in the file that the video starts at, normally 0. Recordings of live streams and files that got split can start much later. All times of the demuxer are without it. Only needed for things
     * outside of the file that use its original times.
     */
    long getStartOffsetNanos();

    /**
     * Lets {@link #readPacket()} only return packets of these tracks from now on. The data of all others doesn't get read. If nobody calls this, that's the {@link #getVideoTrack()} and the
     * {@link #getAudioTrack()}.<br>
     * This also goes back to the start of the video, so {@link #seek(long)} normally has to follow.
     *
     * @param tracks At most one of every type. They can also come from another demuxer for the same file.
     * @throws IllegalArgumentException For tracks that can't get played, several tracks of the same type, and for video tracks that aren't {@link #getVideoTrack()}.
     */
    void selectTracks(@NotNull TrackInfo @NotNull ... tracks);

    /**
     * Reads the next packet in the order of the file.
     *
     * @return NULL at the end of the video.
     */
    @Nullable
    Packet readPacket() throws IOException;

    /**
     * Returns the time of the key frame that {@link #seek(long)} would go to for the video, without changing the position.
     */
    long findKeyFrame(long timestampNanos) throws IOException;

    /**
     * Goes to another position.<br>
     * With the video track, that's the last key frame at or before the time, or the first one if there is none before. The next video packet is that key frame. For all other tracks, the time of the
     * key frame counts then, otherwise the given time:
     * <ul>
     *     <li>Audio packets start so far before it that the sound is right from there on, because audio decoders need some data first. How much earlier isn't defined.</li>
     *     <li>Subtitle packets start with the first one that is still visible at that time. Some that aren't visible anymore can be in front of it. If the
     *     file doesn't tell where its subtitles are, ones that started long before can be missing.</li>
     * </ul>
     * This only waits for a download if the time isn't downloaded yet.
     *
     * @return The time when the picture of the key frame appears. That's the timestamp of its packet, but if it's a hidden packet, it's the timestamp of the next one that isn't. Without the video
     * track, it's the given time.
     */
    long seek(long timestampNanos) throws IOException;

    /**
     * Lists the files inside of the video file, like fonts for its subtitles, without reading their content. They can be at the end of the file. As long as that isn't downloaded, they are missing
     * here, this never waits for it.
     */
    @NotNull
    default List<Attachment> getAttachments() throws IOException {
        return List.of();
    }

    /**
     * Reads the content of a file inside of the video file. Doesn't change the position.
     *
     * @param attachment Can also come from another demuxer for the same file.
     * @return NULL if the file is cut off or the attachment is too large for an array.
     */
    default byte @Nullable [] readAttachment(@NotNull Attachment attachment) throws IOException {
        return null;
    }

}
