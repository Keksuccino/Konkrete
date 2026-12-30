package de.keksuccino.persephone.media.video.mp4;

import de.keksuccino.persephone.media.video.VideoFormatException;
import de.keksuccino.persephone.media.video.VideoFormatException.Problem;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The Movie Box (moov, ISO/IEC 14496-12, section 8.2.1), which is the header of an MP4 file. It can be at the start or at the end of the file. If it's at the start, a video can start to play while the
 * rest of it still gets downloaded.<br>
 * Only the places of the large tables get remembered, nothing of their content is read here.
 */
final class Movie {

    private static final int NOT_FOUND = -1;
    /** Broken files can claim to have millions of tracks, and every one of them needs memory. */
    private static final int MAX_TRACKS = 1000;
    private static final long DEFAULT_TIME_SCALE = 1000;

    private final BoxReader reader;
    private final List<TrackBox> tracks = new ArrayList<>();
    private final List<TrackBox> chapterTracks = new ArrayList<>();
    private long chapterListPosition = NOT_FOUND;
    private long chapterListEnd = NOT_FOUND;
    private final Map<Long, FragmentDefaults> fragmentDefaults = new HashMap<>();
    private long timeScale = DEFAULT_TIME_SCALE;
    private boolean fragmented;
    private long fragmentedDuration;
    private long firstFragment = NOT_FOUND;

    /**
     * @throws VideoFormatException If the file isn't an MP4 file or has no header.
     */
    Movie(@NotNull BoxReader reader) throws IOException {
        this.reader = reader;
        this.findMovie();
        this.readMovie(reader.getDataPosition(), reader.getDataEnd());
    }

    /**
     * Goes from box to box until the reader is at the movie.
     */
    private void findMovie() throws IOException {
        long position = 0;
        boolean image = false;
        while (this.reader.readBox(position, this.reader.getEnd())) {
            int type = this.reader.getType();
            if (position == 0 && !BoxTypes.isTopLevel(type)) throw new VideoFormatException(Problem.CONTAINER);
            if (type == BoxTypes.MOOV) {
                if (!this.isComplete(this.reader.getDataEnd())) throw new VideoFormatException(Problem.BROKEN_DATA, "movie header is cut off");
                if (this.firstFragment == NOT_FOUND) this.firstFragment = this.reader.getDataEnd();
                return;
            }
            if (type == BoxTypes.MOOF && this.firstFragment == NOT_FOUND) this.firstFragment = position;
            image |= type == BoxTypes.META;
            position = this.reader.getDataEnd();
        }
        // Images like HEIF and AVIF have the same structure, but no movie
        throw (position == 0 || image) ? new VideoFormatException(Problem.CONTAINER) : new VideoFormatException(Problem.BROKEN_DATA, "no movie header");
    }

    /**
     * If the file is long enough. Without a known size, that waits for the end of the box. Nothing can get played before that anyway, because all samples are behind the header or got downloaded already.
     */
    private boolean isComplete(long end) throws IOException {
        if (this.reader.getEnd() != Long.MAX_VALUE) return end <= this.reader.getEnd();
        long position = this.reader.getDataPosition();
        return position == end || this.reader.read(end - 1, new byte[1], 0, 1) == 1;
    }

    private void readMovie(long position, long end) throws IOException {
        long next;
        for (long child = position; this.reader.readChild(child, end); child = next) {
            next = this.reader.getDataEnd();
            switch (this.reader.getType()) {
                case BoxTypes.MVHD -> this.readHeader();
                case BoxTypes.TRAK -> {
                    if (this.tracks.size() < MAX_TRACKS) this.tracks.add(TrackBox.read(this.reader));
                }
                case BoxTypes.MVEX -> this.readFragmentDefaults(this.reader.getDataPosition(), next);
                case BoxTypes.UDTA -> this.findChapterList(this.reader.getDataPosition(), next);
                default -> {
                }
            }
        }
        // In the order in which the other tracks name them
        Set<Long> chapters = new LinkedHashSet<>();
        for (TrackBox track : this.tracks) chapters.addAll(track.getChapterTracks());
        for (long number : chapters) {
            TrackBox track = this.findTrack(number);
            if (track != null) this.chapterTracks.add(track);
        }
        this.tracks.removeIf(track -> track.getType() == null || track.isAuxiliary() || chapters.contains(track.getNumber()));
        Set<Long> forced = new HashSet<>();
        Map<Integer, Integer> groupSizes = new HashMap<>();
        for (TrackBox track : this.tracks) {
            forced.addAll(track.getForcedTracks());
            groupSizes.merge(track.getAlternateGroup(), 1, Integer::sum);
        }
        for (TrackBox track : this.tracks) track.setRelations(track.getAlternateGroup() != 0 && groupSizes.get(track.getAlternateGroup()) > 1, forced.contains(track.getNumber()));
    }

