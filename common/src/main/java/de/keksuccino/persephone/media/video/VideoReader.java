package de.keksuccino.persephone.media.video;

import de.keksuccino.persephone.media.video.av1.Av1Decoder;
import de.keksuccino.persephone.media.video.av1.DecodedPicture;
import de.keksuccino.persephone.media.video.av1.header.SequenceHeader;
import de.keksuccino.persephone.media.video.av1.header.SequenceHeaderParser;
import de.keksuccino.persephone.media.video.webm.ByteSource;
import de.keksuccino.persephone.media.video.webm.FileByteSource;
import de.keksuccino.persephone.media.video.webm.WebmAudioTrack;
import de.keksuccino.persephone.media.video.webm.WebmDemuxer;
import de.keksuccino.persephone.media.video.webm.WebmPacket;
import de.keksuccino.persephone.media.video.webm.WebmVideoTrack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.Closeable;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.nio.channels.ClosedChannelException;
import java.nio.file.Path;

/**
 * Reads the pictures of a WebM video one after another, as fast as the computer can decode them. Good for thumbnails and for finding out what is in a file. It has no sound and
 * doesn't care about the time, so it's not made for playing videos.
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
 * All methods wait for the file or the decoder, so don't use them on the render thread. A reader has to be used by one thread at a time. Only {@link #close()} can get called by any
 * thread, also to abort a waiting read.
 */
public final class VideoReader implements Closeable {

    /** Pictures that get decoded ahead of time. More would only waste work when somebody just needs a single picture. */
    private static final int MAX_PENDING_PICTURES = 3;
    private static final long WAIT_MILLIS = 1000L;
    private static final long NO_TARGET = Long.MIN_VALUE;
    private static final byte[] NO_DATA = new byte[0];

    private final WebmDemuxer demuxer;
    private final Av1Decoder decoder;
    /** A picture that got decoded already, but comes after the one that got returned last. */
    @Nullable
    private DecodedPicture nextPicture;
    /** Why a part of the video is broken. Gets thrown after all pictures that the decoder already works on, because the ones in front of the broken part are fine. */
    @Nullable
    private VideoFormatException problem;
    /** The time of the last seek until its picture got returned. */
    private long target = NO_TARGET;
    /** If the decoder got all packets. */
    private boolean ended;
    private volatile boolean closed;

    private VideoReader(@NotNull ByteSource source) throws IOException {
        this.demuxer = new WebmDemuxer(source);
        try {
            WebmVideoTrack track = this.demuxer.getVideoTrack();
            SequenceHeader sequence = SequenceHeaderParser.parseCodecPrivate(track.codecPrivate());
            if (track.colorInfo().isHdr() || ((sequence != null) && sequence.isHdr())) throw new VideoFormatException(VideoFormatException.Problem.HDR);
            this.demuxer.setTrack(WebmPacket.TrackType.VIDEO);
            this.decoder = new Av1Decoder(sequence);
        } catch (Throwable ex) {
            try {
                this.demuxer.close();
            } catch (IOException closeEx) {
                ex.addSuppressed(closeEx);
            }
            throw ex;
        }
    }

    /**
     * @throws VideoFormatException If the file is broken or uses something that isn't supported.
     */
    @NotNull
    public static VideoReader open(@NotNull Path file) throws IOException {
        return open(new FileByteSource(file));
    }

    /**
     * @param source Gets closed together with the reader, and also if opening fails.
     * @throws VideoFormatException If the video is broken or uses something that isn't supported.
     */
    @NotNull
    public static VideoReader open(@NotNull ByteSource source) throws IOException {
        return new VideoReader(source);
    }

    /**
     * What the file tells about the video: its size, frame rate and colors.
     */
    @NotNull
    public WebmVideoTrack getVideoTrack() {
        return this.demuxer.getVideoTrack();
    }

    /**
     * What the file tells about the audio, or NULL if there is none that is supported.
     */
    @Nullable
    public WebmAudioTrack getAudioTrack() {
        return this.demuxer.getAudioTrack();
    }

    /**
     * Returns the duration of the video in nanoseconds, or -1 if nobody knows it. If the header of the file doesn't have it, it gets searched at the end of the file.
     */
    public long getDurationNanos() throws IOException {
        return this.demuxer.findDurationNanos();
    }

    /**
     * Goes to another position. The next picture is the one that is visible at this time, so the last one of the video if the time is behind its end.
     */
    public void seek(long timestampNanos) throws IOException {
        this.demuxer.seek(timestampNanos);
        this.decoder.reset();
        if (this.nextPicture != null) this.nextPicture.release();
        this.nextPicture = null;
        this.problem = null;
        this.target = timestampNanos;
        this.ended = false;
    }

    /**
     * Returns the next picture, with its time in nanoseconds as timestamp. It has to get released once it isn't needed anymore.
     *
     * @return NULL at the end of the video.
     * @throws VideoFormatException If a part of the video is broken. All pictures in front of it got returned before. The next call goes on behind that part.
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
        WebmPacket packet = this.demuxer.readPacket();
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
     * Pictures that got returned already stay valid until they get released.
     */
    @Override
    public void close() throws IOException {
        this.closed = true;
        this.decoder.close();
        this.demuxer.close();
    }

}
