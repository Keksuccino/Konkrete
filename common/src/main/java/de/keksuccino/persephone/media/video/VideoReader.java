package de.keksuccino.persephone.media.video;

import de.keksuccino.persephone.media.video.container.AudioTrackInfo;
import de.keksuccino.persephone.media.video.container.ByteSource;
import de.keksuccino.persephone.media.video.container.Chapter;
import de.keksuccino.persephone.media.video.container.Demuxer;
import de.keksuccino.persephone.media.video.container.FileByteSource;
import de.keksuccino.persephone.media.video.container.Packet;
import de.keksuccino.persephone.media.video.container.VideoTrackInfo;
import de.keksuccino.persephone.media.video.decoder.DecodedPicture;
import de.keksuccino.persephone.media.video.decoder.VideoDecoder;
import de.keksuccino.persephone.util.CloseableUtils;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.Closeable;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.nio.channels.ClosedChannelException;
import java.nio.file.Path;
import java.util.List;

/**
 * Reads the pictures of a video one after another, as fast as the computer can decode them. Good for thumbnails, and for finding out the size, the duration and the frame rate of a
 * video. It has no sound and doesn't care about the time, so use {@link de.keksuccino.persephone.media.video.player.VideoPlayer} for playing videos. It also only knows the main
 * video track and the main audio track of a file, {@link Demuxers} gives access to everything else.
 * <pre>{@code
 * try (VideoReader reader = VideoReader.open(file)) {
 *     double framesPerSecond = reader.getVideoTrack().framesPerSecond();
 *     reader.seek(TimeUnit.SECONDS.toNanos(5));
 *     DecodedPicture picture = reader.readPicture();
 *     if (picture != null) {
 *         int[] pixels = picture.toArgb();
 *         picture.release();
 *     }
 * }
 * }</pre>
 * <b>Always close a reader.</b> Otherwise the threads of the decoder run until the game exits, and the file can stay open too.<br>
 * All methods wait for the file or the decoder, so don't use them on the render thread. A reader has to be used by one thread at a time. Only {@link #close()} can get called by
 * any thread, also to abort a waiting read.<br><br>
 *
 * <b>Never use a reader on a thread with a low priority</b>, not even for thumbnails that nobody waits for. All videos share a lock. Windows can stop such a thread for seconds while the computer is busy, and if it has the lock
 * at that moment, all videos that play stand still too. The threads of {@link de.keksuccino.persephone.threading.DaemonThreads} have the right priority.
 */
public final class VideoReader implements Closeable {

    /** Pictures that get decoded ahead of time. More would only waste work when somebody just needs a single picture. */
    private static final int MAX_PENDING_PICTURES = 3;
    private static final long WAIT_MILLIS = 1000L;
    private static final long NO_TARGET = Long.MIN_VALUE;
    private static final byte[] NO_DATA = new byte[0];

    private final Demuxer demuxer;
    private final VideoDecoder decoder;
    /** A picture that got decoded already, but comes after the one that got returned last. */
    @Nullable
    private DecodedPicture nextPicture;
    /** Why a part of the video is broken. Gets thrown after all pictures that the decoder already works on, because the ones in front of the broken part are fine. */
    @Nullable
    private VideoFormatException problem;
    /** The time of the last seek until its picture got returned. Cut videos can have pictures before their start, so reading them from the start is the same as a seek to 0. */
    private long target;
    /** If the decoder got all packets. */
    private boolean ended;
    private volatile boolean closed;

    private VideoReader(@NotNull ByteSource source) throws IOException {
        this.demuxer = Demuxers.open(source);
        try {
            this.decoder = VideoDecoders.prepare(this.demuxer.getVideoTrack()).create();
            this.demuxer.selectTracks(this.demuxer.getVideoTrack().track());
        } catch (Throwable ex) {
            CloseableUtils.closeAfterProblem(this.demuxer, ex);
            throw ex;
        }
    }

    /**
     * Opens a video file and reads its headers.
     *
     * @throws VideoFormatException If the file is no video, is broken, or uses something that isn't supported. The headers don't tell everything, so {@link #readPicture()} can
     *                              still throw this too. Audio that isn't supported is no reason for it.
     */
    @NotNull
    public static VideoReader open(@NotNull Path file) throws IOException {
        return open(new FileByteSource(file));
    }

    /**
     * Opens a video that isn't a file on the drive, and reads its headers. For a video that is completely in memory, use an
     * {@link de.keksuccino.persephone.media.video.container.ArrayByteSource}. Everything else needs its own {@link ByteSource}.
     *
     * @param source Gets closed together with the reader, and also if opening fails.
     * @throws VideoFormatException If the source has no video, is broken, or uses something that isn't supported. The headers don't tell everything, so {@link #readPicture()} can
     *                              still throw this too. Audio that isn't supported is no reason for it.
     */
    @NotNull
    public static VideoReader open(@NotNull ByteSource source) throws IOException {
        return new VideoReader(source);
    }

    /**
     * What the file tells about the video: its size, frame rate and colors. These values can be missing or wrong. Only the pictures themselves have the real size, see
     * {@link DecodedPicture#width}.
     */
    @NotNull
    public VideoTrackInfo getVideoTrack() {
        return this.demuxer.getVideoTrack();
    }

