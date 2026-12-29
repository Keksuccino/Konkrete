package de.keksuccino.persephone.media.video.container;

import de.keksuccino.persephone.media.video.AudioCodec;
import de.keksuccino.persephone.media.video.VideoFormatException;
import de.keksuccino.persephone.media.video.opus.OpusPackets;
import de.keksuccino.persephone.media.video.vorbis.VorbisPackets;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Tells how long the packets of an audio track are, one after the other, without decoding them. All codecs can switch between different lengths in the middle of a track, so only the packets themselves
 * know that.
 */
@ApiStatus.Internal
public final class AudioPacketLengths {

    private static final int UNKNOWN = -1;

    private final AudioTrackInfo track;
    /** Unknown as long as nobody needed it, because reading the headers of the codec takes a moment. */
    private int sampleRate = UNKNOWN;
    /** NULL for other codecs and for broken headers. */
    @Nullable
    private VorbisPackets vorbis;
    /** Of the last Vorbis packet, 0 if there was none yet. */
    private int previousBlockSize;
    private boolean previousMissing;

    public AudioPacketLengths(@NotNull AudioTrackInfo track) {
        this.track = track;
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
        return this.previousMissing && (this.track.codec() == AudioCodec.VORBIS);
    }

    /**
     * Returns the samples per second that {@link #next(byte[], int, int)} counts with, or 0 if it can't be used because the headers of the track are broken.
     */
    public int getSampleRate() {
        if (this.sampleRate == UNKNOWN) this.sampleRate = this.readSampleRate();
        return this.sampleRate;
    }

    private int readSampleRate() {
        if (this.track.codec() == AudioCodec.OPUS) return OpusPackets.SAMPLE_RATE;
        try {
            this.vorbis = new VorbisPackets(this.track.codecPrivate());
            return this.vorbis.getSampleRate();
        } catch (VideoFormatException ex) {
            // The decoder needs the same headers, so nobody can play this track anyway
            return 0;
        }
    }

    /**
     * Returns the number of samples per channel in the next packet, or 0 if the packet is broken.<br>
     * <b>{@link #getSampleRate()} has to get called at least once before</b>, because that reads the headers of the codec. Without them, Vorbis packets would get counted like Opus packets. If it
     * returns 0, this method can't be used at all.<br>
     * Has to get all packets of the track in their order, because the length of a Vorbis packet depends on the one before it. To go on at another position, call {@link #moveTo(boolean)} first.
     *
     * @param size Size of the packet. It's enough if the first two bytes are there.
     */
    public int next(byte @NotNull [] data, int offset, int size) {
        if (this.vorbis == null) return OpusPackets.getSamples(data, offset, size);
        int blockSize = this.vorbis.getBlockSize(data, offset, size);
        if (blockSize == 0) return 0;
        // The first packet of a track has no samples, but its length is part of the times in the file. So it gets counted like one that follows the block it was made for.
        int samples = VorbisPackets.getSamples((this.previousBlockSize > 0) ? this.previousBlockSize : this.vorbis.getPreviousBlockSize(data, offset), blockSize);
        this.previousBlockSize = blockSize;
        this.previousMissing = false;
        return samples;
    }

}
