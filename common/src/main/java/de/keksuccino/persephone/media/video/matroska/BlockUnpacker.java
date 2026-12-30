package de.keksuccino.persephone.media.video.matroska;

import de.keksuccino.persephone.media.subtitle.SubtitleFormat;
import de.keksuccino.persephone.media.video.container.AudioPacketLengths;
import de.keksuccino.persephone.media.video.container.AudioTrackInfo;
import de.keksuccino.persephone.media.video.container.Packet;
import de.keksuccino.persephone.media.video.container.TrackType;
import de.keksuccino.persephone.media.video.pcm.PcmFormat;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.util.Queue;

/**
 * Turns the blocks of a {@link BlockReader} into packets.<br><br>
 *
 * A block can contain several frames, but only the first one has a time. The others follow without a gap (RFC 9559, section 10.3.5), so their times are the sum of the lengths of the frames before
 * them. For audio, the frames themselves tell how long they are. The durations in the file are only rounded or average values, and most files don't have them.<br>
 * PCM has no frames that belong together, so a block can contain any length of it. Every {@link PcmFormat#MAX_SAMPLES_PER_PACKET} samples become a packet then.
 */
final class BlockUnpacker {

    private static final long NANOS_PER_SECOND = 1_000_000_000L;
    private static final long NANOS_PER_MILLI = 1_000_000L;
    private static final byte[] EMPTY = new byte[0];

