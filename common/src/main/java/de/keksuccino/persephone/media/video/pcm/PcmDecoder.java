package de.keksuccino.persephone.media.video.pcm;

import de.keksuccino.persephone.media.util.ByteAccess;
import de.keksuccino.persephone.media.video.VideoFormatException;
import de.keksuccino.persephone.media.video.audio.AudioDecoder;
import de.keksuccino.persephone.media.video.audio.ChannelMixer;
import de.keksuccino.persephone.media.video.audio.Speaker;
import de.keksuccino.persephone.media.video.pcm.PcmFormat.Encoding;
import org.jetbrains.annotations.NotNull;

/**
 * Turns audio that isn't compressed into 16-bit samples with one or two channels. It can start at every packet, because none of them depends on others. Not thread-safe.
 */
public final class PcmDecoder implements AudioDecoder {

    /** Full scale of 16-bit samples, which is what {@link ChannelMixer} expects. */
    private static final float FLOAT_SCALE = 32768.0F;

    private final PcmFormat format;
    private final int channels;
    private final ChannelMixer mixer;
    /** The samples of every channel, before they get mixed. Only one of both arrays gets used. */
    private final int[][] integers;
    private final float[][] floats;

    /**
     * @param codecPrivate What {@link PcmFormat#toCodecPrivate()} made.
     */
    public PcmDecoder(byte @NotNull [] codecPrivate) throws VideoFormatException {
        this.format = PcmFormat.fromCodecPrivate(codecPrivate);
        this.channels = this.format.speakers().size();
        this.mixer = new ChannelMixer(this.format.sampleRate(), this.format.speakers().toArray(Speaker[]::new));
        boolean floats = this.format.encoding() == Encoding.FLOAT;
        this.integers = new int[floats ? 0 : this.channels][PcmFormat.MAX_SAMPLES_PER_PACKET];
        this.floats = new float[floats ? this.channels : 0][PcmFormat.MAX_SAMPLES_PER_PACKET];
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
        return PcmFormat.MAX_SAMPLES_PER_PACKET;
    }

    /**
     * Longer packets than {@link #getMaxSamplesPerPacket()} get cut off, and so does an incomplete frame at the end. The demuxers never give such packets.
     */
    @Override
    public int decode(byte @NotNull [] packet, int offset, int size, short @NotNull [] output, int outputOffset) {
        int frames = Math.min(PcmFormat.MAX_SAMPLES_PER_PACKET, size / this.format.getFrameSize());
        if (this.format.encoding() == Encoding.FLOAT) {
            for (int channel = 0; channel < this.channels; channel++) this.readFloats(packet, offset + (channel * this.format.bytes()), frames, this.floats[channel]);
            return this.mixer.write(this.floats, 0, frames, output, outputOffset);
        }
        for (int channel = 0; channel < this.channels; channel++) this.readIntegers(packet, offset + (channel * this.format.bytes()), frames, this.integers[channel]);
        return this.mixer.write(this.integers, this.format.bits(), 0, frames, output, outputOffset);
    }

    /**
     * Reads the samples of one channel.
     *
     * @param position Where the first one is. The next ones follow with the size of a frame between them.
     */
    private void readIntegers(byte @NotNull [] data, int position, int frames, int @NotNull [] samples) {
        int step = this.format.getFrameSize();
        boolean bigEndian = this.format.bigEndian();
        switch (this.format.bytes()) {
            case 1 -> {
                for (int i = 0; i < frames; i++, position += step) samples[i] = data[position];
            }
            case 2 -> {
                for (int i = 0; i < frames; i++, position += step) {
                    short sample = (short) ByteAccess.SHORTS.get(data, position);
                    samples[i] = bigEndian ? Short.reverseBytes(sample) : sample;
                }
            }
            case 3 -> {
                int low = bigEndian ? 2 : 0;
                int high = 2 - low;
                for (int i = 0; i < frames; i++, position += step) samples[i] = (data[position + high] << 16) | ((data[position + 1] & 0xFF) << 8) | (data[position + low] & 0xFF);
            }
            default -> {
                for (int i = 0; i < frames; i++, position += step) {
                    int sample = (int) ByteAccess.INTS.get(data, position);
                    samples[i] = bigEndian ? Integer.reverseBytes(sample) : sample;
                }
            }
        }
        this.normalize(samples, frames);
    }

    /**
     * Unsigned samples only differ in their highest bit from signed ones. The bits above it can contain anything if the sample has unused ones.
     */
    private void normalize(int @NotNull [] samples, int frames) {
        int unusedBits = Integer.SIZE - this.format.bits();
        boolean signed = this.format.encoding() == Encoding.SIGNED;
        if (signed && (this.format.bits() == (this.format.bytes() * 8))) return;
        int flip = signed ? 0 : (1 << (this.format.bits() - 1));
        for (int i = 0; i < frames; i++) samples[i] = ((samples[i] ^ flip) << unusedBits) >> unusedBits;
    }

    /**
     * Like {@link #readIntegers(byte[], int, int, int[])}.
     */
    private void readFloats(byte @NotNull [] data, int position, int frames, float @NotNull [] samples) {
        int step = this.format.getFrameSize();
        boolean bigEndian = this.format.bigEndian();
        if (this.format.bytes() == 4) {
            for (int i = 0; i < frames; i++, position += step) {
                int bits = (int) ByteAccess.INTS.get(data, position);
                samples[i] = Float.intBitsToFloat(bigEndian ? Integer.reverseBytes(bits) : bits) * FLOAT_SCALE;
            }
        } else {
            for (int i = 0; i < frames; i++, position += step) {
                long bits = (long) ByteAccess.LONGS.get(data, position);
                samples[i] = (float) Double.longBitsToDouble(bigEndian ? Long.reverseBytes(bits) : bits) * FLOAT_SCALE;
            }
        }
    }

    @Override
    public void reset() {
        this.mixer.reset();
    }

}
