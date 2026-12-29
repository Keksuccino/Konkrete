package de.keksuccino.persephone.media.video.player;

import de.keksuccino.persephone.media.video.VideoCodec;
import de.keksuccino.persephone.media.video.container.Demuxer;
import de.keksuccino.persephone.media.video.container.Packet;
import de.keksuccino.persephone.media.video.container.TrackInfo;
import de.keksuccino.persephone.media.video.container.TrackType;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.util.ArrayDeque;

/**
 * Reads one track of a video file.<br><br>
 *
 * Some video packets are hidden: they never get shown, later ones only need them. Their timestamps are somewhere behind the packet before them, but they don't end that picture. So they get the
 * time of the next packet that isn't hidden, and nobody else has to know about them.
 */
final class DemuxerPacketReader implements PacketReader {

    private static final long NANOS_PER_MICRO = 1000L;
    /** Normal videos never have more than a few hidden packets behind each other. Without a limit, a broken file with nothing else would get loaded completely. */
    private static final int MAX_WAITING_PACKETS = 32;

    private final Demuxer demuxer;
    /** NULL for audio. */
    @Nullable
    private final VideoCodec videoCodec;
    /** Hidden packets that didn't get returned yet, and the one behind them. */
    private final ArrayDeque<Packet> packets = new ArrayDeque<>();

    DemuxerPacketReader(@NotNull Demuxer demuxer, @NotNull TrackInfo track) {
        this.demuxer = demuxer;
        this.videoCodec = (track.type() == TrackType.VIDEO) ? demuxer.getVideoTrack().codec() : null;
        demuxer.selectTracks(track);
    }

    @Override
    @Nullable
    public MediaPacket read() throws IOException {
        // If this fails, the packets so far stay, and the next call goes on behind them
        while (this.packets.isEmpty() || ((this.packets.size() < MAX_WAITING_PACKETS) && this.isHidden(this.packets.peekLast()))) {
            Packet next = this.demuxer.readPacket();
            if (next == null) {
                // Nothing needs hidden packets at the end of the video, and they must not look like its last picture
                this.packets.clear();
                return null;
            }
            this.packets.add(next);
        }
        Packet packet = this.packets.poll();
        long time = (this.packets.isEmpty() ? packet : this.packets.peekLast()).timestampNanos();
        return new MediaPacket(packet.data(), packet.offset(), packet.size(), toMicros(time), packet.durationNanos() / NANOS_PER_MICRO, packet.discardPaddingNanos() / NANOS_PER_MICRO, packet.keyFrame());
    }

    private boolean isHidden(Packet packet) {
        return (this.videoCodec != null) && this.videoCodec.isHidden(packet.data()[packet.offset()], packet.data()[packet.offset() + packet.size() - 1]);
    }

    @Override
    public void seek(long time) throws IOException {
        this.demuxer.seek(toNanos(time));
        this.packets.clear();
    }

    @Override
    public long findKeyFrame(long time) throws IOException {
        return toMicros(this.demuxer.findKeyFrame(toNanos(time)));
    }

    @Override
    public long findEnd() throws IOException {
        long duration = this.demuxer.findDurationNanos();
        return (duration < 0L) ? -1L : (duration / NANOS_PER_MICRO);
    }

    private static long toMicros(long nanos) {
        return Math.floorDiv(nanos + (NANOS_PER_MICRO / 2L), NANOS_PER_MICRO);
    }

    /**
     * Gives the end of the microsecond. Otherwise, going to the rounded time of a key frame could end up at the key frame before it.
     */
    private static long toNanos(long micros) {
        return (micros * NANOS_PER_MICRO) + (NANOS_PER_MICRO - 1L);
    }

    @Override
    public void close() {
        try {
            this.demuxer.close();
        } catch (IOException ignored) {
            // It only got read, so nothing can get lost
        }
    }

}