    /**
     * What the file tells about its main audio track, or NULL if there is no audio or if this track isn't supported.
     */
    @Nullable
    public AudioTrackInfo getAudioTrack() {
        return this.demuxer.getAudioTrack();
    }

    /**
     * Returns the duration of the video in nanoseconds, or -1 if nobody knows it. If the header of the file doesn't have it, it gets searched at the end of the file.
     */
    public long getDurationNanos() throws IOException {
        return this.demuxer.findDurationNanos();
    }

    /**
     * Returns the chapters of the video, sorted by their start. Empty if it has none. {@link Chapter#getName(java.util.Locale)} chooses a name for a language.<br>
     * To read the first picture of a chapter, {@link #seek(long)} to its start. If the chapter starts in the middle of a picture, that's still the last one of the chapter before. Its timestamp is lower
     * than the start then, and the next one is the right one.
     */
    @NotNull
    public List<Chapter> getChapters() throws IOException {
        return this.demuxer.getChapters();
    }

    /**
     * Goes to another position. The next picture is the one that is visible at this time, so the last one of the video if the time is behind its end. The timestamp of this picture
     * is normally a bit lower than the given time, because it tells when the picture appeared.<br>
     * The next {@link #readPicture()} can take much longer than others. It has to decode everything since the last key frame before the time, which can be several seconds of
     * video.
     *
     * @param timestampNanos Nanoseconds from the start of the video. Negative values are the same as 0.
     */
    public void seek(long timestampNanos) throws IOException {
        this.demuxer.seek(timestampNanos);
        this.decoder.reset();
        if (this.nextPicture != null) this.nextPicture.release();
        this.nextPicture = null;
        this.problem = null;
        this.target = Math.max(0L, timestampNanos);
        this.ended = false;
    }

    /**
     * Returns the next picture, with its time in nanoseconds as timestamp. {@link DecodedPicture#release()} has to get called exactly once when nobody needs the picture anymore,
     * because its memory gets used again after that.<br><br>
     *
     * @return NULL at the end of the video.
     * @throws VideoFormatException If a part of the video is broken or not supported. All pictures in front of it got returned before. If the problem is
     *                              {@link VideoFormatException.Problem#BROKEN_DATA}, the next call goes on with the first picture behind that part that doesn't need the broken
     *                              data. All other problems mean that the video can't get decoded, so stop reading then.
     * @throws IOException If the source can't get read, or if the reader gets closed or its thread gets interrupted while this waits.
     */
    @Nullable
    public DecodedPicture readPicture() throws IOException {
        DecodedPicture picture = this.decodePicture();
        while ((picture != null) && (picture.timestamp < this.target)) {
            DecodedPicture next;
            try {
                next = this.decodePicture();
            } catch (VideoFormatException ex) {
                // The picture in front of the broken part is fine, so the problem has to wait for the next call
                this.problem = ex;
                break;
            } catch (IOException | RuntimeException ex) {
                picture.release();
                throw ex;
            }
            if (next == null) break;
            if (next.timestamp > this.target) {
                this.nextPicture = next;
                break;
            }
            picture.release();
            picture = next;
        }
        this.target = NO_TARGET;
        return picture;
    }

    @Nullable
    private DecodedPicture decodePicture() throws IOException {
        DecodedPicture picture = this.nextPicture;
        this.nextPicture = null;
        while (picture == null) {
            while (!this.ended && (this.problem == null) && (this.decoder.getPendingPictures() < MAX_PENDING_PICTURES)) {
                this.submitPacket();
            }
            picture = this.awaitPicture();
            if (this.closed) throw new ClosedChannelException();
            if ((picture != null) || (this.decoder.getPendingPictures() > 0)) continue;
            // The decoder tells about broken frames when it gets the next data, so without this nobody would know about the last ones
            if (this.ended && (this.problem == null)) this.submit(NO_DATA, 0, 0, 0L);
            this.throwProblem();
            if (this.ended) return null;
        }
        return picture;
    }

    private void throwProblem() throws VideoFormatException {
        VideoFormatException problem = this.problem;
        this.problem = null;
        if (problem != null) throw problem;
    }

    private void submitPacket() throws IOException {
        Packet packet = this.demuxer.readPacket();
        if (packet == null) {
            this.ended = true;
        } else {
            this.submit(packet.data(), packet.offset(), packet.size(), packet.timestampNanos());
        }
    }

    private void submit(byte @NotNull [] data, int offset, int size, long timestamp) {
        try {
            this.decoder.submit(data, offset, size, timestamp);
        } catch (VideoFormatException ex) {
            this.problem = ex;
        }
    }

    @Nullable
    private DecodedPicture awaitPicture() throws InterruptedIOException {
        try {
            return this.decoder.await(WAIT_MILLIS);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new InterruptedIOException();
        }
    }

    /**
     * Closes the source and the decoder. Can get called by any thread, and ends a waiting read with an {@link IOException}. Pictures that got returned already stay valid until
     * they get released.
     */
    @Override
    public void close() throws IOException {
        this.closed = true;
        this.decoder.close();
        this.demuxer.close();
    }

}