    /**
     * The user data (section 8.10.1) can have a list of chapters. It isn't a part of any specification, but many programs write it.
     */
    private void findChapterList(long position, long end) throws IOException {
        for (long child = position; this.reader.readChild(child, end); child = this.reader.getDataEnd()) {
            if (this.reader.getType() != BoxTypes.CHPL) continue;
            this.chapterListPosition = this.reader.getDataPosition();
            this.chapterListEnd = this.reader.getDataEnd();
        }
    }

    /**
     * Section 8.2.2.
     */
    private void readHeader() throws IOException {
        if (!this.reader.loadData(24)) return;
        long timeScale = this.reader.getUnsignedInt((this.reader.getByte(0) == 1) ? 20 : 12);
        if (timeScale > 0) this.timeScale = timeScale;
    }

    /**
     * Sections 8.8.1 to 8.8.3.
     */
    private void readFragmentDefaults(long position, long end) throws IOException {
        this.fragmented = true;
        for (long child = position; this.reader.readChild(child, end); child = this.reader.getDataEnd()) {
            switch (this.reader.getType()) {
                case BoxTypes.TREX -> {
                    if (this.reader.loadData(FragmentDefaults.BOX_SIZE) && this.fragmentDefaults.size() < MAX_TRACKS) this.fragmentDefaults.put(this.reader.getUnsignedInt(4), FragmentDefaults.read(this.reader));
                }
                case BoxTypes.MEHD -> {
                    if (this.reader.loadData(12) && this.reader.getByte(0) == 1) {
                        this.fragmentedDuration = Math.max(0, this.reader.getLong(4));
                    } else if (this.reader.loadData(8)) {
                        this.fragmentedDuration = this.reader.getUnsignedInt(4);
                    }
                }
                default -> {
                }
            }
        }
    }

    /**
     * The video, audio and subtitle tracks, without the ones that only are there for other tracks.
     */
    @NotNull
    List<TrackBox> getTracks() {
        return this.tracks;
    }

    /**
     * Returns the track with this number, or NULL if {@link #getTracks()} doesn't have it. That's also the case for tracks of the file that are no video, audio or subtitles, or that only are there
     * for other tracks.
     *
     * @param number The number that the track has in the file, see {@link TrackBox#getNumber()}. It's no index in the list.
     */
    @Nullable
    TrackBox findTrack(long number) {
        for (TrackBox track : this.tracks) {
            if (track.getNumber() == number) return track;
        }
        return null;
    }

    /**
     * The tracks that contain the chapters of other tracks. They can be text or pictures, and there can be one for every language.
     */
    @NotNull
    List<TrackBox> getChapterTracks() {
        return this.chapterTracks;
    }

    /**
     * Where the content of the box with the list of chapters starts, or -1 if there is none, see {@link MovieChapters}.
     */
    long getChapterListPosition() {
        return this.chapterListPosition;
    }

    long getChapterListEnd() {
        return this.chapterListEnd;
    }

    /**
     * Ticks per second for the durations in edit lists.
     */
    long getTimeScale() {
        return this.timeScale;
    }

    /**
     * If there are more samples in movie fragments behind the ones that the tracks know.
     */
    boolean isFragmented() {
        return this.fragmented;
    }

    /**
     * Where the first box is that can be a movie fragment.
     */
    long getFirstFragment() {
        return this.firstFragment;
    }

    /**
     * How long a fragmented video is, in nanoseconds. 0 if the header doesn't tell it.
     */
    long getFragmentedDurationNanos() {
        return MediaTime.toNanos(this.fragmentedDuration, this.timeScale);
    }

    @NotNull
    FragmentDefaults getFragmentDefaults(long track) {
        return this.fragmentDefaults.getOrDefault(track, FragmentDefaults.NONE);
    }

}
