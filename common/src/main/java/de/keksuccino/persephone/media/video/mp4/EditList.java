package de.keksuccino.persephone.media.video.mp4;

import org.jetbrains.annotations.NotNull;
import java.io.IOException;
import java.util.Arrays;

/**
 * Tells which parts of a track get played at which time (Edit List Box, ISO/IEC 14496-12, section 8.6.6). That's how a track starts later than others, how the start of a cut video or the first samples of
 * an audio codec get left out, and where the last sample gets cut off. Files without an edit list play everything from the start on.<br>
 * All times are nanoseconds. The ones of the media belong to the samples, the others are the ones that somebody who plays the video sees.<br><br>
 *
 * Only edits that go forward in the media are supported, so every sample gets played once at most. Lists that jump back play everything between their first and last used sample instead.
 */
final class EditList {

    /** The end of a part that goes on up to the end of the track. */
    static final long NO_END = Long.MAX_VALUE;

    static final int ENTRY_SIZE = 12;
    /** Version 1 of the box has 64-bit times. */
    static final int LARGE_ENTRY_SIZE = 20;
    /** Real files have a handful of edits. */
    private static final int MAX_EDITS = 1000;

    /** Where every part starts and ends in the media. */
    private final long[] starts;
    private final long[] ends;
    /** When every part gets played. */
    private final long[] times;

    private EditList(long @NotNull [] starts, long @NotNull [] ends, long @NotNull [] times) {
        this.starts = starts;
        this.ends = ends;
        this.times = times;
    }

    /**
     * An edit list that plays everything from a time of the media on.
     */
    @NotNull
    static EditList startingAt(long start) {
        return new EditList(new long[]{start}, new long[]{NO_END}, new long[]{0});
    }

    /**
     * Reads the entries of the box.
     *
     * @param table The entries of the box, with {@link #ENTRY_SIZE} or {@link #LARGE_ENTRY_SIZE}.
     * @param movieTimeScale The time scale of the movie. Only the durations of the edits use it.
     * @param timeScale The time scale of the track.
     * @param mediaEnd Where the last sample ends in the media, or {@link #NO_END} if nobody knows it, because more samples can follow in movie fragments.
     * @param endTolerance If the list ends less than this before the last sample does, everything gets played. Always counts as at least one tick of the movie.
     * @return An edit list without edits if the table doesn't play anything. Nearly all methods fail then, so check {@link #isEmpty()} first.
     */
    @NotNull
    static EditList read(@NotNull Table table, long movieTimeScale, long timeScale, long mediaEnd, long endTolerance) throws IOException {
        boolean large = table.getEntrySize() == LARGE_ENTRY_SIZE;
        int size = Math.min(MAX_EDITS, table.size());
        long[] starts = new long[size];
        long[] ends = new long[size];
        long[] times = new long[size];
        int count = 0;
        long movieTicks = 0;
        for (int i = 0; i < size; i++) {
            long duration = large ? table.getLong(i, 0) : (table.getInt(i, 0) & 0xFFFFFFFFL);
            long mediaTime = large ? table.getLong(i, 8) : table.getInt(i, 4);
            int rate = table.getInt(i, large ? 16 : 8);
            boolean last = i == size - 1;
            // Without samples to end at, a duration only tells about the ones that the header of the file knows. 0 at the end means that nobody knows it.
            boolean open = last && (duration == 0 || mediaEnd == NO_END);
            duration = Math.max(0, Math.min(duration, RunTable.MAX_SUM - movieTicks));
            // The time is -1 if nothing gets played for a while. A rate of 0 shows a single picture for a while, which looks the same as waiting for the next one.
            if (mediaTime >= 0 && rate != 0 && (open || duration > 0)) {
                long time = MediaTime.toNanos(movieTicks, movieTimeScale);
                starts[count] = MediaTime.toNanos(mediaTime, timeScale);
                ends[count] = open ? NO_END : starts[count] + MediaTime.toNanos(movieTicks + duration, movieTimeScale) - time;
                times[count++] = time;
            }
            movieTicks += duration;
        }
        if (count == 0) return new EditList(new long[0], new long[0], new long[0]);
        // The movie often has fewer ticks than the track, so all durations are rounded
        long movieTick = MediaTime.toNanos(1, movieTimeScale);
        if (mediaEnd - ends[count - 1] < Math.max(movieTick, endTolerance)) ends[count - 1] = NO_END;
        return merge(starts, ends, times, count, movieTick);
    }

