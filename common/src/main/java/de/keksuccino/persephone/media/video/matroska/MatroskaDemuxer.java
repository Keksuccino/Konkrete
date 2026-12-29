package de.keksuccino.persephone.media.video.matroska;

import de.keksuccino.persephone.media.video.VideoFormatException;
import de.keksuccino.persephone.media.video.container.AudioTrackInfo;
import de.keksuccino.persephone.media.video.container.ByteSource;
import de.keksuccino.persephone.media.video.container.Demuxer;
import de.keksuccino.persephone.media.video.container.Packet;
import de.keksuccino.persephone.media.video.container.TrackSelection;
import de.keksuccino.persephone.media.video.container.TrackType;
import de.keksuccino.persephone.media.video.container.VideoTrackInfo;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.util.ArrayDeque;

/**
 * Reads Matroska files (RFC 9559), which includes WebM and MKV.
 */
public final class MatroskaDemuxer implements Demuxer {

    private final ByteSource source;
    private final Segment segment;
    private final SegmentSearch search;
    private final BlockReader blocks;
    private final VideoTrackInfo videoTrack;
    @Nullable
    private final AudioTrackInfo audioTrack;
    /** The rest of a block with several packets. */
    private final ArrayDeque<Packet> packets = new ArrayDeque<>();
    /** If the data of the current block still has to get read. */
    private boolean blockReady;
    /** Video frames in front of this position get skipped after a seek, because they belong to the key frame before. */
    private long firstVideoBlock;
    /** The only track that gets read, or NULL for both. */
    @Nullable
    private TrackType onlyTrack;
    private long durationNanos;

    /**
     * @param source Gets closed together with the demuxer, and also if opening fails.
     * @throws VideoFormatException If the video can't get played. Audio that can't get played is no reason for that, see {@link #getAudioProblem()}.
     */
    public MatroskaDemuxer(@NotNull ByteSource source) throws IOException {
        this.source = source;
        try {
            EbmlReader reader = new EbmlReader(source);
            ClusterFinder clusters = new ClusterFinder(reader);
            this.segment = new Segment(reader, clusters);
            this.search = new SegmentSearch(reader, clusters, this.segment);
            TrackSelection<TrackEntry> tracks = this.segment.getTracks();
            this.blocks = new BlockReader(reader, clusters, tracks);
            this.blocks.moveTo(this.segment.getFirstCluster());
            this.videoTrack = tracks.video().toVideoTrack(reader);
            this.audioTrack = (tracks.audio() != null) ? tracks.audio().toAudioTrack(reader) : null;
            this.durationNanos = this.segment.getDurationNanos();
        } catch (Throwable ex) {
            try {
                source.close();
            } catch (IOException closeEx) {
                ex.addSuppressed(closeEx);
            }
            throw ex;
        }
    }

    /**
     * If the file starts like an EBML file. Only {@link #MatroskaDemuxer(ByteSource)} finds out if it really is a Matroska file.
     *
     * @param start At least the first 4 bytes of the file.
     */
    public static boolean isSupported(byte @NotNull [] start) {
        return (start[0] == 0x1A) && (start[1] == 0x45) && (start[2] == (byte) 0xDF) && (start[3] == (byte) 0xA3);
    }

    @Override
    @NotNull
    public VideoTrackInfo getVideoTrack() {
        return this.videoTrack;
    }

    @Override
    @Nullable
    public AudioTrackInfo getAudioTrack() {
        return this.audioTrack;
    }

    @Override
    @Nullable
    public VideoFormatException getAudioProblem() {
        return this.segment.getTracks().audioProblem();
    }

    @Override
    public long getDurationNanos() {
        return this.durationNanos;
    }

    @Override
    public long findDurationNanos() throws IOException {
        if (this.durationNanos < 0) this.durationNanos = this.search.findEnd();
        return this.durationNanos;
    }

    @Override
    public void setTrack(@Nullable TrackType track) {
        this.onlyTrack = track;
        this.packets.removeIf(packet -> !this.isTrackRead(packet.track()));
    }

    private boolean isTrackRead(TrackType track) {
        return this.onlyTrack == null || this.onlyTrack == track;
    }

    @Override
    @Nullable
    public Packet readPacket() throws IOException {
        while (true) {
            if (!this.packets.isEmpty()) return this.packets.poll();
            if (!this.blockReady && !this.blocks.next()) return null;
            this.blockReady = true;
            if (this.isTrackRead(this.getBlockTrack()) && (!this.blocks.isVideo() || this.blocks.getBlockPosition() >= this.firstVideoBlock)) {
                byte[] data = this.blocks.readData();
                if (data == null) return null;
                this.addPackets(data);
            }
            this.blockReady = false;
        }
    }

    private TrackType getBlockTrack() {
        return this.blocks.isVideo() ? TrackType.VIDEO : TrackType.AUDIO;
    }

    private void addPackets(byte[] data) {
        long time = this.segment.toNanos(this.blocks.getTime()) - (this.blocks.isVideo() ? 0 : this.blocks.getTrack().codecDelayNanos);
        long duration = this.segment.toNanos(this.blocks.getDuration());
        if (this.blocks.getLacing() == BlockReader.LACING_NONE) {
            this.addPacket(data, 0, data.length, time, duration, this.blocks.getDiscardPaddingNanos());
            return;
        }
        int[] offsets = FrameLacing.split(data, this.blocks.getLacing());
        if (offsets == null) return;
        int frames = offsets.length - 1;
        long frameDuration = (this.blocks.getTrack().defaultDurationNanos > 0) ? this.blocks.getTrack().defaultDurationNanos : duration / frames;
        for (int i = 0; i < frames; i++) {
            long discardPadding = (i == frames - 1) ? this.blocks.getDiscardPaddingNanos() : 0;
            this.addPacket(data, offsets[i], offsets[i + 1] - offsets[i], time + i * frameDuration, frameDuration, discardPadding);
        }
    }

    private void addPacket(byte[] data, int offset, int size, long time, long duration, long discardPadding) {
        byte[] prefix = this.blocks.getTrack().framePrefix;
        if (prefix.length > 0) {
            data = TrackEntry.addPrefix(prefix, data, offset, size);
            offset = 0;
            size = data.length;
        }
        if (size == 0) return;
        this.packets.add(new Packet(this.getBlockTrack(), time, duration, discardPadding, this.blocks.isKeyFrame(), data, offset, size));
    }

    @Override
    public long findKeyFrame(long timestampNanos) throws IOException {
        SegmentSearch.KeyFrame keyFrame = this.search.findKeyFrame(this.segment.toTicks(timestampNanos));
        return (keyFrame != null) ? this.segment.toNanos(keyFrame.time()) : 0;
    }

    @Override
    public long seek(long timestampNanos) throws IOException {
        SegmentSearch.KeyFrame keyFrame = this.search.findKeyFrame(this.segment.toTicks(timestampNanos));
        this.packets.clear();
        this.blockReady = false;
        this.blocks.moveTo((keyFrame != null) ? keyFrame.cluster() : this.segment.getFirstCluster());
        this.firstVideoBlock = (keyFrame != null) ? keyFrame.block() : 0;
        return (keyFrame != null) ? this.segment.toNanos(keyFrame.time()) : 0;
    }

    @Override
    public void close() throws IOException {
        this.source.close();
    }

}
