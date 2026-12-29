package de.keksuccino.persephone.media.video.matroska;

import de.keksuccino.persephone.media.video.container.AudioTrackInfo;
import de.keksuccino.persephone.media.video.container.Packet;
import de.keksuccino.persephone.media.video.container.TrackInfo;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.util.ArrayDeque;

/**
 * Finds positions in the file and the end of the video. It has its own {@link BlockReader}, so the playback position doesn't change, also when a search gets aborted by a failed
 * read. Unfinished downloads only get read as far as needed.
 */
final class SegmentSearch {

    /** Going through the blocks is as fast as jumping around if the searched part of the file is smaller than this. */
    private static final int MIN_SEARCH_SIZE = 1024 * 1024;
    /** Up to this size, going from cluster to cluster is faster than jumping into the middle, because finding a cluster there means to read a large part of another one. */
    private static final int MAX_CLUSTER_WALK_SIZE = 16 * 1024 * 1024;
    /** Looking at a cluster at the end of an unfinished download would have to wait for the rest of its header. */
    private static final int DOWNLOAD_MARGIN = 1024;
    /** Guesses are multiples of this part of the searched range, see {@link #guessPosition(long, long, long, long, long)}. */
    private static final int GUESS_STEPS = 16;
    /** Every fourth jump goes to the middle, so the search also ends fast if the guesses are bad. */
    private static final int MIDDLE_INTERVAL = 4;
    private static final long NANOS_PER_SECOND = 1_000_000_000L;
    private static final long MAX_STEP = 1L << 60;

    private final EbmlReader reader;
    private final ClusterFinder clusters;
    private final Segment segment;
    /** Reads only the video. */
    private final BlockReader blocks;
    @Nullable
    private CueTable cues;
    private boolean startSearched;
    /** The first key frame of the video, or its first frame if it has no key frames at all. */
    @Nullable
    private KeyFrame first;
    private boolean hasKeyFrames;

    SegmentSearch(@NotNull EbmlReader reader, @NotNull ClusterFinder clusters, @NotNull Segment segment) {
        this.reader = reader;
        this.clusters = clusters;
        this.segment = segment;
        this.blocks = new BlockReader(reader, clusters, this.getEntry(segment.getTracks().getList().getDefaultVideo().track()));
    }

    private TrackEntry getEntry(TrackInfo track) {
        return this.segment.getTracks().getEntry(track);
    }

    /**
     * Finds the last key frame of the video at or before the time, or its first one if there is none before. Returns NULL if there are no video frames at all.
     *
     * @param time A timestamp of the file in ticks, see {@link Segment#toTimestamp(long)}. {@link KeyFrame#time()} is one too.
     */
    @Nullable
    KeyFrame findKeyFrame(long time) throws IOException {
        this.searchStart();
        if (this.first == null || !this.hasKeyFrames || time <= this.first.time()) return this.first;
        long firstCluster = this.segment.getFirstCluster();
        long from = this.findCue(time);
        KeyFrame keyFrame = this.search(from, this.findNextCue(time), time);
        // Wrong cues
        if (keyFrame == null && from != firstCluster) keyFrame = this.search(firstCluster, Long.MAX_VALUE, time);
        return (keyFrame != null && keyFrame.block() != this.first.block()) ? keyFrame : this.first;
    }

    /**
     * Returns the cluster that the last cue at or before the time points to, or the first cluster if there is no such cue.
     */
    private long findCue(long time) throws IOException {
        long firstCluster = this.segment.getFirstCluster();
        CueTable cues = this.getCues();
        int cue = (cues != null) ? cues.find(time) : -1;
        if (cue < 0 || this.clusters.readTime(cues.getCluster(cue)) == ClusterFinder.NOT_FOUND) return firstCluster;
        return Math.max(firstCluster, cues.getCluster(cue));
    }

    /**
     * Returns the cluster that the first cue behind the time points to, or {@link Long#MAX_VALUE} if there is no such cue.
     */
    private long findNextCue(long time) throws IOException {
        CueTable cues = this.getCues();
        int cue = (cues != null) ? cues.find(time) + 1 : 0;
        return (cues != null && cue < cues.size()) ? cues.getCluster(cue) : Long.MAX_VALUE;
    }

    /**
     * Returns a cluster at or before the time that is close to it, or the first one if there is none. If the time isn't downloaded yet, it's normally the last cluster that is.
     *
     * @param time A timestamp of the file in ticks, see {@link Segment#toTimestamp(long)}.
     * @param end The result is in front of this position, or it's the first cluster.
     */
    long findCluster(long time, long end) throws IOException {
        long from = this.findCue(time);
        // Then the cue is wrong
        if (from >= end) from = this.segment.getFirstCluster();
        long to = Math.min(end, this.findNextCue(time));
        return this.findCluster(from, Math.min(to, this.getSearchEnd(from)), time);
    }

    /**
     * Up to where clusters can get searched without waiting for a download.
     */
    private long getSearchEnd(long from) throws IOException {
        long availableEnd = this.reader.getAvailableEnd(from);
        return (availableEnd < this.reader.getEnd()) ? availableEnd - DOWNLOAD_MARGIN : availableEnd;
    }

