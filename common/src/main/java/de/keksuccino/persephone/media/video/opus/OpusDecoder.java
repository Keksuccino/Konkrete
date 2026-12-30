package de.keksuccino.persephone.media.video.opus;

import de.keksuccino.persephone.media.video.VideoFormatException;
import de.keksuccino.persephone.media.video.audio.AudioDecoder;
import de.keksuccino.persephone.media.video.audio.ChannelMixer;
import org.jetbrains.annotations.NotNull;

/**
 * Decodes Opus audio (RFC 6716 with the corrections of RFC 8251), the packets of one audio track, to 16-bit samples with 48000 Hz. Surround sound gets mixed to stereo, see {@link OpusHeader} for the
 * channels that are supported. Not thread-safe.<br><br>
 *
 * Decoding can start with every packet. The first 80 ms can sound a bit different then, because frames depend on the ones before them.<br><br>
 *
 * The gain of the header is applied already, but the samples of the pre-skip stay in, although they don't belong to the sound. The demuxers include them in the times of the packets, and whoever plays
 * the samples cuts them off, see {@link OpusPackets#getPreSkip(byte[])}. Cutting them off in here too would remove a part of the sound.
 */
public final class OpusDecoder implements AudioDecoder {

    /** 20 ms. Almost all files have packets with this length. */
    private static final int USUAL_SAMPLES = 960;

    private final OpusHeader header;
    private final StreamDecoder[] streams;
    /** The samples of every channel of the sound. They are the arrays of the streams, and several channels can have the same one. */
    private final float[][] channels;
    /** Length of all arrays for samples. */
    private int maxSamples;
    private final ChannelMixer mixer;

    /**
     * @param codecPrivate The identification header, see {@link OpusHeader}. Empty if there is none.
     */
    public OpusDecoder(byte @NotNull [] codecPrivate) throws VideoFormatException {
        this.header = new OpusHeader(codecPrivate);
        this.streams = new StreamDecoder[this.header.streams];
        for (int i = 0; i < this.streams.length; i++) this.streams[i] = new StreamDecoder((i < this.header.stereoStreams) ? 2 : 1);
        this.channels = new float[this.header.mapping.length][];
        this.createChannels(USUAL_SAMPLES);
        this.mixer = new ChannelMixer(OpusPackets.SAMPLE_RATE, this.header.speakers);
    }

    /**
     * Creates the arrays for the samples of all streams, and connects them with the channels of the sound.
     */
    private void createChannels(int samples) {
        this.maxSamples = samples;
        float[][] decodedChannels = new float[this.header.streams + this.header.stereoStreams][samples];
        int count = 0;
        for (StreamDecoder stream : this.streams) {
            for (int i = 0; i < stream.output.length; i++) stream.output[i] = decodedChannels[count++];
        }
        for (int i = 0; i < this.channels.length; i++) {
            int channel = this.header.mapping[i];
            this.channels[i] = (channel == OpusHeader.SILENT) ? new float[samples] : decodedChannels[channel];
        }
    }

    @Override
    public int getChannels() {
        return this.mixer.getOutputChannels();
    }

    @Override
    public int getSampleRate() {
        return OpusPackets.SAMPLE_RATE;
    }

    @Override
    public int getMaxSamplesPerPacket() {
        return OpusPackets.MAX_SAMPLES;
    }

    @Override
    public void reset() {
        for (StreamDecoder stream : this.streams) stream.reset();
        this.mixer.reset();
    }

    @Override
    public int decode(byte @NotNull [] packet, int offset, int size, short @NotNull [] output, int outputOffset) {
        int samples = this.readStreams(packet, offset, size);
        if (samples == 0) return 0;
        if (samples > this.maxSamples) this.createChannels(samples);
        float gain = this.header.gain;
        for (StreamDecoder stream : this.streams) {
            stream.decode();
            if (gain == 1.0F) continue;
            for (float[] channel : stream.output) amplify(channel, samples, gain);
        }
        return this.mixer.write(this.channels, 0, samples, output, outputOffset);
    }

    /**
     * Splits a packet into the ones of all streams (RFC 7845, section 3). They must have the same length. If one of them is broken, the whole packet counts as broken, and no stream gets decoded.
     * Otherwise some streams would be ahead of the others.
     *
     * @return Number of samples per channel, or 0 if the packet is broken.
     */
    private int readStreams(byte @NotNull [] packet, int offset, int size) {
        int samples = 0;
        int position = offset;
        for (int i = 0; i < this.streams.length; i++) {
            StreamDecoder stream = this.streams[i];
            int streamSamples = stream.read(packet, position, (offset + size) - position, i < (this.streams.length - 1));
            if ((streamSamples == 0) || ((i > 0) && (streamSamples != samples))) return 0;
            samples = streamSamples;
            position = stream.getPacketEnd();
        }
        return samples;
    }

    private static void amplify(float @NotNull [] samples, int count, float gain) {
        for (int i = 0; i < count; i++) samples[i] *= gain;
    }

    /**
     * The values of {@link StreamDecoder#getFinalRange()} for all streams, combined like encoders do it.
     */
    int getFinalRange() {
        int range = 0;
        for (StreamDecoder stream : this.streams) range ^= stream.getFinalRange();
        return range;
    }

}
