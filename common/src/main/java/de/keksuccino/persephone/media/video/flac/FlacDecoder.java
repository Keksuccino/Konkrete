package de.keksuccino.persephone.media.video.flac;

import de.keksuccino.persephone.media.video.VideoFormatException;
import de.keksuccino.persephone.media.video.audio.AudioDecoder;
import de.keksuccino.persephone.media.video.audio.ChannelMixer;
import de.keksuccino.persephone.media.video.audio.Speaker;
import org.jetbrains.annotations.NotNull;

/**
 * Decodes FLAC audio (RFC 9639), the packets of one audio track, to 16-bit samples. Not thread-safe.<br><br>
 *
 * FLAC doesn't lose anything, so mono and stereo sound with up to 16 bits comes out exactly like the original. More bits get rounded, and more than two channels get mixed to stereo, see
 * {@link ChannelMixer}.<br><br>
 *
 * Packets don't depend on each other. So the sound is right from the first sample on, no matter where decoding starts.
 */
public final class FlacDecoder implements AudioDecoder {

    /**
     * The least space for the samples of a packet. The headers tell how long the longest frame is, but in files that got joined, they only belong to the first part. All frames that normal encoders make
     * fit into this.
     */
    private static final int COMMON_MAX_SAMPLES = 16384;
    /** Broken headers can have any sample rate, and players need memory for the samples of a second. The largest one is the limit of the format. */
    private static final int MIN_SAMPLE_RATE = 1000;
    private static final int MAX_SAMPLE_RATE = (1 << 20) - 1;
    /**
     * How many times higher than the sample rate of the track the one of a frame can be. That's enough for files that got joined. Converting between rates that are even further apart would need a lot of
     * memory and time.
     */
    private static final int MAX_RATE_RATIO = 32;

    private final int channelMask;
    private final FrameDecoder frameDecoder;
    private final ChannelMixer mixer;
    /** For frames that don't tell their own one. */
    private final int sampleRate;
    private final int maxSamples;
    /** The format of the last frame. */
    private int frameSampleRate;
    private int frameChannels;

    /**
     * @param codecPrivate The signature "fLaC" and the metadata blocks, see {@link FlacHeaders}.
     * @param channels What the video file tells about the number of channels. Only used if the metadata blocks don't have it.
     * @param sampleRate What the video file tells about the samples per second. Only used if the metadata blocks don't have it.
     */
    public FlacDecoder(byte @NotNull [] codecPrivate, int channels, double sampleRate) throws VideoFormatException {
        FlacHeaders headers = new FlacHeaders(codecPrivate);
        this.channelMask = headers.channelMask;
        this.frameDecoder = new FrameDecoder(headers.bits);
        this.sampleRate = (headers.sampleRate != 0) ? headers.sampleRate : (int) sampleRate;
        this.maxSamples = Math.max(headers.maxBlockSize, COMMON_MAX_SAMPLES);
        this.frameSampleRate = this.sampleRate;
        this.frameChannels = (headers.channels != 0) ? headers.channels : channels;
        if (!isValid(this.sampleRate) || (this.frameChannels < 1) || (this.frameChannels > FrameHeader.MAX_CHANNELS)) throw new VideoFormatException(VideoFormatException.Problem.BROKEN_DATA, "FLAC track has no valid sample rate or number of channels");
        this.mixer = new ChannelMixer(this.sampleRate, Speaker.fromMask(this.frameChannels, this.channelMask));
    }

    private static boolean isValid(int sampleRate) {
        return (sampleRate >= MIN_SAMPLE_RATE) && (sampleRate <= MAX_SAMPLE_RATE);
    }

    @Override
    public int getChannels() {
        return this.mixer.getOutputChannels();
    }

    @Override
    public int getSampleRate() {
        return this.mixer.getSampleRate();
    }

    @Override
    public int getMaxSamplesPerPacket() {
        return this.maxSamples;
    }

    @Override
    public void reset() {
        this.mixer.reset();
    }

    @Override
    public int decode(byte @NotNull [] packet, int offset, int size, short @NotNull [] output, int outputOffset) {
        FrameDecoder frameDecoder = this.frameDecoder;
        frameDecoder.start(packet, offset, size);
        int samples = 0;
        boolean formatChanged = false;
        // A packet is normally a single frame
        while (frameDecoder.decodeNext()) {
            FrameHeader header = frameDecoder.header;
            int sampleRate = (header.sampleRate != 0) ? header.sampleRate : this.sampleRate;
            if ((sampleRate != this.frameSampleRate) || (header.channels != this.frameChannels)) {
                // Every new sample rate needs some time. Frames can be tiny, so a broken packet with thousands of different ones would block the decoder for minutes
                if (formatChanged || !this.changeFormat(sampleRate, header.channels)) break;
                formatChanged = true;
            }
            if (this.mixer.getMaxFrames(header.blockSize, sampleRate) > (this.maxSamples - samples)) break;
            samples += this.mixer.write(frameDecoder.samples, frameDecoder.bits, 0, header.blockSize, output, outputOffset + (samples * this.mixer.getOutputChannels()));
        }
        return samples;
    }

    /**
     * Only files that got joined have frames with different formats. The mixer converts them, so the output keeps its format.
     *
     * @return False if the format isn't valid.
     */
    private boolean changeFormat(int sampleRate, int channels) {
        if (!isValid(sampleRate) || (sampleRate > ((long) MAX_RATE_RATIO * this.sampleRate))) return false;
        this.frameSampleRate = sampleRate;
        this.frameChannels = channels;
        this.mixer.setFormat(sampleRate, Speaker.fromMask(channels, this.channelMask));
        return true;
    }

}
