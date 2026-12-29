package de.keksuccino.persephone.media.video.mp4;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;

/**
 * Tells at which time which movie fragments start. The information comes from a Segment Index Box (sidx, ISO/IEC 14496-12, section 8.16.3) in front of the fragments or from a Track Fragment Random Access
 * Box (tfra, section 8.8.10) at the end of the file. It's only a hint for finding a fragment fast, so it doesn't matter if some of them are missing or wrong.
 */
final class FragmentIndex {

    private static final int SEGMENT_ENTRY_SIZE = 12;
    /** The end of a file with an index is a "mfro" box, which only contains the size of the "mfra" box around it. */
    private static final int INDEX_END_SIZE = 16;
    private static final int INDEX_HEADER_SIZE = 16;

    /** Ticks per second of all times. */
    private final long timeScale;
    /** The entries of a "sidx" box, added up. NULL for the other type, whose entries stay in the file. */
    private final long @Nullable [] times;
    private final long @Nullable [] positions;
    /** The entries of a "tfra" box. They start with the time, followed by the position. Both have the same size. */
    private final Table entries;
    private final boolean large;

    private FragmentIndex(long timeScale, long @Nullable [] times, long @Nullable [] positions, @NotNull Table entries, boolean large) {
        this.timeScale = timeScale;
        this.times = times;
        this.positions = positions;
        this.entries = entries;
        this.large = large;
    }

    /**
     * Reads the content of the "sidx" box that the reader is at.
     *
     * @return NULL if it only describes a single fragment, or if it's broken.
     */
    @Nullable
    static FragmentIndex readSegments(@NotNull BoxReader reader) throws IOException {
        long position = reader.getDataPosition();
        long end = reader.getDataEnd();
        if (!reader.loadData(24)) return null;
        boolean large = reader.getByte(0) == 1;
        if (large && !reader.loadData(32)) return null;
        long timeScale = reader.getUnsignedInt(8);
        long time = large ? reader.getLong(12) : reader.getUnsignedInt(12);
        // Positions start at the end of the box
        long start = end + (large ? reader.getLong(20) : reader.getUnsignedInt(16));
        int count = reader.getShort(large ? 30 : 22);
        Table entries = new Table(reader, position + (large ? 32 : 24), end, SEGMENT_ENTRY_SIZE, count);
        if (timeScale == 0 || time < 0 || start < end || entries.size() < 2) return null;
        // One more entry for the end of the last one
        long[] times = new long[entries.size() + 1];
        long[] positions = new long[times.length];
        times[0] = Math.min(RunTable.MAX_SUM, time);
        positions[0] = Math.min(RunTable.MAX_SUM, start);
        for (int i = 0; i < entries.size(); i++) {
            // The highest bit tells if the entry belongs to another index
            positions[i + 1] = positions[i] + (entries.getInt(i, 0) & 0x7FFFFFFF);
            times[i + 1] = times[i] + (entries.getInt(i, 4) & 0xFFFFFFFFL);
        }
        return new FragmentIndex(timeScale, times, positions, new Table(reader), true);
    }

    /**
     * Searches the "tfra" box of a track at the end of the file. The end of the file has to be known.
     *
     * @return NULL if there is none.
     */
    @Nullable
    static FragmentIndex readRandomAccess(@NotNull BoxReader reader, @NotNull TrackBox track) throws IOException {
        long fileEnd = reader.getEnd();
        long indexEnd = fileEnd - INDEX_END_SIZE;
        if (indexEnd < 0 || !reader.readChild(indexEnd, fileEnd) || reader.getType() != BoxTypes.MFRO || !reader.loadData(8)) return null;
        long start = fileEnd - reader.getUnsignedInt(4);
        if (start < 0 || !reader.readChild(start, fileEnd) || reader.getType() != BoxTypes.MFRA) return null;
        long next;
        for (long child = reader.getDataPosition(); reader.readChild(child, indexEnd); child = next) {
            next = reader.getDataEnd();
            if (reader.getType() != BoxTypes.TFRA || !reader.loadData(INDEX_HEADER_SIZE) || reader.getUnsignedInt(4) != track.getNumber()) continue;
            boolean large = reader.getByte(0) == 1;
            // Three more numbers with 1 to 4 bytes each tell where the key frame is in the fragment. They are often wrong.
            int sizes = reader.getInt(8);
            int entrySize = (large ? 16 : 8) + 3 + ((sizes >> 4) & 3) + ((sizes >> 2) & 3) + (sizes & 3);
            Table entries = new Table(reader, reader.getDataPosition() + INDEX_HEADER_SIZE, next, entrySize, reader.getUnsignedInt(12));
            if (entries.size() > 0) return new FragmentIndex(track.getTimeScale(), null, null, entries, large);
        }
        return null;
    }

    /**
     * Returns the last entry that starts at the time or before it, or -1 if there is none.
     *
     * @param nanos In nanoseconds of the media.
     */
    int find(long nanos) throws IOException {
        long time = MediaTime.toTicks(nanos, this.timeScale);
        if (this.times == null) return this.entries.findLast(time, this.large);
        int low = -1;
        int high = this.times.length - 1;
        while (high - low > 1) {
            int middle = (low + high) >>> 1;
            if (this.times[middle] <= time) {
                low = middle;
            } else {
                high = middle;
            }
        }
        return low;
    }

    /**
     * Returns where the fragment of an entry should be, or {@link Long#MAX_VALUE} behind the last entry.
     */
    long getPosition(int entry) throws IOException {
        if (this.positions != null) return (entry < this.positions.length - 1) ? this.positions[entry] : Long.MAX_VALUE;
        if (entry >= this.entries.size()) return Long.MAX_VALUE;
        return this.large ? this.entries.getLong(entry, 8) : (this.entries.getInt(entry, 4) & 0xFFFFFFFFL);
    }

}
