package de.keksuccino.persephone.media.video.matroska;

import de.keksuccino.persephone.media.subtitle.SubtitleFormat;
import de.keksuccino.persephone.media.video.container.AudioTrackInfo;
import de.keksuccino.persephone.media.video.container.Demuxer;
import de.keksuccino.persephone.media.video.container.Packet;
import de.keksuccino.persephone.media.video.container.TrackInfo;
import de.keksuccino.persephone.media.video.container.TrackList;
import de.keksuccino.persephone.media.video.container.TrackType;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.util.ArrayDeque;

/**
 * Reads the packets of the selected tracks. Starts at the beginning of the video.<br><br>
 *
 * After a seek, every kind of track needs another part of the file: the video starts with a key frame, audio a bit before it, and subtitles can be visible since a long time. So reading starts at the
 * cluster that is the earliest one of them, and everything that comes too early for its track gets skipped without reading its data.
 */
final class TrackReader {

    /**
     * How far before a position the audio starts. Decoders need some audio before the sound is right, and blocks with several frames get stored a bit before the video that belongs to them. Real files
     * need up to half a second for both.
     */
    private static final long AUDIO_LEAD_NANOS = 1_000_000_000L;
    /** How far before a position the subtitles start at least if there are no cues that tell which ones are visible. That's enough for nearly all texts. */
    private static final long SUBTITLE_LEAD_NANOS = 15_000_000_000L;
    /**
     * The subtitles also start at least this many bytes before the position then. Some signs stay for a minute or more, and this finds them in videos with the normal size of web videos. Slow hard drives
     * need less than 0.2 seconds for it.
     */
    private static final int SUBTITLE_LEAD_SIZE = 24 * 1024 * 1024;

    private final ClusterFinder clusters;
    private final Segment segment;
    private final SegmentSearch search;
    private final BlockReader blocks;
    private final BlockUnpacker unpacker;
    private final boolean videoSelected;
    private final boolean audioSelected;
    @Nullable
    private final TrackInfo subtitleTrack;
    private final boolean pgs;
    /** The rest of a block with several packets. */
    private final ArrayDeque<Packet> packets = new ArrayDeque<>();
    /** If the data of the current block still has to get read. */
    private boolean blockReady;
    /** Where the subtitles are. NULL if the file doesn't tell it. */
    @Nullable
    private SubtitleIndex index;
    private boolean indexSearched;
    /** If the index finds the blocks, which only works if nothing but the subtitles gets read. */
    private boolean indexUsed;
    private boolean started;

    // What comes too early. The times are ticks of the segment
    /** Video frames in front of this position belong to the key frame before. */
    private long firstVideoBlock;
    private long firstAudioTime = Long.MIN_VALUE;
    /** If the times inside of the next audio block can be a bit wrong, see {@link BlockUnpacker#isPreviousAudioMissing()}. */
    private boolean audioInexact;
    /** Subtitles that start before this time were already there. */
    private long firstSubtitleTime = Long.MIN_VALUE;
    /** Subtitles that end before this time aren't needed. */
    private long firstSubtitleEnd = Long.MIN_VALUE;
    /** The time that the last seek went to. The sound has to be right from here on. */
    private long target = Long.MIN_VALUE;

    /**
     * @param tracks At most one of every type.
     */
    TrackReader(@NotNull EbmlReader reader, @NotNull ClusterFinder clusters, @NotNull Segment segment, @NotNull SegmentSearch search, @NotNull TrackInfo @NotNull ... tracks) {
        this.clusters = clusters;
        this.segment = segment;
        this.search = search;
        TrackEntry[] entries = new TrackEntry[tracks.length];
        boolean video = false;
        AudioTrackInfo audioTrack = null;
        TrackInfo subtitleTrack = null;
        boolean pgs = false;
        for (int i = 0; i < tracks.length; i++) {
            entries[i] = segment.getTracks().getEntry(tracks[i]);
            switch (tracks[i].type()) {
                case VIDEO -> video = true;
                case AUDIO -> audioTrack = findAudioTrack(segment.getTracks().getList(), tracks[i]);
                case SUBTITLES -> {
                    subtitleTrack = tracks[i];
                    pgs = entries[i].getSubtitleFormat() == SubtitleFormat.PGS;
                }
            }
        }
        this.videoSelected = video;
        this.audioSelected = audioTrack != null;
        this.subtitleTrack = subtitleTrack;
        this.pgs = pgs;
        this.blocks = new BlockReader(reader, clusters, entries);
        this.unpacker = new BlockUnpacker(segment, this.blocks, audioTrack);
        this.blocks.moveTo(segment.getFirstCluster());
    }

    @Nullable
    private static AudioTrackInfo findAudioTrack(TrackList tracks, TrackInfo info) {
        for (AudioTrackInfo track : tracks.getAudio()) {
            if (track.track().equals(info)) return track;
        }
        return null;
    }

    /**
     * Returns NULL at the end of the video.
     */
    @Nullable
    Packet read() throws IOException {
        // Only a seek looks for the index
        if (!this.started && this.isSubtitlesOnly()) this.seek(0);
        Packet packet = this.packets.poll();
        while (packet == null) {
            if (!this.blockReady && !this.nextBlock()) return null;
            this.blockReady = true;
            if (this.isNeeded()) {
                byte[] data = this.blocks.readData();
                if (data == null) return null;
                packet = this.unpacker.unpack(data, this.packets);
                if (this.audioInexact) packet = this.skipInexactAudio(packet);
            }
            this.blockReady = false;
        }
        return packet;
    }

