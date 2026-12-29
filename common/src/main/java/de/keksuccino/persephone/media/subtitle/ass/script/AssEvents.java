package de.keksuccino.persephone.media.subtitle.ass.script;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The events of a script. Only used by one thread at a time.<br><br>
 *
 * Most of them only exist as a line of text, with the few values that are needed to find them. An {@link AssEvent} gets made when it becomes visible, and thrown away when it's over.
 */
public final class AssEvents {

    /** How much text the packets of a video can have. */
    private static final int MAX_PACKET_DATA = 1 << 28;
    /** How many different formats the events of one script can have. Real ones have one. */
    private static final int MAX_FORMATS = 255;
    /** Events with the same position in the script only exist in broken files. */
    private static final Comparator<AssEvent> DRAWING_ORDER = Comparator.comparingInt(AssEvent::getLayer).thenComparingInt(AssEvent::getReadOrder).thenComparingLong(AssEvent::getStart);

    private final AssScript script;
    private final EventIndex index = new EventIndex();
    /** The text of all events. */
    private byte[] data;
    private int dataSize;
    /** Where the fields of every event are in {@link #data}. */
    private int[] offsets = new int[16];
    private int[] sizes = new int[16];
    private int[] layers = new int[16];
    private int[] styles = new int[16];
    /** Position of every event in the script. NULL if it's the same as its number. */
    private int @Nullable [] readOrders;
    private final List<EventFormat> formats = new ArrayList<>();
    /** The format of every event. NULL if all have the first one. */
    private byte @Nullable [] formatIndexes;

    /** The events of the last call of {@link #getVisible(long)}, by their number. */
    private Map<Integer, AssEvent> visibleEvents = new HashMap<>();
    private List<AssEvent> visibleList = List.of();
    /** From when until when {@link #visibleList} is right. Empty if it never is. */
    private long validFrom = Long.MAX_VALUE;
    private long validUntil = Long.MIN_VALUE;

    /**
     * @param data The text of the script. Events that get added can be somewhere in it. It doesn't get changed.
     */
    AssEvents(@NotNull AssScript script, byte @NotNull [] data) {
        this.script = script;
        this.data = data;
        this.dataSize = data.length;
    }

    /**
     * Adds an event that is somewhere in the text of the script.
     *
     * @param open If the end is unknown. The event ends when the next one starts then.
     * @param offset Where its fields start.
     */
    void add(@NotNull EventFormat format, @NotNull EventFormat.Head head, boolean open, int offset, int size) {
        int start = clampTime(head.start);
        int end = clampTime(head.end);
        if (!open && (start >= end)) return;
        int formatIndex = this.getFormatIndex(format);
        if (formatIndex >= MAX_FORMATS) return;
        int event = this.index.size();
        if (event == this.offsets.length) this.resize(EventIndex.grow(event));
        this.index.add(start, end, open);
        this.offsets[event] = offset;
        this.sizes[event] = size;
        this.layers[event] = head.layer;
        this.styles[event] = head.style;
        if ((formatIndex > 0) && (this.formatIndexes == null)) this.formatIndexes = new byte[this.offsets.length];
        if (this.formatIndexes != null) this.formatIndexes[event] = (byte) formatIndex;
        this.validUntil = Long.MIN_VALUE;
    }

    /**
     * Adds an event that isn't part of the text of the script.
     */
    void add(@NotNull EventFormat format, @NotNull EventFormat.Head head, boolean open, int readOrder, byte @NotNull [] data, int offset, int size) {
        if (size > (MAX_PACKET_DATA - this.dataSize)) return;
        if ((this.dataSize + size) > this.data.length) this.data = Arrays.copyOf(this.data, Math.max(this.dataSize + size, EventIndex.grow(this.dataSize)));
        System.arraycopy(data, offset, this.data, this.dataSize, size);
        int event = this.index.size();
        this.add(format, head, open, this.dataSize, size);
        if (event == this.index.size()) return;
        this.dataSize += size;
        if (this.readOrders == null) {
            this.readOrders = new int[this.offsets.length];
            for (int i = 0; i < event; i++) this.readOrders[i] = i;
        }
        this.readOrders[event] = readOrder;
    }

    private static int clampTime(long time) {
        return (int) Math.max(Integer.MIN_VALUE, Math.min(Integer.MAX_VALUE, time));
    }

