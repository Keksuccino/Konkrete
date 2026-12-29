package de.keksuccino.persephone.media.video.matroska;

import org.jetbrains.annotations.NotNull;
import java.io.IOException;
import java.util.Arrays;

/**
 * The Cues of the video track, which are the index of the file. Every cue tells that there is a key frame at a certain time, in ticks of the segment, and in which cluster it is.<br>
 * They are only a hint for finding a cluster fast. It doesn't matter if some of them are missing or wrong, because {@link SegmentSearch} also finds its key frames without them.
 */
final class CueTable {

    private long[] times = new long[64];
    private long[] clusters = new long[64];
    private int size;

    private CueTable() {
    }

    /**
     * Reads the Cues element at the position. The table is empty if there is none.<br>
     * Cues of other tracks can't help, because they point to clusters without a key frame of the video.
     */
    @NotNull
    static CueTable read(@NotNull EbmlReader reader, @NotNull Segment segment, long position, long videoTrack) throws IOException {
        CueTable table = new CueTable();
        CueReader.read(reader, segment, position, videoTrack, (time, duration, cluster, relativePosition) -> table.add(time, cluster));
        return table;
    }

    private void add(long time, long cluster) {
        // Cues in the wrong order get left out, so the table is always sorted
        if (this.size > 0 && time <= this.times[this.size - 1]) return;
        if (this.size == this.times.length) {
            this.times = Arrays.copyOf(this.times, this.size * 2);
            this.clusters = Arrays.copyOf(this.clusters, this.size * 2);
        }
        this.times[this.size] = time;
        this.clusters[this.size++] = cluster;
    }

    /**
     * Index of the last cue at or before the time, or -1. The time is in ticks of the segment.
     */
    int find(long time) {
        int index = Arrays.binarySearch(this.times, 0, this.size, time);
        return (index >= 0) ? index : -index - 2;
    }

    int size() {
        return this.size;
    }

    /**
     * Position in the file where the cluster of the cue should be.
     */
    long getCluster(int index) {
        return this.clusters[index];
    }

}
