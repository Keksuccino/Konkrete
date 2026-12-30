package de.keksuccino.persephone.media.video.mp4;

import de.keksuccino.persephone.media.video.container.Chapter;
import de.keksuccino.persephone.media.video.container.ChapterList;
import de.keksuccino.persephone.media.video.container.ChapterType;
import org.jetbrains.annotations.NotNull;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Finds the chapters of an MP4 file. There are two ways to store them, and many files use both:
 * <ul>
 *     <li>Text tracks, see {@link ChapterTrack}. They also know where a chapter ends, and there can be one for every language.</li>
 *     <li>A list in the header of the file (the chpl box), which the software of Nero introduced. There is no specification for it. It only has the start and the name of every chapter.</li>
 * </ul>
 * If both say the same, the tracks are better, because they know more. But some programs lose something when they write the track: the first chapter always starts at 0 there, even if it starts later
 * in the video, and chapters without a name are missing. The list is right in these files. So as soon as they contradict each other, the one with more chapters counts, or the list if both have the
 * same number.<br><br>
 *
 * Chapters in movie fragments aren't read. Finding them would mean to go through the whole file, and files like that have the list.
 */
final class MovieChapters {

    /** Tracks and the list have different units of time, so the same chapter can have slightly different times. */
    private static final long TIME_TOLERANCE_NANOS = 100_000_000L;
    /** The times of the list have units of 100 nanoseconds. */
    private static final long NANOS_PER_LIST_TICK = 100;
    /** Time and length of the name. The name follows. */
    private static final int LIST_ENTRY_SIZE = 9;
    private static final int MAX_LIST_SIZE = ChapterList.MAX_CHAPTERS * (LIST_ENTRY_SIZE + 255);

    /** The chapters of the list, sorted by their start. */
    private final List<Chapter> list;
    /** The first one decides which chapters there are, the others only have names in more languages. Empty if the list is better. */
    private final List<ChapterTrack> tracks = new ArrayList<>();
    /** If the list has a name for every chapter of the first track. */
    private final boolean matching;
    private boolean complete;
    private List<Chapter> chapters = List.of();

    /**
     * Only reads what is in the header of the file. If its end isn't downloaded yet, this waits for it, but playing the video needs all of it anyway.
     *
     * @param startOffset See {@link MediaTracks#getStartOffset()}.
     */
    MovieChapters(@NotNull BoxReader reader, @NotNull Movie movie, long startOffset) throws IOException {
        this.list = readList(reader, movie, startOffset);
        // For all tracks together. A small broken file can have hundreds of tracks whose samples are all in the same place, but every name needs its own memory
        int space = ChapterList.MAX_CHAPTERS;
        for (TrackBox box : movie.getChapterTracks()) {
            if (space == 0 || !ChapterTrack.isSupported(box)) continue;
            ChapterTrack track = new ChapterTrack(reader, movie, box, startOffset, space);
            if (track.size() == 0) continue;
            this.tracks.add(track);
            space -= track.size();
        }
        this.matching = !this.tracks.isEmpty() && this.isMatching(this.tracks.get(0));
        if (!this.matching && !this.tracks.isEmpty() && this.list.size() >= this.tracks.get(0).size()) this.tracks.clear();
    }

    private static List<Chapter> readList(BoxReader reader, Movie movie, long startOffset) throws IOException {
        List<Chapter> chapters = new ArrayList<>();
        long position = movie.getChapterListPosition();
        byte[] data = (position >= 0) ? reader.readBytes(position, (int) Math.min(MAX_LIST_SIZE, movie.getChapterListEnd() - position)) : null;
        // Version and flags, then 4 unused bytes that only version 1 has, and then the number of chapters
        int start = (data != null && data.length > 0 && data[0] == 0) ? 5 : 9;
        if (data == null || data.length < start) return chapters;
        int count = data[start - 1] & 0xFF;
        long lastStart = Long.MIN_VALUE;
        for (int entry = start; entry <= data.length - LIST_ENTRY_SIZE && chapters.size() < ChapterList.MAX_CHAPTERS; ) {
            long ticks = BoxReader.getLong(data, entry);
            int nameSize = Math.min(data[entry + LIST_ENTRY_SIZE - 1] & 0xFF, data.length - entry - LIST_ENTRY_SIZE);
            // A single byte can't count more than 255 chapters, but some programs write all of them anyway. Everything else behind the last one is no chapter
            if (chapters.size() >= count && ticks <= lastStart) break;
            String name = new String(data, entry + LIST_ENTRY_SIZE, nameSize, StandardCharsets.UTF_8);
            // Names with more than 255 bytes can end in the middle of a character
            if (name.endsWith("\uFFFD")) name = name.substring(0, name.length() - 1);
            if (ticks >= 0 && ticks <= MediaTime.MAX_NANOS / NANOS_PER_LIST_TICK) {
                chapters.add(new Chapter(0, 0, ticks * NANOS_PER_LIST_TICK - startOffset, Chapter.UNKNOWN_END, ChapterType.CONTENT, List.of(new Chapter.Name(name, null))));
            }
            lastStart = ticks;
            entry += LIST_ENTRY_SIZE + nameSize;
        }
        chapters.sort(Comparator.comparingLong(Chapter::startNanos));
        return chapters;
    }

    /**
     * If a track has the same chapters as the list.
     */
    private boolean isMatching(ChapterTrack track) {
        if (track.size() != this.list.size()) return false;
        for (int i = 0; i < track.size(); i++) {
            if (Math.abs(track.getStart(i) - this.list.get(i).startNanos()) > TIME_TOLERANCE_NANOS) return false;
        }
        return true;
    }

    /**
     * Returns the chapters like they are in the file, so {@link ChapterList} still has to bring them in order. Some names can be missing as long as {@link #isComplete()} isn't true.
     */
    @NotNull
    List<Chapter> read() throws IOException {
        if (this.complete) return this.chapters;
        boolean complete = true;
        for (ChapterTrack track : this.tracks) complete &= track.readNames();
        this.chapters = this.tracks.isEmpty() ? this.list : this.joinTracks();
        this.complete = complete;
        return this.chapters;
    }

    private List<Chapter> joinTracks() {
        ChapterTrack first = this.tracks.get(0);
        List<Chapter> chapters = new ArrayList<>(first.size());
        for (int i = 0; i < first.size(); i++) {
            List<Chapter.Name> names = new ArrayList<>(this.tracks.size());
            for (ChapterTrack track : this.tracks) {
                int index = (track == first) ? i : track.find(first.getStart(i), TIME_TOLERANCE_NANOS);
                String name = (index >= 0) ? track.getName(index) : "";
                if (!name.isEmpty()) names.add(new Chapter.Name(name, track.getLanguage()));
            }
            // The list is in the header, so its names are there while the ones of the track still get downloaded
            if (names.isEmpty() && this.matching) names.addAll(this.list.get(i).names());
            chapters.add(new Chapter(0, 0, first.getStart(i), first.getEnd(i), ChapterType.CONTENT, names));
        }
        return chapters;
    }

    /**
     * If the last {@link #read()} found everything. Otherwise, the rest isn't downloaded yet.
     */
    boolean isComplete() {
        return this.complete;
    }

}
