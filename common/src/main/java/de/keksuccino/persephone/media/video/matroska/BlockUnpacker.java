package de.keksuccino.persephone.media.video.matroska;

import de.keksuccino.persephone.media.video.container.AudioPacketLengths;
import de.keksuccino.persephone.media.video.container.AudioTrackInfo;
import de.keksuccino.persephone.media.video.container.Packet;
import de.keksuccino.persephone.media.video.container.TrackType;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Queue;

/**
 * Turns the blocks of a {@link BlockReader} into packets.<br><br>
 *
 * A block can contain several frames, but only the first one has a time. The others follow without a gap (RFC 9559, section 10.3.5), so their times are the sum of the lengths of the frames before
 * them. For audio, the frames themselves tell how long they are. The durations in the file are only rounded or average values, and most files don't have them.
 */
final class BlockUnpacker {

    private static final long NANOS_PER_SECOND = 1_000_000_000L;
    private static final byte[] EMPTY = new byte[0];

    private final Segment segment;
    private final BlockReader blocks;
    private final long codecDelayNanos;
    /** NULL if the blocks have no audio. */
    @Nullable
    private final AudioPacketLengths audioLengths;

    /**
     * @param audioTrack The track that the audio blocks belong to, NULL if there are none.
     */
    BlockUnpacker(@NotNull Segment segment, @NotNull BlockReader blocks, @Nullable AudioTrackInfo audioTrack) {
        this.segment = segment;
        this.blocks = blocks;
        this.codecDelayNanos = (audioTrack != null) ? audioTrack.codecDelayNanos() : 0;
        this.audioLengths = (audioTrack != null) ? new AudioPacketLengths(audioTrack) : null;
    }

    /**
     * Has to be called when the blocks continue at another position.
     *
     * @param audioStart If the next audio block is the first one of the file.
     */
    void moveTo(boolean audioStart) {
        if (this.audioLengths != null) this.audioLengths.moveTo(audioStart);
    }

    /**
     * If the times inside of the next audio block can be a few milliseconds wrong, because they depend on the block before it, which didn't get read.
     */
    boolean isPreviousAudioMissing() {
        return this.audioLengths != null && this.audioLengths.isPreviousMissing();
    }

    /**
     * Returns the first packet of the current block, or NULL if the block is broken.<br>
     * All audio blocks have to come in their order, because the length of a Vorbis packet depends on the one before it. To go on at another position, call {@link #moveTo(boolean)} first.
     *
     * @param data What {@link BlockReader#readData()} gives. The packets normally use this array without a copy, so it must not get changed.
     * @param others Gets the other packets of the block. Nearly all blocks only have one, so this way they don't have to go through the queue. <b>Has to be empty</b>, otherwise this can return an old
     * packet from it.
     */
    @Nullable
    Packet unpack(byte @NotNull [] data, @NotNull Queue<Packet> others) {
        TrackType type = this.blocks.getTrackType();
        long time = this.segment.toTime(this.blocks.getTime()) - ((type == TrackType.AUDIO) ? this.codecDelayNanos : 0);
        if (this.blocks.getLacing() != FrameLacing.NONE) {
            this.unpackLacedFrames(others, type, data, time);
            return others.poll();
        }
        ContentEncoding encoding = this.blocks.getTrack().getEncoding();
        byte[] frame = encoding.changesFrames() ? encoding.decode(data, 0, data.length) : data;
        if (frame == null || frame.length == 0) return null;
        int sampleRate = (type == TrackType.AUDIO) ? this.audioLengths.getSampleRate() : 0;
        long duration = (sampleRate > 0) ? toNanos(this.audioLengths.next(frame, 0, frame.length), sampleRate) : this.segment.toNanos(this.blocks.getDuration());
        return new Packet(type, time, duration, this.blocks.getDiscardPaddingNanos(), this.blocks.isKeyFrame(), frame, 0, frame.length);
    }

    private void unpackLacedFrames(Queue<Packet> packets, TrackType type, byte[] data, long time) {
        int[] offsets = FrameLacing.split(data, this.blocks.getLacing());
        if (offsets == null) return;
        int frames = offsets.length - 1;
        int sampleRate = (type == TrackType.AUDIO) ? this.audioLengths.getSampleRate() : 0;
        long defaultDuration = this.blocks.getTrack().getDefaultDurationNanos();
        long frameDuration = (defaultDuration > 0) ? defaultDuration : this.segment.toNanos(this.blocks.getDuration()) / frames;
        ContentEncoding encoding = this.blocks.getTrack().getEncoding();
        long samples = 0;
        long start = 0;
        // A few kilobytes can get unpacked to the maximum size, 256 times in a single block. So the limit counts for all frames together
        long totalSize = 0;
        for (int i = 0; i < frames && totalSize <= ContentEncoding.MAX_FRAME_SIZE; i++) {
            byte[] frame = data;
            int offset = offsets[i];
            int size = offsets[i + 1] - offset;
            if (encoding.changesFrames()) {
                frame = encoding.decode(data, offset, size);
                // Broken
                if (frame == null) frame = EMPTY;
                offset = 0;
                size = frame.length;
            }
            totalSize += size;
            // Adding up samples instead of nanoseconds keeps the rounding errors from adding up
            if (sampleRate > 0) samples += this.audioLengths.next(frame, offset, size);
            long end = (sampleRate > 0) ? toNanos(samples, sampleRate) : start + frameDuration;
            long discardPadding = (i == frames - 1) ? this.blocks.getDiscardPaddingNanos() : 0;
            if (size > 0) packets.add(new Packet(type, time + start, end - start, discardPadding, this.blocks.isKeyFrame(), frame, offset, size));
            start = end;
        }
    }

    private static long toNanos(long samples, int sampleRate) {
        return samples * NANOS_PER_SECOND / sampleRate;
    }

}
