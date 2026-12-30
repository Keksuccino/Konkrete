package de.keksuccino.persephone.media.subtitle.ass.script;

import org.jetbrains.annotations.NotNull;
import java.util.Arrays;

/**
 * Finds the events that are visible at a time, also for other formats than scripts. Scripts can have hundreds of thousands of events that are only visible for one frame, together with a few that last for the whole video.<br><br>
 *
 * All events are sorted by their start. Above them is a tree where every node knows the last end of the events below it. So a search looks at the events that started already, and only goes into the parts of the tree where something
 * hasn't ended.
 */
public final class EventIndex {

    /** Every node has 16 children. */
    private static final int NODE_BITS = 4;
    private static final int NODE_SIZE = 1 << NODE_BITS;

    /** Start and end of every event, in milliseconds. An end of {@link Integer#MAX_VALUE} means that it lasts forever, or until the next event starts. */
    private int[] starts = new int[NODE_SIZE];
    private int[] ends = new int[NODE_SIZE];
    private int count;
    /** Numbers of the events sorted by their start. The ones after {@link #sortedCount} aren't in there. */
    private int[] order = {};
    private int sortedCount;
    /** Level 0 has the last end of every 16 events, and every level above has the one of 16 nodes of the level below. The highest level has at most 16 nodes. */
    private int[][] levels = {};
    /** Events that end when the next one starts. */
    private int[] openEvents = {};
    private int openCount;

    /** Result of the last search. */
    private int[] found = new int[NODE_SIZE];
    private int foundCount;
    private long nextChange;

    public int size() {
        return this.count;
    }

    public int getStart(int event) {
        return this.starts[event];
    }

    /**
     * Can change with the next search if the event is open.
     */
    public int getEnd(int event) {
        return this.ends[event];
    }

    /**
     * Adds an event. The first one has the number 0, the next one 1, and so on. The order doesn't matter, but it's faster if they come sorted by their start.
     *
     * @param open If the event ends when the next one starts. Its end doesn't matter then.
     */
    public void add(int start, int end, boolean open) {
        if (this.count == this.starts.length) {
            this.starts = Arrays.copyOf(this.starts, grow(this.count));
            this.ends = Arrays.copyOf(this.ends, this.starts.length);
        }
        if (open) {
            if (this.openCount == this.openEvents.length) this.openEvents = Arrays.copyOf(this.openEvents, grow(this.openCount));
            this.openEvents[this.openCount++] = this.count;
        }
        this.starts[this.count] = start;
        this.ends[this.count] = open ? Integer.MAX_VALUE : end;
        this.count++;
    }

    public static int grow(int size) {
        return Math.max(NODE_SIZE, size + (size >> 1));
    }

    /**
     * Gives back memory that is only useful for adding more events.
     */
    public void trim() {
        this.starts = Arrays.copyOf(this.starts, Math.max(1, this.count));
        this.ends = Arrays.copyOf(this.ends, Math.max(1, this.count));
    }

    /**
     * Searches for all events that are visible at a time. The result is in {@link #getFound(int)}, {@link #getFoundCount()} and {@link #getNextChange()}.
     */
    public void find(long time) {
        this.update();
        this.foundCount = 0;
        int started = this.countStarted(time);
        this.nextChange = (started < this.count) ? this.starts[this.order[started]] : Long.MAX_VALUE;
        if (started > 0) this.search(this.levels.length - 1, 0, time, started);
    }

    /**
     * Goes through the 16 children of a node.
     *
     * @param level The level of the children. -1 for the events themselves.
     * @param first Position of the first child in its level.
     */
    private void search(int level, int first, long time, int started) {
        if (level < 0) {
            for (int i = first, end = Math.min(first + NODE_SIZE, started); i < end; i++) {
                int event = this.order[i];
                int eventEnd = this.ends[event];
                if (eventEnd <= time) continue;
                if (this.foundCount == this.found.length) this.found = Arrays.copyOf(this.found, grow(this.foundCount));
                this.found[this.foundCount++] = event;
                this.nextChange = Math.min(this.nextChange, eventEnd);
            }
            return;
        }
        int[] nodes = this.levels[level];
        int startedNodes = ((started - 1) >> ((level + 1) * NODE_BITS)) + 1;
        for (int i = first, end = Math.min(first + NODE_SIZE, startedNodes); i < end; i++) {
            if (nodes[i] > time) this.search(level - 1, i << NODE_BITS, time, started);
        }
    }

