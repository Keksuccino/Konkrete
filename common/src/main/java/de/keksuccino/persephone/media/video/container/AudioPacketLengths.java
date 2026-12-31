package de.keksuccino.persephone.media.video.container;

import de.keksuccino.persephone.media.video.AudioCodec;
import de.keksuccino.persephone.media.video.VideoFormatException;
import de.keksuccino.persephone.media.video.ac3.Ac3Packets;
import de.keksuccino.persephone.media.video.flac.FlacPackets;
import de.keksuccino.persephone.media.video.mp3.Mp3Packets;
import de.keksuccino.persephone.media.video.opus.OpusPackets;
import de.keksuccino.persephone.media.video.pcm.PcmFormat;
import de.keksuccino.persephone.media.video.vorbis.VorbisPackets;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Tells how long the packets of an audio track are, one after the other, without decoding them. Most codecs can switch between different lengths in the middle of a track, so only the packets themselves
 * know that.
 */
@ApiStatus.Internal
public final class AudioPacketLengths {

    private static final int UNKNOWN = -1;

    private final AudioTrackInfo track;
    private final AudioCodec codec;
    /** Unknown as long as nobody needed it, because reading the headers of the codec takes a moment. */
    private int sampleRate = UNKNOWN;
    /** NULL for other codecs and for broken headers. */
    @Nullable
    private VorbisPackets vorbis;
    /** Of the last Vorbis packet, 0 if there was none yet. */
    private int previousBlockSize;
    private boolean previousMissing;
    /** 0 for all other codecs. */
    private int pcmFrameSize;

    public AudioPacketLengths(@NotNull AudioTrackInfo track) {
        this.track = track;
        this.codec = track.codec();
    }

    /**
     * Has to be called before the packets continue at another position.
     *
     * @param trackStart If the next packet is the first one of the track.
     */
    public void moveTo(boolean trackStart) {
        this.previousBlockSize = 0;
        this.previousMissing = !trackStart;
    }

    /**
     * If the length of the next packet can be wrong by a few milliseconds, because it depends on the packet before it, which is unknown. That's the case for Vorbis after going to another position.
     */
    public boolean isPreviousMissing() {
        return this.previousMissing && (this.codec == AudioCodec.VORBIS);
    }

    /**
     * Returns the samples per second that {@link #next(byte[], int, int)} counts with, or 0 if it can't be used because the headers of the track are broken.
     */
    public int getSampleRate() {
        if (this.sampleRate == UNKNOWN) this.sampleRate = this.readSampleRate();
        return this.sampleRate;
    }

    private int readSampleRate() {
        try {
            return switch (this.codec) {
                case OPUS -> OpusPackets.SAMPLE_RATE;
                case VORBIS -> {
                    this.vorbis = new VorbisPackets(this.track.codecPrivate());
                    yield this.vorbis.getSampleRate();
                }
                case FLAC -> FlacPackets.getSampleRate(this.track.codecPrivate());
                case PCM -> {
                    PcmFormat format = PcmFormat.fromCodecPrivate(this.track.codecPrivate());
                    this.pcmFrameSize = format.getFrameSize();
                    yield format.sampleRate();
                }
                // The demuxers took it from the first packet
                case MP3, AC3, EAC3 -> (int) Math.round(this.track.sampleRate());
            };
        } catch (VideoFormatException ex) {
            // The decoder needs the same headers, so nobody can play this track anyway
            return 0;
        }
    }

    /**
     * Returns the number of samples per channel in the next packet, or 0 if the packet is broken.<br>
     * <b>{@link #getSampleRate()} has to get called at least once before</b>, because that reads the headers of the codec. If it returns 0, this method can't be used at all.<br>
     * Has to get all packets of the track in their order, because the length of a Vorbis packet depends on the one before it. To go on at another position, call {@link #moveTo(boolean)} first.
     *
     * @param size Size of the packet. For Vorbis and Opus, it's enough if the first two bytes are there.
     */
    public int next(byte @NotNull [] data, int offset, int size) {
        return switch (this.codec) {
            case OPUS -> OpusPackets.getSamples(data, offset, size);
            case VORBIS -> this.nextVorbisPacket(data, offset, size);
            case FLAC -> FlacPackets.getSamples(data, offset, size);
            case PCM -> size / this.pcmFrameSize;
            case AC3, EAC3 -> Ac3Packets.getSamples(data, offset, size);
            case MP3 -> Mp3Packets.getSamples(data, offset, size);
        };
    }

    /**
     * Returns how many bytes of PCM belong to the same moment, or 0 for all other codecs. {@link #getSampleRate()} has to get called before.
     */
    public int getPcmFrameSize() {
        return this.pcmFrameSize;
    }

    private int nextVorbisPacket(byte[] data, int offset, int size) {
        int blockSize = this.vorbis.getBlockSize(data, offset, size);
        if (blockSize == 0) return 0;
        // The first packet of a track has no samples, but its length is part of the times in the file. So it gets counted like one that follows the block it was made for.
        int samples = VorbisPackets.getSamples((this.previousBlockSize > 0) ? this.previousBlockSize : this.vorbis.getPreviousBlockSize(data, offset), blockSize);
        this.previousBlockSize = blockSize;
        this.previousMissing = false;
        return samples;
    }

}
