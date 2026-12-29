package de.keksuccino.persephone.media.video.matroska;

import de.keksuccino.persephone.media.subtitle.pgs.PgsPackets;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Goes through the blocks of a subtitle track with the help of its Cues. Files should have one for every single block of such a track (RFC 9559, section 22.1), with its position and duration. That makes
 * it possible to read a track without going through the video, which can be thousands of times larger.
 */
final class SubtitleIndex {

    /**
     * How many packets {@link #findPgsStart(long)} goes back at most to find one that doesn't need the packets before it. Tracks without such packets would have to get read from the start of the
     * video on otherwise. If there is none within the limit, the picture can be incomplete.
     */
    private static final int MAX_DEPENDENT_PACKETS = 500;

    private final List<Cue> cues;
    private final BlockReader blocks;
    /** Looks at blocks without moving the other one. */
    private final BlockReader probe;
    /** The cue of the next block. */
    private int next;
    /** Subtitles that end before this time get left out, in ticks of the segment. */
    private long start = Long.MIN_VALUE;
    private boolean broken;

    private SubtitleIndex(@NotNull List<Cue> cues, @NotNull BlockReader blocks, @NotNull BlockReader probe) {
        this.cues = cues;
        this.blocks = blocks;
        this.probe = probe;
    }

    /**
     * Reads the Cues element at the position.
     *
     * @param defaultDuration For cues that don't tell how long the subtitles are visible, in ticks of the segment. The blocks themselves can still know it, so it should be long enough for most of them.
     * @param blocks Reads the blocks of the track. The index moves it to the right places.
     * @param probe Another reader for the same track, only for the index.
     * @return NULL if the track has no cues, or if they don't tell where the blocks are.
     */
    @Nullable
    static SubtitleIndex read(@NotNull EbmlReader reader, @NotNull Segment segment, long position, long track, long defaultDuration, @NotNull BlockReader blocks, @NotNull BlockReader probe) throws IOException {
        List<Cue> cues = new ArrayList<>();
        CueReader.read(reader, segment, position, track, (time, duration, cluster, relativePosition) -> cues.add(new Cue(time, (duration > 0) ? duration : defaultDuration, cluster, relativePosition)));
        for (Cue cue : cues) {
            if (cue.relativePosition() < 0) return null;
        }
        if (cues.isEmpty()) return null;
        // Programs don't care about the order of subtitles that start together, but it decides which one is on top. So it has to be the one of the blocks
        cues.sort(Comparator.comparingLong(Cue::time).thenComparingLong(Cue::cluster).thenComparingLong(Cue::relativePosition));
        return new SubtitleIndex(cues, blocks, probe);
    }

    /**
     * Finds the time from which on all packets of a PGS track are needed for the picture at the given time. Most of them only change something in the picture of the ones before, so that's the time of
     * the last one that contains everything. Doesn't go back more than {@link #MAX_DEPENDENT_PACKETS} packets.
     *
     * @param time In ticks of the segment, like the result.
     */
    long findPgsStart(long time) throws IOException {
        int last = -1;
        while (last + 1 < this.cues.size() && this.cues.get(last + 1).time() <= time) last++;
        if (last < 0) return time;
        int start = last;
        while (start > 0 && last - start < MAX_DEPENDENT_PACKETS && !this.isIndependentPgs(this.cues.get(start))) start--;
        return this.cues.get(start).time();
    }

    private boolean isIndependentPgs(Cue cue) throws IOException {
        if (!this.probe.moveToBlock(cue.cluster(), cue.relativePosition()) || !this.probe.next()) return false;
        byte[] data = this.probe.readOnlyFrame();
        return data != null && PgsPackets.isIndependent(data, 0, data.length);
    }

    /**
     * Goes to the first subtitles that are visible at the time or later.
     *
     * @param time In ticks of the segment.
     */
    void moveTo(long time) {
        this.start = time;
        this.next = 0;
    }

    /**
     * Moves the {@link BlockReader} on to the next block that is still visible at the time of the last {@link #moveTo(long)} or later.
     *
     * @return FALSE at the end of the track, or if the index doesn't fit to the file, see {@link #isBroken()}.
     */
    boolean next() throws IOException {
        while (this.next < this.cues.size() && !this.isBroken()) {
            Cue cue = this.cues.get(this.next);
            if (cue.isVisible(this.start)) {
                boolean found = this.blocks.moveToBlock(cue.cluster(), cue.relativePosition()) && this.blocks.next();
                this.broken = !found || this.blocks.getTime() != cue.time() || this.blocks.getClusterPosition() != cue.cluster();
                if (this.broken) return false;
                this.next++;
                return true;
            }
            this.next++;
        }
        return false;
    }

    /**
     * If a cue didn't lead to its block. The track has to get read without the index from the {@link #getTime()} on then.
     */
    boolean isBroken() {
        return this.broken;
    }

    /**
     * Time of the next block in ticks of the segment. Not allowed at the end of the track.
     */
    long getTime() {
        return this.cues.get(this.next).time();
    }

    /**
     * Returns where reading has to start to get all subtitles that are visible at the time or later.
     *
     * @param time In ticks of the segment.
     * @return Position of the first cluster with such subtitles, or {@link Long#MAX_VALUE} if there are none.
     */
    long findCluster(long time) {
        long cluster = Long.MAX_VALUE;
        for (Cue cue : this.cues) {
            if (cue.isVisible(time)) cluster = Math.min(cluster, cue.cluster());
        }
        return cluster;
    }

    private record Cue(long time, long duration, long cluster, long relativePosition) {

        private boolean isVisible(long time) {
            return this.time >= time || this.time + this.duration > time;
        }

    }

}
