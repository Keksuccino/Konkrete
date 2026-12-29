package de.keksuccino.persephone.media.video.opus;

import de.keksuccino.persephone.media.video.VideoFormatException;
import de.keksuccino.persephone.media.video.audio.AudioDecoder;
import de.keksuccino.persephone.media.video.audio.PcmSamples;
import org.jetbrains.annotations.NotNull;

/**
 * Decodes Opus audio (RFC 6716 with the corrections of RFC 8251), the packets of one audio track, to 16-bit samples with 48000 Hz. Not thread-safe.<br><br>
 *
 * Decoding can start with every packet. The first 80 ms can sound a bit different then, because frames depend on the ones before them.<br><br>
 *
 * The gain of the header is applied already, but the samples of the pre-skip stay in, although they don't belong to the sound. The demuxers include them in the times of the packets, and whoever plays
 * the samples cuts them off, see {@link OpusPackets#getPreSkip(byte[])}. Cutting them off in here too would remove a part of the sound.
 */
public final class OpusDecoder implements AudioDecoder {

    private final OpusHeader header;
    private final PacketFrames frames = new PacketFrames();
    private final FrameDecoder frameDecoder;

    /**
     * @param codecPrivate The identification header, see {@link OpusHeader}. Empty if there is none.
     */
    public OpusDecoder(byte @NotNull [] codecPrivate) throws VideoFormatException {
        this.header = new OpusHeader(codecPrivate);
        this.frameDecoder = new FrameDecoder(this.header.channels);
    }

    @Override
    public int getChannels() {
        return this.header.channels;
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
        this.frameDecoder.reset();
    }

    @Override
    public int decode(byte @NotNull [] packet, int offset, int size, short @NotNull [] output, int outputOffset) {
        PacketFrames frames = this.frames;
        if (!frames.read(packet, offset, size)) return 0;
        Configuration configuration = Configuration.of(packet[offset]);
        int codedChannels = ((packet[offset] & 4) != 0) ? 2 : 1;
        int channels = this.header.channels;
        int samples = configuration.samples();
        int position = outputOffset;
        for (int i = 0; i < frames.count; i++) {
            this.frameDecoder.decode(packet, frames.offsets[i], frames.sizes[i], configuration, codedChannels);
            for (int channel = 0; channel < channels; channel++) this.write(this.frameDecoder.output[channel], samples, output, position + channel);
            position += samples * channels;
        }
        return frames.count * samples;
    }

    /**
     * Applies the gain and converts the samples of one channel to 16 bits.
     */
    private void write(float @NotNull [] samples, int count, short @NotNull [] output, int start) {
        int step = this.header.channels;
        float gain = this.header.gain;
        int position = start;
        for (int i = 0; i < count; i++) {
            output[position] = PcmSamples.toSample(samples[i] * gain);
            position += step;
        }
    }

    /**
     * See {@link FrameDecoder#getFinalRange()}. It belongs to the last frame of the last packet.
     */
    int getFinalRange() {
        return this.frameDecoder.getFinalRange();
    }

}
