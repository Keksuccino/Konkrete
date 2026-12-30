package de.keksuccino.persephone.media.video.mp4;

import de.keksuccino.persephone.media.video.container.TrackType;
import de.keksuccino.persephone.media.video.mp4.SampleSearch.Result;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;

/**
 * The part of the {@link SampleSearch} for samples in movie fragments. An index of the file helps to find the right fragment, but it also works without one, by jumping around in the file. Unfinished
 * downloads only get read as far as needed.
 */
final class FragmentSearch {

    static final long NOT_FOUND = -1;

    /** Going from fragment to fragment is as fast as jumping around if the searched part of the file is smaller than this. */
    private static final int MIN_SEARCH_SIZE = 256 * 1024;
    private static final int MIN_JUMPED_FRAGMENTS = 4;
    private static final long MAX_STEP = MediaTime.MAX_NANOS / 4;
    /** How far apart samples of different tracks that are next to each other in the file can be. Real files stay far below it. */
    private static final long MAX_TRACK_DISTANCE = 10 * MediaTime.NANOS_PER_SECOND;
    /** Files without any key frame would have to get read completely to find the first one. */
    private static final int MAX_FRAGMENTS_BEFORE_KEY_FRAME = 64;
    /** How many fragments at the start of a file can have the subtitles for all of it. */
    private static final int MAX_START_FRAGMENTS = 4;
    /**
     * How far before a time subtitles get searched that are still visible. Good files have samples without text between two subtitles, so the first fragment before the time already has one. Others
     * only have a sample now and then.
     */
    private static final long MAX_SUBTITLE_DURATION = 120 * MediaTime.NANOS_PER_SECOND;

    private final BoxReader reader;
    private final Movie movie;
    private final MediaTrack track;
    private final FragmentFinder finder;
    private final FragmentReader fragment;

    /** The first movie fragment, or {@link #NOT_FOUND} if there is none. */
    private long first = NOT_FOUND;
    private boolean firstSearched;
    /** If the fragments tell their time. Otherwise, it's the sum of all durations before, so nobody can jump into the middle of the file. */
    private boolean timed;
    /** About the largest distance between two fragments that was seen so far. */
    private long fragmentSize;
    @Nullable
    private FragmentIndex index;
    private boolean indexSearched;
    /** Only for files without times: the fragments and the times they start at, as far as somebody went through them. */
    private final Checkpoints knownFragments = new Checkpoints(1);

    // What the current search found out besides its result
    /** End of the last sample that isn't behind the wanted time. */
    private long end;
    /** If there can be samples of the track behind the place where the search stopped. */
    private boolean stoppedEarly;

    FragmentSearch(@NotNull BoxReader reader, @NotNull Movie movie, @NotNull MediaTrack track, @NotNull FragmentFinder finder) {
        this.reader = reader;
        this.movie = movie;
        this.track = track;
        this.finder = finder;
        this.fragment = new FragmentReader(reader, movie, track.getBox().getNumber());
    }

    /**
     * See {@link SampleSearch#find(long)}.
     *
     * @return NULL if there is no such sample.
     */
    @Nullable
    Result find(long time) throws IOException {
        return this.hasFragments() ? this.search(time, false) : null;
    }

    /**
     * Returns when the last sample ends, or {@link #NOT_FOUND} if there is none.
     */
    long findEnd() throws IOException {
        if (this.hasFragments()) this.search(Long.MAX_VALUE, true);
        return this.hasFragments() ? this.end : NOT_FOUND;
    }

    /**
     * See {@link SampleSearch#findFirst()}.
     */
    @Nullable
    Result findFirst() throws IOException {
        if (!this.hasFragments()) return null;
        Result first = null;
        long time = this.getStartTime();
        long next = this.first;
        for (int i = 0; i < MAX_FRAGMENTS_BEFORE_KEY_FRAME && next != NOT_FOUND; i++) {
            this.fragment.open(next, time);
            while (this.fragment.next()) {
                if (!this.isPlayable()) continue;
                Result sample = new Result(SamplePosition.inFragment(next, time, this.fragment.getIndex()), this.fragment.getTime());
                if (this.isKeyFrame()) return sample;
                if (first == null) first = sample;
            }
            time = this.fragment.getNextTime();
            next = this.findBehind(this.fragment.getEnd(), this.track.getType() == TrackType.AUDIO);
        }
        return first;
    }

    /**
     * Returns the first movie fragment at the position or behind it, or {@link #NOT_FOUND}.
     *
     * @param withoutWaiting If only the part that is already downloaded gets searched.
     */
    private long findBehind(long position, boolean withoutWaiting) throws IOException {
        return this.finder.findNext(position, withoutWaiting ? this.reader.getAvailableEnd(position) : Long.MAX_VALUE);
    }