    private void searchStart() throws IOException {
        if (this.startSearched) return;
        KeyFrame firstFrame = null;
        this.blocks.moveTo(this.segment.getFirstCluster());
        while (!this.hasKeyFrames && this.blocks.next()) {
            this.hasKeyFrames = this.blocks.isKeyFrame();
            // Going to the start of the video always means the first cluster, because there can be a cluster with only audio in front of the key frame
            if (firstFrame == null || this.hasKeyFrames) firstFrame = new KeyFrame(this.segment.getFirstCluster(), this.blocks.getBlockPosition(), this.blocks.getTime());
        }
        this.first = firstFrame;
        this.startSearched = true;
    }

    /**
     * Returns NULL if there are no cues or if they aren't downloaded yet.
     */
    @Nullable
    private CueTable getCues() throws IOException {
        if (this.cues == null && this.areCuesAvailable()) this.cues = CueTable.read(this.reader, this.segment, this.segment.getCuesPosition(), this.segment.getTracks().getList().getDefaultVideo().track().number());
        return this.cues;
    }

    /**
     * Cues are often at the end of the file, so they can't get used as long as the end isn't downloaded. Seeking works without them too.
     */
    boolean areCuesAvailable() throws IOException {
        long position = this.segment.getCuesPosition();
        if (position < 0) return false;
        long end = this.reader.getEnd();
        long availableEnd = this.reader.getAvailableEnd(position);
        if (availableEnd >= end) return true;
        if (availableEnd - position < EbmlReader.MAX_HEADER_SIZE || !this.reader.readElement(position, end)) return false;
        return this.reader.getDataSize() == EbmlReader.UNKNOWN_SIZE || this.reader.getDataEnd() <= availableEnd;
    }

    /**
     * Creates the index of a subtitle track from the cues of the file. With it, the track can get read without going through the whole video. Only allowed if {@link #areCuesAvailable()}.
     *
     * @param defaultDuration How long subtitles count as visible if their cue doesn't tell it, in ticks of the segment.
     * @param blocks The reader that the caller gets the subtitles from. The index moves it from block to block.
     * @return NULL if the cues don't tell where the blocks of the track are.
     */
    @Nullable
    SubtitleIndex readSubtitleIndex(@NotNull TrackInfo track, long defaultDuration, @NotNull BlockReader blocks) throws IOException {
        BlockReader probe = new BlockReader(this.reader, this.clusters, this.getEntry(track));
        return SubtitleIndex.read(this.reader, this.segment, this.segment.getCuesPosition(), track.number(), defaultDuration, blocks, probe);
    }

    /**
     * Searches the last key frame at or before the time.
     *
     * @param from A cluster.
     * @param to From here on, all clusters should be behind the time. Only helps to find the right one faster.
     */
    @Nullable
    private KeyFrame search(long from, long to, long time) throws IOException {
        long searchEnd = Math.min(to, this.getSearchEnd(from));
        long searchedFrom = Long.MAX_VALUE;
        long clusterTime = time;
        long step = this.segment.toTicks(NANOS_PER_SECOND);
        while (true) {
            long cluster = this.findCluster(from, Math.min(searchEnd, searchedFrom), clusterTime);
            KeyFrame keyFrame = this.findLastKeyFrame(cluster, searchedFrom, time);
            if (keyFrame != null || cluster <= from) return keyFrame;
            // Not every cluster has a key frame, so go back in steps that get larger and larger
            searchedFrom = cluster;
            clusterTime = this.clusters.readTime(cluster) - step;
            step = Math.min(step * 2, MAX_STEP);
        }
    }

    /**
     * Returns a cluster at or before the time that is close to it, or the start of the range if there is none.
     */
    private long findCluster(long from, long to, long time) throws IOException {
        long fromTime = this.clusters.readTime(from);
        // Without a known end, there is no middle
        if (to == Long.MAX_VALUE || fromTime >= time) return from;
        // Of the first cluster behind the end of the range, as soon as one got found
        long toTime = ClusterFinder.NOT_FOUND;
        int jumps = 0;
        while (to - from > MIN_SEARCH_SIZE) {
            long next = this.clusters.readEnd(from);
            if (next >= to) return from;
            boolean walk = next != ClusterFinder.NOT_FOUND && to - from <= MAX_CLUSTER_WALK_SIZE;
            long nextTime = walk ? this.clusters.readTime(next) : ClusterFinder.NOT_FOUND;
            if (nextTime != ClusterFinder.NOT_FOUND) {
                if (nextTime > time) return from;
                from = next;
                fromTime = nextTime;
                continue;
            }
            boolean guess = toTime != ClusterFinder.NOT_FOUND && ++jumps % MIDDLE_INTERVAL != 0;
            long middle = guess ? guessPosition(from, fromTime, to, toTime, time) : (from + to) >>> 1;
            long cluster = this.clusters.findFirst(middle, to);
            long clusterTime = (cluster != ClusterFinder.NOT_FOUND) ? this.clusters.readTime(cluster) : ClusterFinder.NOT_FOUND;
            if (clusterTime != ClusterFinder.NOT_FOUND && clusterTime <= time) {
                from = cluster;
                fromTime = clusterTime;
            } else {
                to = middle;
                if (clusterTime != ClusterFinder.NOT_FOUND) toTime = clusterTime;
            }
        }
        return from;
    }

