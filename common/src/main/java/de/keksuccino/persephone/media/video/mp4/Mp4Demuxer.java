package de.keksuccino.persephone.media.video.mp4;

import de.keksuccino.persephone.media.video.VideoFormatException;
import de.keksuccino.persephone.media.video.container.AudioTrackInfo;
import de.keksuccino.persephone.media.video.container.ByteSource;
import de.keksuccino.persephone.media.video.container.Chapter;
import de.keksuccino.persephone.media.video.container.ChapterList;
import de.keksuccino.persephone.media.video.container.Demuxer;
import de.keksuccino.persephone.media.video.container.Packet;
import de.keksuccino.persephone.media.video.container.SubtitleTrackInfo;
import de.keksuccino.persephone.media.video.container.TrackInfo;
import de.keksuccino.persephone.media.video.container.TrackType;
import de.keksuccino.persephone.media.video.container.VideoTrackInfo;
import de.keksuccino.persephone.media.video.mp4.SampleSearch.Result;
import de.keksuccino.persephone.util.CloseableUtils;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Reads MP4 files (ISO/IEC 14496-12 and 14496-14), with and without movie fragments. QuickTime files have nearly the same structure, so most of them work too.<br>
 * Don't create it directly. {@link de.keksuccino.persephone.media.video.Demuxers#open(ByteSource)} looks at the content of a file and picks the right demuxer, because the names of files are often
 * wrong.
 */
public final class Mp4Demuxer implements Demuxer {

    private static final int MAX_FIRST_BOX_SIZE = 256 * 1024 * 1024;

    private final ByteSource source;
    private final BoxReader reader;
    private final Movie movie;
    /** NULL if the file has no movie fragments. */
    @Nullable
    private final FragmentFinder fragments;
    private final MediaTracks tracks;
    /** The tracks that get read. */
    private TrackInfo[] selection;
    /** One for every selected track, in the same order. Empty as long as nobody read from the selection. */
    private final List<PacketReader> packetReaders = new ArrayList<>();
    /** Finds the key frames of the video, also if it isn't selected. NULL as long as nobody needed it. */
    @Nullable
    private PacketReader video;
    private long durationNanos;
    /** NULL as long as nobody asked for the chapters. */
    @Nullable
    private MovieChapters storedChapters;
    private final ChapterList chapters = new ChapterList();

    /**
     * @param source Gets closed together with the demuxer, and also if opening fails.
     * @throws VideoFormatException If the video can't get played. Audio that can't get played is no reason for that, see {@link #getAudioProblem()}.
     */
    public Mp4Demuxer(@NotNull ByteSource source) throws IOException {
        this.source = source;
        try {
            this.reader = new BoxReader(source);
            this.movie = new Movie(this.reader);
            this.fragments = this.movie.isFragmented() ? new FragmentFinder(this.reader, this.movie) : null;
            this.tracks = new MediaTracks(this.reader, this.movie, this.fragments);
            this.selection = this.tracks.getList().getDefaultSelection();
            this.durationNanos = this.readDuration();
        } catch (Throwable ex) {
            CloseableUtils.closeAfterProblem(source, ex);
            throw ex;
        }
    }

    /**
     * If the file starts like an MP4 file. Only {@link #Mp4Demuxer(ByteSource)} finds out if it really is one.
     *
     * @param start At least the first 8 bytes of the file.
     */
    public static boolean isSupported(byte @NotNull [] start) {
        int type = BoxReader.getInt(start, 4);
        if (!BoxTypes.isTopLevel(type)) return false;
        long size = BoxReader.getUnsignedInt(start, 0);
        // The media data can have any size, but all other boxes at the start of a file are small. That sorts out texts, whose first letters would be a very large size.
        return type == BoxTypes.MDAT || size == 1 || (size >= BoxReader.HEADER_SIZE && size <= MAX_FIRST_BOX_SIZE);
    }

    /**
     * Returns what the header of the file tells about the duration, or -1 if that's nothing.
     */
    private long readDuration() throws IOException {
        long duration = 0;
        if (this.fragments != null) {
            // It's not clear if that contains the time before the start
            if (this.tracks.getStartOffset() == 0) duration = this.movie.getFragmentedDurationNanos();
        } else {
            for (TrackInfo track : this.tracks.getList().getDefaultSelection()) duration = Math.max(duration, this.tracks.create(track).getDurationNanos());
        }
        return (duration > 0) ? duration : -1;
    }

    @Override
    @NotNull
    public List<TrackInfo> getTracks() {
        return this.tracks.getList().getAll();
    }

    @Override
    @NotNull
    public VideoTrackInfo getVideoTrack() {
        return this.tracks.getList().getDefaultVideo();
    }

    @Override
    @Nullable
    public AudioTrackInfo getAudioTrack() {
        return this.tracks.getList().getDefaultAudio();
    }