    /**
     * The first block after a seek only has to get read for the times inside of the next one. If there is no audio before the target, it's the start of the audio and nothing is missing.
     */
    @Nullable
    private Packet skipInexactAudio(@Nullable Packet packet) {
        if (this.blocks.getTrackType() != TrackType.AUDIO) return packet;
        this.audioInexact = this.unpacker.isPreviousAudioMissing();
        if (this.blocks.getTime() >= this.target) return packet;
        this.packets.clear();
        return null;
    }

    private boolean isSubtitlesOnly() {
        return this.subtitleTrack != null && !this.videoSelected && !this.audioSelected;
    }

    private boolean nextBlock() throws IOException {
        if (!this.indexUsed) return this.blocks.next();
        if (this.index.next()) return true;
        if (!this.index.isBroken()) return false;
        // Wrong cues. Everything up to here was fine, so the track goes on from here without them
        long time = this.index.getTime();
        this.blocks.moveTo(this.search.findCluster(time, Long.MAX_VALUE));
        this.firstSubtitleTime = time;
        this.indexUsed = false;
        this.index = null;
        return this.blocks.next();
    }

    /**
     * If the current block doesn't come too early.
     */
    private boolean isNeeded() {
        return switch (this.blocks.getTrackType()) {
            case VIDEO -> this.blocks.getBlockPosition() >= this.firstVideoBlock;
            case AUDIO -> this.blocks.getTime() >= this.firstAudioTime;
            // Without a duration, nobody knows if the subtitles are still visible
            case SUBTITLES -> this.blocks.getTime() >= this.firstSubtitleTime && (this.blocks.getDuration() == 0 || this.blocks.getTime() + this.blocks.getDuration() > this.firstSubtitleEnd);
        };
    }

    /**
     * See {@link Demuxer#seek(long)}. If it fails, the position stays the same.
     */
    long seek(long time) throws IOException {
        long firstCluster = this.segment.getFirstCluster();
        long target = this.segment.toTimestamp(time);
        long cluster = Long.MAX_VALUE;
        long firstVideoBlock = 0;
        if (this.videoSelected) {
            SegmentSearch.KeyFrame keyFrame = this.search.findKeyFrame(target);
            // Without any video frames, it's the start of the file
            cluster = (keyFrame != null) ? keyFrame.cluster() : firstCluster;
            target = (keyFrame != null) ? keyFrame.time() : this.segment.getStartTimestamp();
            firstVideoBlock = (keyFrame != null) ? keyFrame.block() : 0;
            time = this.segment.toTime(target);
        }
        long end = cluster;
        long firstAudioTime = Long.MIN_VALUE;
        if (this.audioSelected && cluster != firstCluster) {
            long audioTime = target - this.segment.toTicks(AUDIO_LEAD_NANOS);
            if (audioTime > this.segment.getStartTimestamp()) firstAudioTime = audioTime;
            cluster = this.search.findCluster(audioTime, end);
        }
        boolean indexUsed = false;
        long firstSubtitleEnd = target;
        if (this.subtitleTrack != null && cluster != firstCluster) {
            this.searchIndex();
            indexUsed = this.index != null && this.isSubtitlesOnly();
            if (this.index == null) {
                if (this.pgs) firstSubtitleEnd = Long.MIN_VALUE;
                cluster = Math.min(cluster, this.findSubtitleStart(target, end));
            } else {
                if (this.pgs) firstSubtitleEnd = this.index.findPgsStart(target);
                if (!indexUsed) cluster = Math.min(cluster, this.index.findCluster(firstSubtitleEnd));
            }
        }

        this.started = true;
        this.packets.clear();
        this.blockReady = false;
        this.target = target;
        this.firstVideoBlock = firstVideoBlock;
        this.firstAudioTime = firstAudioTime;
        this.firstSubtitleTime = Long.MIN_VALUE;
        this.firstSubtitleEnd = firstSubtitleEnd;
        this.indexUsed = indexUsed;
        if (indexUsed) {
            this.index.moveTo(firstSubtitleEnd);
        } else {
            this.blocks.moveTo(cluster);
        }
        this.unpacker.moveTo(firstAudioTime == Long.MIN_VALUE);
        this.audioInexact = this.unpacker.isPreviousAudioMissing();
        return time;
    }

    /**
     * Returns the cluster that the subtitles start with if there are no cues for them.
     *
     * @param end See {@link SegmentSearch#findCluster(long, long)}.
     */
    private long findSubtitleStart(long target, long end) throws IOException {
        long nearest = this.search.findCluster(target, end);
        long start = this.search.findCluster(target - this.segment.toTicks(SUBTITLE_LEAD_NANOS), end);
        long earlier = this.clusters.findFirst(Math.max(this.segment.getFirstCluster(), nearest - SUBTITLE_LEAD_SIZE), start);
        return (earlier != ClusterFinder.NOT_FOUND) ? earlier : start;
    }

    /**
     * The cues can be at the end of a file that is still downloaded, so every seek tries it again until they are there.
     */
    private void searchIndex() throws IOException {
        if (this.indexSearched || !this.search.areCuesAvailable()) return;
        // Images are visible until the next ones
        this.index = this.search.readSubtitleIndex(this.subtitleTrack, this.pgs ? 0 : this.segment.toTicks(SUBTITLE_LEAD_NANOS), this.blocks);
        this.indexSearched = true;
    }

}