    /**
     * Guesses where a time is, because most videos need a similar amount of data for every second. A jump cuts off the part in front of it or behind it. So the guess gets rounded towards the larger
     * part, which makes it likely that this one gets cut off.<br>
     * The steps are large on purpose: every track has its own demuxer, and all of them search nearly the same time after a seek. This way, they look at the same places, which the system still has in
     * its memory then.
     */
    private static long guessPosition(long from, long fromTime, long to, long toTime, long time) {
        double steps = (double) (time - fromTime) / (toTime - fromTime) * GUESS_STEPS;
        steps = (steps < GUESS_STEPS / 2) ? Math.floor(steps) + 1 : Math.ceil(steps) - 1;
        return from + (long) ((to - from) * (steps / GUESS_STEPS));
    }

    /**
     * Goes through the blocks from a cluster on until the time or the end position is reached. All supported codecs store their frames in the order they get shown.<br>
     * A key frame can be hidden. Its own timestamp is right behind the picture before it, but nothing after that picture is visible until the next frame that isn't hidden. So that's the one
     * that has to be at or before the time, and it can be behind the end position.
     */
    @Nullable
    private KeyFrame findLastKeyFrame(long cluster, long end, long time) throws IOException {
        KeyFrame keyFrame = null;
        // The last key frame, as long as nothing visible came with it or after it
        KeyFrame hidden = null;
        this.blocks.moveTo(cluster);
        while (this.blocks.next() && ((this.blocks.getBlockPosition() < end) || (hidden != null))) {
            long blockTime = this.blocks.getTime();
            if (blockTime > time) break;
            if (this.blocks.isKeyFrame()) hidden = new KeyFrame(this.blocks.getClusterPosition(), this.blocks.getBlockPosition(), blockTime);
            if ((hidden != null) && !this.blocks.isHidden()) {
                keyFrame = new KeyFrame(hidden.cluster(), hidden.block(), blockTime);
                hidden = null;
            }
        }
        return keyFrame;
    }

    /**
     * Finds out where the last blocks of the video end.
     *
     * @return The time in nanoseconds, or -1 as long as the video isn't completely downloaded, or if it has no blocks.
     */
    long findEnd() throws IOException {
        long firstCluster = this.segment.getFirstCluster();
        long end = this.reader.getEnd();
        if (end == Long.MAX_VALUE || this.reader.getAvailableEnd(firstCluster) < end) return -1;
        long step = 0;
        while (end > firstCluster) {
            long cluster = this.clusters.findLast(firstCluster, Math.max(firstCluster + 1, end - step));
            if (cluster == ClusterFinder.NOT_FOUND) return -1;
            long time = this.findEnd(cluster, end);
            if (time >= 0) return time;
            // Normally the last cluster has blocks. Broken files can have thousands without any, so go back in steps that get larger and larger
            end = cluster;
            step = Math.max(MIN_SEARCH_SIZE, step * 2);
        }
        return -1;
    }

    private long findEnd(long cluster, long end) throws IOException {
        TrackEntry video = this.getEntry(this.segment.getTracks().getList().getDefaultVideo().track());
        AudioTrackInfo audioTrack = this.segment.getTracks().getList().getDefaultAudio();
        BlockReader blocks = (audioTrack != null) ? new BlockReader(this.reader, this.clusters, video, this.getEntry(audioTrack.track())) : this.blocks;
        BlockUnpacker unpacker = new BlockUnpacker(this.segment, blocks, audioTrack);
        ArrayDeque<Packet> audioPackets = new ArrayDeque<>();
        long result = -1;
        long lastVideoTime = -1;
        blocks.moveTo(cluster);
        while (blocks.next() && blocks.getBlockPosition() < end) {
            if (blocks.isVideo()) {
                if (blocks.isHidden()) continue;
                long time = this.segment.toTime(blocks.getTime());
                long duration = this.segment.toNanos(blocks.getDuration());
                if (duration == 0) duration = blocks.getTrack().getDefaultDurationNanos();
                // The last frame should be visible as long as the one before
                if (duration == 0 && lastVideoTime >= 0) duration = Math.max(0, time - lastVideoTime);
                lastVideoTime = time;
                result = Math.max(result, time + duration);
            } else {
                byte[] data = blocks.readData();
                Packet last = (data != null) ? unpacker.unpack(data, audioPackets) : null;
                if (last == null) continue;
                if (!audioPackets.isEmpty()) last = audioPackets.getLast();
                audioPackets.clear();
                result = Math.max(result, last.timestampNanos() + last.durationNanos() - Math.max(0, last.discardPaddingNanos()));
            }
        }
        return result;
    }

    /**
     * @param cluster Position of the cluster to start reading at.
     * @param block Position of the element with the key frame.
     * @param time When its picture appears, in ticks of the segment. For hidden key frames, that's the time of the next visible frame.
     */
    record KeyFrame(long cluster, long block, long time) {
    }

}