    private boolean hasFragments() throws IOException {
        if (!this.firstSearched) {
            long first = this.finder.findNext(this.movie.getFirstFragment());
            this.timed = first != NOT_FOUND && this.finder.readTime(first) != FragmentFinder.NOT_FOUND;
            if (first != NOT_FOUND) this.knownFragments.add(0, first, this.getStartTime());
            long second = (first != NOT_FOUND) ? this.findNextFragment(first, this.reader.getAvailableEnd(first)) : NOT_FOUND;
            if (second != NOT_FOUND) this.fragmentSize = second - first;
            this.first = first;
            this.firstSearched = true;
        }
        return this.first != NOT_FOUND;
    }

    /**
     * When the first sample in the movie fragments gets decoded if the fragment doesn't tell it: right behind the ones in the header of the file.
     */
    private long getStartTime() throws IOException {
        SampleTable samples = this.track.getSamples();
        return samples.getDecodingTime(samples.getCount());
    }

    /**
     * Skips samples that can't get played.
     */
    private boolean isPlayable() throws IOException {
        if (this.track.isPlayable(this.fragment.getPosition(), this.fragment.getSize(), this.fragment.getDescription())) return true;
        this.fragment.skipConstantRun();
        return false;
    }

    /**
     * If decoding can start at the current sample. Audio without a duration can have a wrong time, and only the sample before it tells the right one, see {@link PacketReader}.
     */
    private boolean isKeyFrame() throws IOException {
        if (this.track.getType() == TrackType.AUDIO && this.fragment.getDuration() == 0) return false;
        return this.track.isKeyFrame(this.fragment.isKeyFrame(), this.fragment.getPosition(), this.fragment.getSize());
    }

    /**
     * @param onlyEnd If only {@link #end} is needed. Then it doesn't matter if there is a sample where decoding can start.
     */
    @Nullable
    private Result search(long time, boolean onlyEnd) throws IOException {
        this.end = NOT_FOUND;
        this.stoppedEarly = false;
        long limit = Long.MAX_VALUE;
        long nanos = this.track.toNanos(time);
        long step = MediaTime.NANOS_PER_SECOND;
        while (true) {
            int known = this.timed ? 0 : this.findKnownFragment(time, limit);
            long start = this.timed ? this.findFragment(nanos, limit) : this.knownFragments.getStart(known);
            Result result = this.walk(start, known, limit, time, false);
            if (onlyEnd ? this.end != NOT_FOUND : result != null) return result;
            if (!onlyEnd && this.track.isSubtitles()) {
                if (start <= this.first) return new Result(SamplePosition.inFragment(this.first, this.getStartTime(), 0), time);
                if (this.timed && nanos < this.track.toNanos(time) - MAX_SUBTITLE_DURATION) return this.findDistantSubtitles(start, time);
            }
            if (start <= this.first) break;
            // Not every fragment has a key frame, so go back in steps that get larger and larger
            limit = start;
            nanos = Math.max(-MediaTime.MAX_NANOS, Math.min(nanos, this.finder.readTime(start)) - step);
            step = Math.min(step * 2, MAX_STEP);
        }
        // Some files store one track behind the other. The times next to each other in the file don't help then.
        return this.stoppedEarly ? this.walk(this.first, 0, Long.MAX_VALUE, time, true) : null;
    }

    /**
     * Ends the search for subtitles that nobody has found close to the time. Normally that means that there are none, so it's enough to start reading at the time. But some files have all subtitles
     * together in their first fragments.
     *
     * @param nearest The movie fragment where the search stopped.
     */
    private Result findDistantSubtitles(long nearest, long time) throws IOException {
        long next = this.first;
        for (int i = 0; i < MAX_START_FRAGMENTS && next != NOT_FOUND && next < nearest; i++) {
            this.fragment.open(next, this.getStartTime());
            Result last = null;
            while (this.fragment.next()) {
                if (!this.isPlayable()) continue;
                // The samples in front of the last one are enough if the fragment goes on behind the time
                boolean reached = this.fragment.getTime() + this.fragment.getDuration() > time;
                if (last == null || this.fragment.getTime() <= time) last = new Result(SamplePosition.inFragment(next, this.getStartTime(), this.fragment.getIndex()), this.fragment.getTime());
                if (reached) return last;
            }
            next = this.finder.findNext(this.fragment.getEnd());
        }
        return new Result(SamplePosition.inFragment(nearest, 0, 0), time);
    }

    /**
     * Returns the checkpoint for a time, for files without times.
     */
    private int findKnownFragment(long time, long limit) {
        return Math.max(0, Math.min(this.knownFragments.findByValue(time), this.knownFragments.findByStart(limit - 1)));
    }