    private final Segment segment;
    private final BlockReader blocks;
    private final long codecDelayNanos;
    /** NULL if the blocks have no audio. */
    @Nullable
    private final AudioPacketLengths audioLengths;
    /** If the next audio block is the first one of the file. */
    private boolean audioStart = true;
    /** When the audio really starts if that's behind the start of the video, see {@link #findSoundStart(long)}. */
    private long soundStart = Long.MIN_VALUE;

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
        this.audioStart = audioStart;
        this.soundStart = Long.MIN_VALUE;
        if (this.audioLengths != null) this.audioLengths.moveTo(audioStart);
    }

    /**
     * Returns how long the current block is, rounded up to ticks of the segment. Only for PCM, whose length depends on nothing but the size.
     */
    long getPcmTicks() {
        // Without unpacking the block, nobody knows how long it is
        if (this.blocks.getTrack().getEncoding().changesFrames()) return this.segment.toTicks(NANOS_PER_SECOND);
        int sampleRate = this.audioLengths.getSampleRate();
        return (sampleRate > 0) ? this.segment.toTicks(toNanos(this.blocks.getDataSize() / this.audioLengths.getPcmFrameSize(), sampleRate)) + 1 : 0;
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
    Packet unpack(byte @NotNull [] data, @NotNull Queue<Packet> others) throws IOException {
        TrackType type = this.blocks.getTrackType();
        long time = this.segment.toTime(this.blocks.getTime());
        if (type == TrackType.AUDIO) {
            if (this.audioStart) this.findSoundStart(time);
            time -= this.codecDelayNanos;
        }
        if (this.blocks.getLacing() != FrameLacing.NONE) {
            this.unpackLacedFrames(others, type, data, time);
            return others.poll();
        }
        ContentEncoding encoding = this.blocks.getTrack().getEncoding();
        byte[] frame = encoding.changesFrames() ? encoding.decode(data, 0, data.length) : data;
        if (frame == null || frame.length == 0) return null;
        if (type == TrackType.SUBTITLES && this.blocks.getTrack().getSubtitleFormat() == SubtitleFormat.WEBVTT) frame = this.toWebVttPacket(frame);
        int sampleRate = (type == TrackType.AUDIO) ? this.audioLengths.getSampleRate() : 0;
        int samples = (sampleRate > 0) ? this.audioLengths.next(frame, 0, frame.length) : 0;
        if (samples > PcmFormat.MAX_SAMPLES_PER_PACKET && this.audioLengths.getPcmFrameSize() > 0) {
            this.splitPcm(others, frame, 0, samples, time, this.blocks.getDiscardPaddingNanos());
            return others.poll();
        }
        long duration = (sampleRate > 0) ? toNanos(samples, sampleRate) : this.segment.toNanos(this.blocks.getDuration());
        return new Packet(type, time, duration, this.getDiscardPadding(type, time, duration, this.blocks.getDiscardPaddingNanos()), this.blocks.isKeyFrame(), frame, 0, frame.length);
    }

    private byte[] toWebVttPacket(byte[] frame) throws IOException {
        boolean official = this.blocks.getTrack().hasOfficialWebVtt();
        long time = this.segment.toNanos(this.blocks.getTime()) / NANOS_PER_MILLI;
        long duration = this.segment.toNanos(this.blocks.getDuration()) / NANOS_PER_MILLI;
        return WebVttBlocks.createPacket(official, frame, official ? this.blocks.readAddition() : null, time, duration);
    }

    /**
     * What the encoder added at the start of the audio normally is in front of the video, so nobody plays it. If the audio starts later than the video, it has to get cut off.
     *
     * @param time Time of the first block, without the delay of the codec.
     */
    private void findSoundStart(long time) {
        this.audioStart = false;
        if (time > 0 && this.codecDelayNanos > 0) this.soundStart = time;
    }

    /**
     * @param stored What the file says.
     */
    private long getDiscardPadding(TrackType type, long time, long duration, long stored) {
        return (type == TrackType.AUDIO && stored == 0 && time < this.soundStart) ? -Math.min(duration, this.soundStart - time) : stored;
    }

    /**
     * Makes several packets out of a long piece of PCM.
     *
     * @param discardPadding What has to get cut off at the end, or at the start if it's negative. That can be more than one of the packets.
     */
    private void splitPcm(Queue<Packet> packets, byte[] data, int offset, int samples, long time, long discardPadding) {
        int sampleRate = this.audioLengths.getSampleRate();
        int frameSize = this.audioLengths.getPcmFrameSize();
        long length = toNanos(samples, sampleRate);
        for (int first = 0; first < samples; first += PcmFormat.MAX_SAMPLES_PER_PACKET) {
            int count = Math.min(PcmFormat.MAX_SAMPLES_PER_PACKET, samples - first);
            long start = toNanos(first, sampleRate);
            long end = toNanos(first + count, sampleRate);
            long discarded = (discardPadding > 0) ? Math.max(0, discardPadding - (length - end)) : Math.min(0, discardPadding + start);
            discarded = Math.max(start - end, Math.min(end - start, discarded));
            packets.add(new Packet(TrackType.AUDIO, time + start, end - start, discarded, true, data, offset + first * frameSize, count * frameSize));
        }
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
            int frameSamples = (sampleRate > 0) ? this.audioLengths.next(frame, offset, size) : 0;
            samples += frameSamples;
            long end = (sampleRate > 0) ? toNanos(samples, sampleRate) : start + frameDuration;
            // It counts for the whole block (RFC 9559, section 5.1.3.5.7)
            long blockPadding = this.blocks.getDiscardPaddingNanos();
            long discardPadding = this.getDiscardPadding(type, time + start, end - start, (i == ((blockPadding < 0) ? 0 : frames - 1)) ? blockPadding : 0);
            if (frameSamples > PcmFormat.MAX_SAMPLES_PER_PACKET && this.audioLengths.getPcmFrameSize() > 0) {
                this.splitPcm(packets, frame, offset, frameSamples, time + start, discardPadding);
            } else if (size > 0) {
                packets.add(new Packet(type, time + start, end - start, discardPadding, this.blocks.isKeyFrame(), frame, offset, size));
            }
            start = end;
        }
    }

    private static long toNanos(long samples, int sampleRate) {
        return samples * NANOS_PER_SECOND / sampleRate;
    }

}