    public int getFoundCount() {
        return this.foundCount;
    }

    /**
     * @return Number of an event.
     */
    public int getFound(int index) {
        return this.found[index];
    }

    /**
     * When the next event starts or ends after the time of the search. {@link Long#MAX_VALUE} if that never happens.
     */
    public long getNextChange() {
        return this.nextChange;
    }

    /**
     * How many events start at this time or before it.
     */
    private int countStarted(long time) {
        int low = 0;
        int high = this.sortedCount;
        while (low < high) {
            int middle = (low + high) >>> 1;
            if (this.starts[this.order[middle]] <= time) {
                low = middle + 1;
            } else {
                high = middle;
            }
        }
        return low;
    }

    /**
     * Sorts in what got added since the last search.
     */
    private void update() {
        if (this.sortedCount == this.count) return;
        long[] keys = this.sortNewEvents();
        int changedFrom = this.merge(keys);
        boolean closed = this.closeOpenEvents((int) (keys[0] >> 32));
        this.buildLevels(closed ? 0 : changedFrom);
    }

    /**
     * Ends all open events where the next one starts.
     *
     * @param newStart The first start of all new events.
     * @return If the end of any event changed.
     */
    private boolean closeOpenEvents(int newStart) {
        boolean changed = false;
        for (int i = 0; i < this.openCount; i++) {
            int event = this.openEvents[i];
            // Nothing new can be in the middle of this one
            if (this.ends[event] <= newStart) continue;
            int next = this.countStarted(this.starts[event]);
            if (next == this.count) continue;
            this.ends[event] = this.starts[this.order[next]];
            changed = true;
        }
        return changed;
    }

    /**
     * @return The start of every new event in the upper 32 bits, and its number in the lower ones.
     */
    private long @NotNull [] sortNewEvents() {
        long[] keys = new long[this.count - this.sortedCount];
        boolean sorted = true;
        for (int i = 0; i < keys.length; i++) {
            int event = this.sortedCount + i;
            keys[i] = ((long) this.starts[event] << 32) | event;
            if ((i > 0) && (keys[i] < keys[i - 1])) sorted = false;
        }
        if (!sorted) Arrays.sort(keys);
        return keys;
    }

    /**
     * Goes from the end to the start, so nothing happens with the events in front of the new ones.
     *
     * @return The first position in {@link #order} that changed.
     */
    private int merge(long @NotNull [] keys) {
        // Files get added at once and don't grow later, so they don't need more than this
        if (this.order.length < this.count) this.order = Arrays.copyOf(this.order, (this.sortedCount == 0) ? this.count : Math.max(this.count, grow(this.sortedCount)));
        int target = this.count - 1;
        int old = this.sortedCount - 1;
        for (int i = keys.length - 1; i >= 0; target--) {
            if ((old >= 0) && (this.starts[this.order[old]] > (keys[i] >> 32))) {
                this.order[target] = this.order[old--];
            } else {
                this.order[target] = (int) keys[i--];
            }
        }
        this.sortedCount = this.count;
        return target + 1;
    }

    /**
     * @param changedFrom The first position in {@link #order} whose node isn't right anymore.
     */
    private void buildLevels(int changedFrom) {
        int levelCount = 1;
        while (((this.count - 1) >> ((levelCount + 1) * NODE_BITS)) > 0) levelCount++;
        if (this.levels.length < levelCount) this.levels = Arrays.copyOf(this.levels, levelCount);
        int from = changedFrom;
        int size = this.count;
        for (int level = 0; level < levelCount; level++) {
            int nodeCount = ((size - 1) >> NODE_BITS) + 1;
            int[] nodes = this.levels[level];
            if (nodes == null) {
                // The level is new, so nothing of it exists
                nodes = new int[nodeCount];
                from = 0;
            } else if (nodes.length < nodeCount) {
                nodes = Arrays.copyOf(nodes, Math.max(nodeCount, grow(nodes.length)));
            }
            this.levels[level] = nodes;
            from >>= NODE_BITS;
            for (int i = from; i < nodeCount; i++) {
                int last = Integer.MIN_VALUE;
                for (int j = i << NODE_BITS, end = Math.min(j + NODE_SIZE, size); j < end; j++) last = Math.max(last, (level == 0) ? this.ends[this.order[j]] : this.levels[level - 1][j]);
                nodes[i] = last;
            }
            size = nodeCount;
        }
    }

}
