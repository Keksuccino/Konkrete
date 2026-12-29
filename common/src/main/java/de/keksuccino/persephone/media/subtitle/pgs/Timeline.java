package de.keksuccino.persephone.media.subtitle.pgs;

import org.jetbrains.annotations.NotNull;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

/**
 * All known display sets of a track in the order of their times.
 */
final class Timeline {

    private DisplaySet[] sets;
    private int count;

    /**
     * For packets that come one by one, see {@link #add}.
     */
    Timeline() {
        this.sets = new DisplaySet[256];
    }

    /**
     * For a complete track in the order of its file.
     */
    Timeline(@NotNull List<DisplaySet> sets) {
        this.sets = sets.toArray(new DisplaySet[0]);
        this.count = this.sets.length;
        // Keeps the order of the file for equal times
        Arrays.sort(this.sets, Comparator.comparingLong(set -> set.time));
    }

    int size() {
        return this.count;
    }

    @NotNull
    DisplaySet get(int index) {
        return this.sets[index];
    }

    /**
     * Adds a display set of a video file, no matter in which order they come.
     *
     * @return Its index, or -1 if it's there already.
     */
    int add(@NotNull DisplaySet set) {
        int index = this.find(set.time) + 1;
        for (int i = index - 1; i >= 0 && this.sets[i].time == set.time; i--) {
            if (this.sets[i].isSame(set)) return -1;
        }
        while (index > 0 && isBefore(set, this.sets[index - 1])) index--;
        if (this.count == this.sets.length) this.sets = Arrays.copyOf(this.sets, Math.max(16, this.count * 2));
        System.arraycopy(this.sets, index, this.sets, index + 1, this.count - index);
        this.sets[index] = set;
        this.count++;
        return index;
    }

    /**
     * Video files only have milliseconds, so the end of a text and the start of the next one can have the same time. Then this tells if a new display set belongs in front of one that is there already. The numbers can start again with
     * an epoch, so they only count if nothing else tells the order. Packets that don't start with a composition stay in the order in which they came.
     */
    private static boolean isBefore(DisplaySet set, DisplaySet other) {
        if (set.time != other.time || set.number < 0 || other.number < 0) return false;
        boolean independent = set.state != Composition.NORMAL;
        boolean otherIndependent = other.state != Composition.NORMAL;
        return (independent == otherIndependent) ? set.number < other.number : otherIndependent;
    }

    /**
     * Returns the last display set that starts at the time or before it, or -1 if there is none.
     */
    int find(long time) {
        // Playing mostly adds and needs the last ones
        if (this.count == 0 || this.sets[this.count - 1].time <= time) return this.count - 1;
        int low = 0;
        int high = this.count - 1;
        while (low < high) {
            int middle = (low + high) >>> 1;
            if (this.sets[middle].time <= time) {
                low = middle + 1;
            } else {
                high = middle;
            }
        }
        return low - 1;
    }

    /**
     * Goes back to the last display set that has at least the given state, see {@link Composition}. Returns the first one of the track if there is none.
     */
    int findState(int index, int state) {
        while (index > 0 && this.sets[index].state < state) index--;
        return index;
    }

    /**
     * Removes all display sets in front of an index. The one that was there is the first one then.
     */
    void removeBefore(int index) {
        System.arraycopy(this.sets, index, this.sets, 0, this.count - index);
        Arrays.fill(this.sets, this.count - index, this.count, null);
        this.count -= index;
    }

    void clear() {
        this.sets = new DisplaySet[0];
        this.count = 0;
    }

}