    /**
     * Turns edits that continue where the one before ends into a single one.
     *
     * @param tolerance Differences that are caused by rounding.
     */
    private static EditList merge(long[] starts, long[] ends, long[] times, int count, long tolerance) {
        int merged = 1;
        for (int i = 1; i < count; i++) {
            long gap = starts[i] - ends[merged - 1];
            if (gap < -tolerance) return playAll(starts, ends, times, count);
            if (gap <= tolerance && times[i] - times[merged - 1] <= ends[merged - 1] - starts[merged - 1] + tolerance) {
                ends[merged - 1] = ends[i];
                continue;
            }
            starts[merged] = starts[i];
            ends[merged] = ends[i];
            times[merged++] = times[i];
        }
        return new EditList(Arrays.copyOf(starts, merged), Arrays.copyOf(ends, merged), Arrays.copyOf(times, merged));
    }

    private static EditList playAll(long[] starts, long[] ends, long[] times, int count) {
        long start = Arrays.stream(starts, 0, count).min().orElseThrow();
        long end = Arrays.stream(ends, 0, count).max().orElseThrow();
        return new EditList(new long[]{start}, new long[]{end}, new long[]{times[0]});
    }

    /**
     * Returns the same edit list, but everything gets played earlier.
     */
    @NotNull
    EditList movedBy(long nanos) {
        if (nanos == 0) return this;
        return new EditList(this.starts, this.ends, Arrays.stream(this.times).map(time -> time - nanos).toArray());
    }

    /**
     * If there are no edits, so nothing gets played. Nearly all other methods throw an {@link ArrayIndexOutOfBoundsException} then.
     */
    boolean isEmpty() {
        return this.starts.length == 0;
    }

    /**
     * If nothing gets played at first.
     */
    boolean hasDelay() {
        return this.times[0] > 0;
    }

    /**
     * Where the first played part starts in the media.
     */
    long getStart() {
        return this.starts[0];
    }

    /**
     * Returns the part that a time of the media belongs to. Everything between two parts belongs to the one behind it, and everything behind the last one belongs to that.
     */
    int findPart(long mediaTime) {
        int part = 0;
        while (part < this.ends.length - 1 && mediaTime >= this.ends[part]) part++;
        return part;
    }

    int getPartCount() {
        return this.starts.length;
    }

    /**
     * Where the part starts in the media.
     */
    long getStart(int part) {
        return this.starts[part];
    }

    /**
     * Where the part ends in the media, or {@link #NO_END}.
     */
    long getEnd(int part) {
        return this.ends[part];
    }

    /**
     * When the start of the part gets played.
     */
    long getTime(int part) {
        return this.times[part];
    }

    /**
     * Returns when something gets shown. Everything that is left out in front of a part gets the time when the part starts, so it's never visible. If the first part starts right away, everything in front
     * of it gets its real time below 0 instead.
     */
    long toPlayTime(long mediaTime) {
        int part = this.findPart(mediaTime);
        long offset = mediaTime - this.starts[part];
        return (offset < 0 && this.times[part] > 0) ? this.times[part] : this.times[part] + offset;
    }

    /**
     * Returns the last time of the media that isn't played after the given time. The opposite of {@link #toPlayTime(long)}.
     */
    long toMediaTime(long playTime) {
        int part = 0;
        while (part < this.times.length - 1 && playTime >= this.times[part + 1]) part++;
        long mediaTime = this.starts[part] + playTime - this.times[part];
        // Nothing new gets played behind the end of a part, so its last sample stays
        return Math.min(mediaTime, this.ends[part] - 1);
    }

    /**
     * Returns when everything is over.
     *
     * @param mediaEnd Where the last sample ends in the media.
     */
    long getPlayEnd(long mediaEnd) {
        int last = this.starts.length - 1;
        return this.times[last] + Math.max(0, Math.min(this.ends[last], mediaEnd) - this.starts[last]);
    }

}