    /**
     * Returns a movie fragment at or before the time that is close to it, or the first one if there is none.
     *
     * @param nanos In nanoseconds of the media.
     * @param limit The fragment has to be in front of this position.
     */
    private long findFragment(long nanos, long limit) throws IOException {
        long from = this.first;
        long to = Math.min(limit, this.reader.getAvailableEnd(from));
        FragmentIndex index = this.getIndex();
        int entry = (index != null) ? index.find(nanos) : -1;
        long position = (entry >= 0) ? index.getPosition(entry) : NOT_FOUND;
        // The index can be wrong, or it doesn't even belong to this file
        if (position > from && position < limit) {
            long fragment = this.finder.findNext(position);
            if (fragment != NOT_FOUND && fragment < limit && this.startsBefore(fragment, nanos)) {
                from = fragment;
                to = Math.min(to, index.getPosition(entry + 1));
            }
        }
        // Without a known end, there is no middle
        if (to == Long.MAX_VALUE) return from;
        while (to - from > MIN_SEARCH_SIZE) {
            // Finding a fragment in the middle means to read a large part of another one. So if there are only a few left, it's faster to go through them.
            boolean single = to - from < this.fragmentSize * MIN_JUMPED_FRAGMENTS;
            long middle = (from + to) >>> 1;
            long fragment = this.finder.findTimed(single ? this.findNextFragment(from, to) : this.finder.scan(middle, to), to);
            if (single && fragment == NOT_FOUND) return from;
            if (fragment != NOT_FOUND) this.fragmentSize = Math.max(this.fragmentSize, fragment - (single ? from : middle));
            if (fragment != NOT_FOUND && this.startsBefore(fragment, nanos)) {
                from = fragment;
            } else {
                to = single ? fragment : middle;
            }
        }
        return from;
    }

    private boolean startsBefore(long fragment, long nanos) throws IOException {
        long time = this.finder.readTime(fragment);
        return time != FragmentFinder.NOT_FOUND && time <= nanos;
    }

    private long findNextFragment(long fragment, long limit) throws IOException {
        return this.reader.readBox(fragment, this.reader.getEnd()) ? this.finder.findNext(this.reader.getDataEnd(), limit) : NOT_FOUND;
    }

    /**
     * The index can be at the end of the file, so it can't get used as long as the end isn't downloaded. Searching works without it too.
     */
    @Nullable
    private FragmentIndex getIndex() throws IOException {
        if (this.indexSearched) return this.index;
        for (long position = this.movie.getFirstFragment(); this.index == null && this.reader.readChild(position, this.first); position = this.reader.getDataEnd()) {
            if (this.reader.getType() == BoxTypes.SIDX) this.index = FragmentIndex.readSegments(this.reader);
        }
        long end = this.reader.getEnd();
        if (this.index == null && (end == Long.MAX_VALUE || this.reader.getAvailableEnd(this.first) < end)) return null;
        if (this.index == null) this.index = FragmentIndex.readRandomAccess(this.reader, this.track.getBox());
        this.indexSearched = true;
        return this.index;
    }

    /**
     * Goes through the samples from a movie fragment on until the time or the limit is reached. All supported codecs store their samples in the order they get shown.<br>
     * A key frame can be hidden. Its own time is right behind the picture before it, but nothing after that picture is visible until the next sample that isn't hidden. So that's the one that has to
     * be at or before the time, and it can be behind the limit.<br>
     * Subtitles can start at any sample, and the next one can be far away. So for them, it stops where the download ends, and everything behind that gets read later. It's the same for audio that starts
     * late.
     *
     * @param known Number of the checkpoint that the fragment belongs to. Only matters for files without times.
     * @param complete If other tracks that are much later are no reason to stop.
     */
    @Nullable
    private Result walk(long start, int known, long limit, long time, boolean complete) throws IOException {
        Result result = null;
        // The last key frame, as long as nothing visible came with it or after it
        SamplePosition hidden = null;
        long position = start;
        long fragmentTime = this.knownFragments.getValue(known);
        int number = this.knownFragments.getEntry(known);
        while (position != NOT_FOUND && (position < limit || hidden != null)) {
            if (!this.timed) this.knownFragments.add(number++, position, fragmentTime);
            this.fragment.open(position, fragmentTime);
            boolean empty = true;
            while (this.fragment.next()) {
                empty = false;
                long sampleTime = this.fragment.getTime();
                if (sampleTime > time) return result;
                if (!this.isPlayable()) continue;
                if (this.isKeyFrame()) hidden = SamplePosition.inFragment(position, fragmentTime, this.fragment.getIndex());
                if (hidden != null && !this.track.isHidden(this.fragment.getPosition(), this.fragment.getSize())) {
                    result = new Result(hidden, sampleTime);
                    hidden = null;
                }
                this.end = Math.max(this.end, sampleTime + this.fragment.getDuration());
                // The next sample normally can't be before the time anymore, so there is no need to wait until it's downloaded. If it still is, because the times are uneven, an earlier key frame is fine too.
                if (sampleTime + this.fragment.getDuration() > time) return result;
            }
            if (empty && !complete && this.finder.readTime(position) > this.track.toNanos(time) + MAX_TRACK_DISTANCE) {
                this.stoppedEarly = true;
                return result;
            }
            fragmentTime = this.fragment.getNextTime();
            position = this.findBehind(this.fragment.getEnd(), this.track.isSubtitles() || (complete && this.track.getType() == TrackType.AUDIO));
        }
        return result;
    }

}
