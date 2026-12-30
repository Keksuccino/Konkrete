package de.keksuccino.persephone.media.video.matroska;

import de.keksuccino.persephone.media.video.VideoFormatException;
import de.keksuccino.persephone.media.video.container.Attachment;
import de.keksuccino.persephone.media.video.container.AudioTrackInfo;
import de.keksuccino.persephone.media.video.container.ByteSource;
import de.keksuccino.persephone.media.video.container.Chapter;
import de.keksuccino.persephone.media.video.container.ChapterList;
import de.keksuccino.persephone.media.video.container.Demuxer;
import de.keksuccino.persephone.media.video.container.Packet;
import de.keksuccino.persephone.media.video.container.SubtitleTrackInfo;
import de.keksuccino.persephone.media.video.container.TrackInfo;
import de.keksuccino.persephone.media.video.container.TrackList;
import de.keksuccino.persephone.media.video.container.VideoTrackInfo;
import de.keksuccino.persephone.util.CloseableUtils;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.util.List;

/**
 * Reads Matroska files (RFC 9559), which includes WebM and MKV.<br>
 * Don't create it directly. {@link de.keksuccino.persephone.media.video.Demuxers#open(ByteSource)} looks at the content of a file and picks the right demuxer, because the names of files are often
 * wrong.
 */
public final class MatroskaDemuxer implements Demuxer {

    private final ByteSource source;
    private final EbmlReader reader;
    private final ClusterFinder clusters;
    private final Segment segment;
    private final TrackList tracks;
    private final SegmentSearch search;
    private TrackReader trackReader;
    private long durationNanos;
    /** NULL as long as nobody asked for them or the end of the file isn't there yet. */
    @Nullable
    private List<Attachment> attachments;
    /** Like they are in the file. NULL as long as nobody asked for them or their part of the file isn't there yet. */
    @Nullable
    private List<Chapter> storedChapters;
    private boolean missingChapters;
    private final ChapterList chapters = new ChapterList();

    /**
     * @param source Gets closed together with the demuxer, and also if opening fails.
     * @throws VideoFormatException If the video can't get played. Audio that can't get played is no reason for that, see {@link #getAudioProblem()}.
     */
    public MatroskaDemuxer(@NotNull ByteSource source) throws IOException {
        this.source = source;
        try {
            this.reader = new EbmlReader(source);
            this.clusters = new ClusterFinder(this.reader);
            this.segment = new Segment(this.reader, this.clusters);
            this.tracks = this.segment.getTracks().getList();
            this.search = new SegmentSearch(this.reader, this.clusters, this.segment);
            this.durationNanos = this.segment.getDurationNanos();
            this.trackReader = this.createTrackReader(this.tracks.getDefaultSelection());
        } catch (Throwable ex) {
            CloseableUtils.closeAfterProblem(source, ex);
            throw ex;
        }
    }

    /**
     * If the file starts like an EBML file. Only {@link #MatroskaDemuxer(ByteSource)} finds out if it really is a Matroska file.
     *
     * @param start At least the first 4 bytes of the file.
     */
    public static boolean isSupported(byte @NotNull [] start) {
        return (start[0] == 0x1A) && (start[1] == 0x45) && (start[2] == (byte) 0xDF) && (start[3] == (byte) 0xA3);
    }

    @Override
    @NotNull
    public List<TrackInfo> getTracks() {
        return this.tracks.getAll();
    }

    @Override
    @NotNull
    public VideoTrackInfo getVideoTrack() {
        return this.tracks.getDefaultVideo();
    }

    @Override
    @Nullable
    public AudioTrackInfo getAudioTrack() {
        return this.tracks.getDefaultAudio();
    }

    @Override
    @Nullable
    public VideoFormatException getAudioProblem() {
        return this.tracks.getAudioProblem();
    }

    @Override
    @NotNull
    public List<AudioTrackInfo> getAudioTracks() {
        return this.tracks.getAudio();
    }

    @Override
    @NotNull
    public List<SubtitleTrackInfo> getSubtitleTracks() {
        return this.tracks.getSubtitles();
    }

    @Override
    public long getDurationNanos() {
        return this.durationNanos;
    }

    @Override
    public long findDurationNanos() throws IOException {
        if (this.durationNanos < 0) this.durationNanos = this.search.findEnd();
        return this.durationNanos;
    }

    @Override
    public long getStartOffsetNanos() {
        return this.segment.getStartOffsetNanos();
    }

    @Override
    public void selectTracks(@NotNull TrackInfo @NotNull ... tracks) {
        this.tracks.checkSelection(tracks);
        this.trackReader = this.createTrackReader(tracks);
    }

    private TrackReader createTrackReader(TrackInfo[] tracks) {
        return new TrackReader(this.reader, this.clusters, this.segment, this.search, tracks);
    }

    @Override
    @Nullable
    public Packet readPacket() throws IOException {
        return this.trackReader.read();
    }

    @Override
    public long findKeyFrame(long timestampNanos) throws IOException {
        SegmentSearch.KeyFrame keyFrame = this.search.findKeyFrame(this.segment.toTimestamp(timestampNanos));
        return (keyFrame != null) ? this.segment.toTime(keyFrame.time()) : 0;
    }

    @Override
    public long seek(long timestampNanos) throws IOException {
        return this.trackReader.seek(timestampNanos);
    }

    @Override
    @NotNull
    public List<Chapter> getChapters() throws IOException {
        if (this.storedChapters == null) {
            long position = this.segment.getChaptersPosition();
            this.missingChapters = position >= 0 && !this.reader.isElementAvailable(position);
            if (this.missingChapters) return List.of();
            this.storedChapters = (position >= 0) ? ChapterReader.read(this.reader, position, this.segment.getStartOffsetNanos()) : List.of();
        }
        return this.chapters.update(this.storedChapters, this.durationNanos);
    }

    @Override
    public boolean hasMissingChapters() {
        return this.missingChapters;
    }

    @Override
    @NotNull
    public List<Attachment> getAttachments() throws IOException {
        long position = this.segment.getAttachmentsPosition();
        if (this.attachments == null && position >= 0) this.attachments = AttachmentReader.readAll(this.reader, position);
        return (this.attachments != null) ? this.attachments : List.of();
    }

    @Override
    public byte @Nullable [] readAttachment(@NotNull Attachment attachment) throws IOException {
        return (attachment.size() <= Integer.MAX_VALUE - 8) ? this.reader.readBytes(attachment.position(), (int) attachment.size()) : null;
    }

    @Override
    public void close() throws IOException {
        this.source.close();
    }

}
