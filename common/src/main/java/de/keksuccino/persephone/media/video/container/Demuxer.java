package de.keksuccino.persephone.media.video.container;

import de.keksuccino.persephone.media.video.VideoFormatException;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.Closeable;
import java.io.IOException;
import java.util.List;

/**
 * Splits a video file into packets, the still encoded pieces of its tracks. {@link de.keksuccino.persephone.media.video.Demuxers#open(ByteSource)} opens a file. All supported containers look the same
 * from the outside, so nobody needs to know which one a file uses. The file never gets loaded completely, only packet by packet.<br><br>
 *
 * Most code doesn't need this: {@link de.keksuccino.persephone.media.video.VideoReader} already gives finished pictures, and {@link de.keksuccino.persephone.media.video.player.VideoPlayer} plays
 * videos with sound. Everybody else has to pass the packets to a decoder, which comes from {@link de.keksuccino.persephone.media.video.VideoDecoders},
 * {@link de.keksuccino.persephone.media.video.AudioDecoders} or {@link de.keksuccino.persephone.media.subtitle.SubtitleRenderers}:
 * <pre>{@code
 * try (Demuxer demuxer = Demuxers.open(new FileByteSource(file)); VideoDecoder decoder = VideoDecoders.prepare(demuxer.getVideoTrack()).create()) {
 *     demuxer.selectTracks(demuxer.getVideoTrack().track());
 *     for (Packet packet = demuxer.readPacket(); packet != null; packet = demuxer.readPacket()) {
 *         decoder.submit(packet.data(), packet.offset(), packet.size(), packet.timestampNanos());
 *         // Get the finished pictures here, see VideoDecoder
 *     }
 * }
 * }</pre>
 *
 * What else is important:
 * <ul>
 *     <li>Closing a demuxer also closes its source.</li>
 *     <li>It has to be used by one thread at a time. Only {@link #close()} can get called by any thread, also to abort a waiting read.</li>
 *     <li>The packets of all selected tracks come mixed. To read tracks independently, for example the audio further ahead than the video, open one demuxer for every track, each with its own
 *     source.</li>
 *     <li>Broken parts of a file get skipped, and a file that is cut off just ends earlier. So after opening, exceptions only mean that the source couldn't get read. As long as the source isn't
 *     closed, the demuxer stays usable: the packet can get read again, and a failed {@link #seek(long)} doesn't change the position.</li>
 *     <li>All times start at the beginning of the video, also if the ones in the file start later, see {@link #getStartOffsetNanos()}.</li>
 * </ul>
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
     * The audio track that gets played if nobody chooses another one. A commentary or a track for people who can't hear or see well only gets chosen if the file has no other audio.
     *
     * @return NULL if the file has no audio or if it can't get played, see {@link #getAudioProblem()}. That's also the case if the file has a commentary that can get played, but the real sound can't.
     * The commentary is still in {@link #getAudioTracks()} then.
     */
    @Nullable
    AudioTrackInfo getAudioTrack();

    /**
     * Tells why there is no {@link #getAudioTrack()} even though the file contains audio, for example because its codec isn't supported. The video can still get played without sound.
     *
     * @return NULL if there is an audio track, or if the file has no audio at all.
     */
    @Nullable
    VideoFormatException getAudioProblem();

    /**
     * All audio tracks that can get played, in the order of the file.
     */
    @NotNull
    List<AudioTrackInfo> getAudioTracks();

    /**
     * All subtitle tracks that can get played, in the order of the file. Tracks that aren't supported are still in {@link #getTracks()}, together with the reason.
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
     * The time in the file that the video starts at, normally 0. Recordings of live streams and files that got split can start much later.<br>
     * All times of the demuxer already start at 0, so nobody has to subtract this from them. It's only needed for times that come from somewhere else and belong to the original ones of the file, like
     * in a separate subtitle file. Subtract the offset from those to get the time of the demuxer.
     */
    long getStartOffsetNanos();

    /**
     * Lets {@link #readPacket()} only return packets of these tracks from now on, for example {@code selectTracks(getVideoTrack().track(), audio.track())}. The data of all others doesn't get read. As
     * long as nobody calls this, the {@link #getVideoTrack()} and the {@link #getAudioTrack()} are selected.<br>
     * Every call replaces the whole selection, so pass the tracks that should stay again. It also goes back to the start of the video. To change tracks in the middle of it, call {@link #seek(long)}
     * with the current time afterwards.
     *
     * @param tracks At least one, but at most one of every type. They can also come from another demuxer for the same file.
     * @throws IllegalArgumentException For tracks that can't get played, several tracks of the same type, and for video tracks that aren't {@link #getVideoTrack()}.
     */
    void selectTracks(@NotNull TrackInfo @NotNull ... tracks);

    /**
     * Reads the next packet of the selected tracks. They come mixed, in the order of the file. So the times normally only go up within one track, and audio can come a bit earlier or later than the
     * video that belongs to it.<br>
     * This waits as long as the source has to wait for a download, so never call it on the render thread. After an exception, the next call tries the same packet again.<br><br>
     *
     * If audio is selected without video, there can be empty audio packets, whose size is 0. The audio of some files has long pauses, or ends long before the video. Without the empty packets, this would go
     * through the whole pause at once, and wait for its download. Their time tells how far it is already clear that there is no audio. Decoders ignore them, so there is no need to sort them out.
     *
     * @return NULL at the end of the video. {@link #seek(long)} can go back from there.
     */
    @Nullable
    Packet readPacket() throws IOException;

    /**
     * Returns the time of the key frame that {@link #seek(long)} would go to for the video, without changing the position.
     */
    long findKeyFrame(long timestampNanos) throws IOException;

    /**
     * Goes to another position. If the video track is selected, that's normally somewhere before the given time, because videos can only get decoded from a key frame on: it's the last key frame at or
     * before the time, or the first one if there is none before. Without the video track, it's exactly the given time.<br><br>
     *
     * The caller has to do two things afterwards:
     * <ul>
     *     <li>Reset the video and audio decoders, because they still have data of the old position.</li>
     *     <li>Decode everything in front of the wanted time, but don't show or play it. The key frame can be many seconds earlier. The first picture to show is the last one at or before the wanted
     *     time.</li>
     * </ul>
     *
     * This is where the packets of every track start:
     * <ul>
     *     <li>Video starts with the key frame.</li>
     *     <li>Audio starts a bit before the new position, because audio decoders need some data until the sound is right. How much earlier isn't defined.</li>
     *     <li>Subtitles start with the first ones that are still visible at the new position. Some that aren't visible anymore can be in front of them. If the file doesn't tell where its subtitles
     *     are, ones that started long before can be missing.</li>
     * </ul>
     * This only waits for a download if the time isn't downloaded yet.
     *
     * @return The new position. With the video track, that's the time when the picture of the key frame appears. It's the timestamp of the next video packet, except if that one has no picture, see
     * {@link Packet}. Then it's the timestamp of the first packet that has one.
     */
    long seek(long timestampNanos) throws IOException;

    /**
     * Lists the chapters of the video in the order of their start. {@link Chapter} tells what everybody can expect from them. Doesn't change the position.<br>
     * They can be at the end of the file, and this never waits for that part of a download. As long as they aren't downloaded, the list is empty, or some of its chapters have no names.
     * {@link #hasMissingChapters()} tells if it makes sense to call this again later. Only the first call can wait for the rest of the header of an MP4 file, which every packet needs too.<br><br>
     *
     * Special cases:
     * <ul>
     *     <li>Chapters that the file marks as hidden or disabled are left out. Nothing of the video gets skipped because of that.</li>
     *     <li>MKV files can have several lists of chapters, which are called editions. Only the best one counts. Editions can also be ordered: they want to play the parts of the video in another order,
     *     or to play parts of other files in between. This isn't supported, the video always plays from its start to its end. Their chapters are still in the list, at their place in this file, but
     *     without the ones that are in other files. An edition that isn't ordered always counts more, because it's made for playing the file like that.</li>
     *     <li>MP4 files can have two different lists. If they contradict each other, the one with more chapters counts.</li>
     * </ul>
     *
     * @return The same list again if nothing changed. Empty if the video has no chapters.
     */
    @NotNull
    default List<Chapter> getChapters() throws IOException {
        return List.of();
    }

    /**
     * If the last call of {@link #getChapters()} couldn't read everything, because a part of it isn't downloaded yet.
     */
    default boolean hasMissingChapters() {
        return false;
    }

    /**
     * Lists the files inside of the video file, like fonts for its subtitles. {@link #readAttachment(Attachment)} reads their content. Only MKV files can have some.<br>
     * They can be at the end of the file, and this never waits for a download. As long as they aren't downloaded, the list is empty, so call it again later if the video still loads.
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