    @Override
    @Nullable
    public VideoFormatException getAudioProblem() {
        return this.tracks.getList().getAudioProblem();
    }

    @Override
    @NotNull
    public List<AudioTrackInfo> getAudioTracks() {
        return this.tracks.getList().getAudio();
    }

    @Override
    @NotNull
    public List<SubtitleTrackInfo> getSubtitleTracks() {
        return this.tracks.getList().getSubtitles();
    }

    @Override
    public long getDurationNanos() {
        return this.durationNanos;
    }

    @Override
    public long findDurationNanos() throws IOException {
        long end = this.reader.getEnd();
        if (this.durationNanos >= 0 || end == Long.MAX_VALUE || this.reader.getAvailableEnd(this.movie.getFirstFragment()) < end) return this.durationNanos;
        long duration = 0;
        for (TrackInfo track : this.tracks.getList().getDefaultSelection()) duration = Math.max(duration, this.createReader(track).findEnd());
        this.durationNanos = duration;
        return duration;
    }

    @Override
    public long getStartOffsetNanos() {
        return this.tracks.getStartOffset();
    }

    @Override
    public void selectTracks(@NotNull TrackInfo @NotNull ... tracks) {
        this.tracks.getList().checkSelection(tracks);
        this.selection = tracks.clone();
        this.packetReaders.clear();
        // All others get created again
        if (this.video != null) this.video.moveTo(Long.MIN_VALUE);
    }

    private PacketReader createReader(TrackInfo track) throws IOException {
        AudioTrackInfo audio = null;
        for (AudioTrackInfo candidate : this.getAudioTracks()) {
            if (candidate.track().equals(track)) audio = candidate;
        }
        MediaTrack mediaTrack = this.tracks.create(track);
        boolean alone = audio != null && Arrays.stream(this.selection).noneMatch(selected -> selected.type() == TrackType.VIDEO);
        FragmentPauses pauses = (alone && this.fragments != null) ? new FragmentPauses(this.reader, this.movie, this.fragments, mediaTrack, this.tracks.create(this.getVideoTrack().track())) : null;
        return new PacketReader(this.reader, this.movie, mediaTrack, this.fragments, audio, pauses);
    }

    private PacketReader getVideoReader() throws IOException {
        if (this.video == null) this.video = this.createReader(this.getVideoTrack().track());
        return this.video;
    }

    /**
     * Reading the tables of a track can fail, so that only happens once somebody really needs them.
     */
    private List<PacketReader> getPacketReaders() throws IOException {
        if (this.packetReaders.isEmpty()) {
            List<PacketReader> readers = new ArrayList<>();
            for (TrackInfo track : this.selection) readers.add((track.type() == TrackType.VIDEO) ? this.getVideoReader() : this.createReader(track));
            this.packetReaders.addAll(readers);
        }
        return this.packetReaders;
    }

    @Override
    @Nullable
    public Packet readPacket() throws IOException {
        List<PacketReader> readers = this.getPacketReaders();
        while (true) {
            PacketReader next = null;
            for (int i = 0; i < readers.size(); i++) {
                PacketReader reader = readers.get(i);
                reader.prepare();
                if (next == null || reader.isBefore(next)) next = reader;
            }
            if (next == null || next.isFinished()) return null;
            Packet packet = next.isReady() ? next.read() : next.step();
            if (packet != null) return packet;
        }
    }

    @Override
    public long findKeyFrame(long timestampNanos) throws IOException {
        PacketReader video = this.getVideoReader();
        Result keyFrame = video.findKeyFrame(timestampNanos);
        return (keyFrame != null) ? video.getTime(keyFrame) : 0;
    }

    @Override
    public long seek(long timestampNanos) throws IOException {
        List<PacketReader> readers = this.getPacketReaders();
        long time = timestampNanos;
        if (readers.contains(this.video)) {
            Result keyFrame = this.video.findKeyFrame(timestampNanos);
            time = (keyFrame != null) ? this.video.getTime(keyFrame) : 0;
            // From here on, nothing can fail anymore
            if (keyFrame != null) this.video.moveTo(keyFrame);
        }
        for (PacketReader reader : readers) {
            if (reader != this.video) reader.moveTo(time);
        }
        return time;
    }

    @Override
    @NotNull
    public List<Chapter> getChapters() throws IOException {
        if (this.storedChapters == null) this.storedChapters = new MovieChapters(this.reader, this.movie, this.tracks.getStartOffset());
        return this.chapters.update(this.storedChapters.read(), this.durationNanos);
    }

    @Override
    public boolean hasMissingChapters() {
        return this.storedChapters != null && !this.storedChapters.isComplete();
    }

    @Override
    public void close() throws IOException {
        this.source.close();
    }

}