    private int getFormatIndex(EventFormat format) {
        int last = this.formats.size() - 1;
        for (int i = last; i >= 0; i--) {
            if (this.formats.get(i) == format) return i;
        }
        if (this.formats.size() < MAX_FORMATS) this.formats.add(format);
        return last + 1;
    }

    private void resize(int size) {
        this.offsets = Arrays.copyOf(this.offsets, size);
        this.sizes = Arrays.copyOf(this.sizes, size);
        this.layers = Arrays.copyOf(this.layers, size);
        this.styles = Arrays.copyOf(this.styles, size);
        if (this.readOrders != null) this.readOrders = Arrays.copyOf(this.readOrders, size);
        if (this.formatIndexes != null) this.formatIndexes = Arrays.copyOf(this.formatIndexes, size);
    }

    /**
     * Gives back the memory that isn't needed if nothing gets added anymore. Also the text, if much of it isn't part of any event.
     */
    void trim() {
        int count = this.index.size();
        this.index.trim();
        this.resize(Math.max(1, count));
        long used = 0L;
        for (int i = 0; i < count; i++) used += this.sizes[i];
        if (used > (this.data.length - (this.data.length >> 2))) return;
        byte[] data = new byte[(int) used];
        int target = 0;
        for (int i = 0; i < count; i++) {
            System.arraycopy(this.data, this.offsets[i], data, target, this.sizes[i]);
            this.offsets[i] = target;
            target += this.sizes[i];
        }
        this.data = data;
        this.dataSize = data.length;
    }

    /**
     * How many events there are. The ones that are never visible don't count.
     */
    public int size() {
        return this.index.size();
    }

    /**
     * Finds all events that are visible at a time, in the order they get drawn: sorted by their layer, then by their position in the script.
     *
     * @param time In milliseconds. Can go forward and back in any steps.
     * @return The same list as in the last call if nothing starts or ends between the two times. The list doesn't change later, and nobody else can change it.
     */
    @NotNull
    public List<AssEvent> getVisible(long time) {
        if ((time < this.validFrom) || (time >= this.validUntil)) this.update(time);
        return this.visibleList;
    }

    /**
     * When the next event starts or ends after a time, in milliseconds. Until then, {@link #getVisible(long)} gives the same events. {@link Long#MAX_VALUE} if nothing comes anymore, but new packets can change that.
     */
    public long getNextChange(long time) {
        if ((time < this.validFrom) || (time >= this.validUntil)) this.update(time);
        return this.validUntil;
    }

    private void update(long time) {
        this.index.find(time);
        this.validFrom = time;
        this.validUntil = this.index.getNextChange();
        int count = this.index.getFoundCount();
        boolean same = count == this.visibleEvents.size();
        for (int i = 0; same && (i < count); i++) same = this.findVisible(this.index.getFound(i)) != null;
        if (same) return;
        Map<Integer, AssEvent> events = new HashMap<>();
        List<AssEvent> list = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            int number = this.index.getFound(i);
            AssEvent event = this.findVisible(number);
            if (event == null) event = this.readEvent(number);
            events.put(number, event);
            list.add(event);
        }
        list.sort(DRAWING_ORDER);
        this.visibleEvents = events;
        this.visibleList = Collections.unmodifiableList(list);
    }

    /**
     * @return NULL if the event wasn't visible in the last call, or if it got shorter because another one starts before its end.
     */
    @Nullable
    private AssEvent findVisible(int number) {
        AssEvent event = this.visibleEvents.get(number);
        return ((event != null) && ((event.getStart() + event.getDuration()) == this.index.getEnd(number))) ? event : null;
    }

    private AssEvent readEvent(int number) {
        EventFormat.Head head = new EventFormat.Head();
        head.start = this.index.getStart(number);
        head.end = this.index.getEnd(number);
        head.layer = this.layers[number];
        head.style = this.styles[number];
        EventFormat format = this.formats.get((this.formatIndexes != null) ? (this.formatIndexes[number] & 0xFF) : 0);
        int offset = this.offsets[number];
        return format.readEvent(this.script, this.data, offset, offset + this.sizes[number], head, (this.readOrders != null) ? this.readOrders[number] : number);
    }

}
