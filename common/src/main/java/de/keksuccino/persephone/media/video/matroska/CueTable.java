package de.keksuccino.persephone.media.video.matroska;

import org.jetbrains.annotations.NotNull;
import java.io.IOException;
import java.util.Arrays;

/**
 * The Cues of the video track: at which time which cluster starts to matter. They are only a hint for finding a cluster fast, so it doesn't matter if some of them are missing.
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
     * Index of the last cue at or before the time, or -1.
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
