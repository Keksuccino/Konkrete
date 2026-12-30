package de.keksuccino.persephone.media.video.player;

import de.keksuccino.persephone.media.video.container.Chapter;
import de.keksuccino.persephone.media.video.container.ChapterList;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.List;

/**
 * Knows the chapters of a {@link PlaybackEngine}, which one plays right now, and where the buttons for the next and the previous one lead to. All times are microseconds of the video.<br>
 * Not thread-safe, the engine guards it with its lock. {@link #update(long)} gets called all the time while the video plays, so it only looks at two numbers as long as the chapter stays the same.
 */
final class ChapterTracker {

    /** Going back within this time after the start of a chapter leads to the chapter before. Later, it leads to the start of the current one. */
    static final long RESTART_TIME = 3_000_000L;
    /** What {@link #findNext(long)} returns if there is no chapter. */
    static final long NOT_FOUND = -1L;
    private static final long NANOS_PER_MICRO = 1000L;

    private final ChapterList list = new ChapterList();
    private List<Chapter> fileChapters = List.of();
    /** The ones of the developer, which replace the ones of the file. NULL if there are none. */
    @Nullable
    private List<Chapter> ownChapters;
    private long duration;
    private List<Chapter> chapters = List.of();
    /** When every chapter starts. Rounded down, so the time of a jump to a chapter always belongs to that chapter. */
    private long[] starts = new long[0];
    @Nullable
    private Chapter current;
    /** The current chapter can't change as long as the time is in this range. */
    private long checkedFrom;
    private long checkedUntil;

    void setFileChapters(@NotNull List<Chapter> chapters) {
        this.fileChapters = chapters;
        this.arrange();
    }

    /**
     * @param chapters Replaces the chapters of the file, or NULL to use these again.
     */
    void setOwnChapters(@Nullable List<Chapter> chapters) {
        this.ownChapters = chapters;
        this.arrange();
    }

    /**
     * @param duration 0 or less if nobody knows it.
     */
    void setDuration(long duration) {
        this.duration = duration;
        this.arrange();
    }

    private void arrange() {
        List<Chapter> chapters = this.list.update((this.ownChapters != null) ? this.ownChapters : this.fileChapters, this.duration * NANOS_PER_MICRO);
        if (chapters == this.chapters) return;
        this.chapters = chapters;
        this.starts = chapters.stream().mapToLong(chapter -> chapter.startNanos() / NANOS_PER_MICRO).toArray();
        // Makes the next update look again
        this.checkedUntil = this.checkedFrom;
    }

    @NotNull
    List<Chapter> getAll() {
        return this.chapters;
    }

    /**
     * Returns NULL if the time of the last {@link #update(long)} doesn't belong to a chapter.
     */
    @Nullable
    Chapter getCurrent() {
        return this.current;
    }

    /**
     * If {@link #update(long)} has something to do. That's never the case for videos without chapters.
     */
    boolean isActive() {
        return !this.chapters.isEmpty() || (this.current != null);
    }

    /**
     * Finds the chapter that plays at a time.
     *
     * @return If it's another one than before.
     */
    boolean update(long time) {
        if ((time >= this.checkedFrom) && (time < this.checkedUntil)) return false;
        int next = this.countStarted(time);
        Chapter chapter = this.findRunning(next - 1, time);
        this.checkedFrom = time;
        this.checkedUntil = (next < this.starts.length) ? this.starts[next] : Long.MAX_VALUE;
        if (chapter != null) this.checkedUntil = Math.min(this.checkedUntil, getEnd(chapter));
        boolean changed = !isSame(chapter, this.current);
        this.current = chapter;
        return changed;
    }

    /**
     * Returns the innermost chapter that isn't over yet, or NULL if there is none.
     *
     * @param last Index of the last chapter that started already.
     */
    @Nullable
    private Chapter findRunning(int last, long time) {
        for (int i = last; i >= 0; i--) {
            Chapter chapter = this.chapters.get(i);
            if (getEnd(chapter) > time) return chapter;
            // Everything in front of an outermost chapter ends before it starts
            if (chapter.level() == 0) return null;
        }
        return null;
    }

    private static long getEnd(@NotNull Chapter chapter) {
        return chapter.endNanos() / NANOS_PER_MICRO;
    }

    /**
     * The end doesn't count, because the one of the last chapter can still change when the exact duration of the video gets known.
     */
    private static boolean isSame(@Nullable Chapter first, @Nullable Chapter second) {
        if ((first == null) || (second == null)) return first == second;
        return (first.startNanos() == second.startNanos()) && (first.level() == second.level()) && (first.type() == second.type()) && first.names().equals(second.names());
    }

    /**
     * How many chapters start at the time or before it.
     */
    private int countStarted(long time) {
        int low = 0;
        int high = this.starts.length;
        while (low < high) {
            int middle = (low + high) >>> 1;
            if (this.starts[middle] <= time) {
                low = middle + 1;
            } else {
                high = middle;
            }
        }
        return low;
    }

    /**
     * Returns when the first chapter after the time starts, or {@link #NOT_FOUND}.
     */
    long findNext(long time) {
        int next = this.countStarted(time);
        return (next < this.starts.length) ? this.starts[next] : NOT_FOUND;
    }

    /**
     * Returns the start of the current chapter, or of the one before if the current one only just started, see {@link #RESTART_TIME}. In front of the first chapter, it's the start of the video.
     */
    long findPrevious(long time) {
        int index = this.countStarted(time) - 1;
        if (index < 0) return 0L;
        long start = this.starts[index];
        if ((time - start) > RESTART_TIME) return start;
        // The first chapter inside of another one can start together with it
        while ((index >= 0) && (this.starts[index] == start)) index--;
        return (index >= 0) ? this.starts[index] : 0L;
    }

}
