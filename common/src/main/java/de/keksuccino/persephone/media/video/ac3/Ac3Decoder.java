package de.keksuccino.persephone.media.video.ac3;

import de.keksuccino.persephone.media.video.VideoFormatException;
import de.keksuccino.persephone.media.video.audio.AudioDecoder;
import de.keksuccino.persephone.media.video.audio.ChannelMixer;
import de.keksuccino.persephone.media.video.audio.ChecksumTrust;
import de.keksuccino.persephone.media.video.audio.Crc16;
import de.keksuccino.persephone.media.video.audio.PacketBitReader;
import de.keksuccino.persephone.media.video.audio.Speaker;
import org.jetbrains.annotations.NotNull;
import java.util.Arrays;

/**
 * Decodes AC-3 audio, the packets of one audio track, to 16-bit samples. Not thread-safe. The docs of the {@link de.keksuccino.persephone.media.video.ac3} package explain all steps and words.<br><br>
 *
 * <b>Every channel always gets decoded completely, and only the finished samples get mixed to stereo by the {@link ChannelMixer}.</b> That must stay like this, also for channels that nobody hears in
 * the end. Mixing the spectrums would save a few transforms, but there are patents on ways to do that.<br><br>
 *
 * Decoding can start with every packet. Only its first 256 samples depend on the packet before it, and they fade in if there is none.
 */
public final class Ac3Decoder implements AudioDecoder {

    private final ChannelMixer mixer;
    private final PacketBitReader reader = new PacketBitReader();
    private final Crc16 crc = new Crc16();
    private final ChecksumTrust checksumTrust = new ChecksumTrust();
    private final FrameHeader header = new FrameHeader();
    private final BlockDecoder blockDecoder = new BlockDecoder(this.reader, this.header);
    private final BlockSynthesis synthesis = new BlockSynthesis();
    /** The finished samples of every channel of a frame. */
    private final float[][] samples = new float[BlockDecoder.MAX_CHANNELS][Ac3Packets.FRAME_SAMPLES];
    /** The format of the last frame. */
    private int frameSampleRate;
    private Speaker[] frameSpeakers;

    /**
     * AC-3 has no setup data, so the format has to come from the first packet, see {@link Ac3Packets}. The output always stays the same, also if there are frames with another format later.
     *
     * @param sampleRate Samples per second.
     * @param channels Number of channels, including the one for low frequencies. The output is mono if there is only one, otherwise it's stereo.
     * @throws VideoFormatException If AC-3 can't have this sample rate or number of channels.
     */
    public Ac3Decoder(int sampleRate, int channels) throws VideoFormatException {
        if ((channels < 1) || (channels > BlockDecoder.MAX_CHANNELS)) throw new VideoFormatException(VideoFormatException.Problem.AUDIO_CHANNELS, channels);
        if (!Ac3Packets.isSampleRate(sampleRate)) throw new VideoFormatException(VideoFormatException.Problem.BROKEN_DATA, "AC-3 sample rate " + sampleRate);
        this.frameSampleRate = sampleRate;
        this.frameSpeakers = ((channels == 1) ? ChannelMode.MONO : ChannelMode.STEREO).getSpeakers(false);
        this.mixer = new ChannelMixer(sampleRate, this.frameSpeakers);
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
        return Ac3Packets.MAX_FRAMES * this.mixer.getMaxFrames(Ac3Packets.FRAME_SAMPLES, Ac3Packets.MIN_SAMPLE_RATE);
    }

    @Override
    public void reset() {
        this.synthesis.reset();
        this.mixer.reset();
    }

    @Override
    public int decode(byte @NotNull [] packet, int offset, int size, short @NotNull [] output, int outputOffset) {
        int written = 0;
        boolean intact = false;
        int position = offset;
        int end = offset + size;
        for (int frame = 0; frame < Ac3Packets.MAX_FRAMES; frame++) {
            int frameSize = Ac3Packets.getFrameSize(packet, position, end - position);
            if (frameSize == 0) break;
            if (this.decodeFrame(packet, position, frameSize)) {
                intact = true;
            } else {
                // If the packet has other frames, they still have to be at the right time
                for (float[] channel : this.samples) Arrays.fill(channel, 0.0F);
                this.synthesis.reset();
            }
            written += this.mixer.write(this.samples, 0, Ac3Packets.FRAME_SAMPLES, output, outputOffset + (written * this.getChannels()));
            position += frameSize;
        }
        if (intact) return written;
        this.synthesis.reset();
        return 0;
    }

    /**
     * Decodes a frame to {@link #samples}, and prepares the mixer for it.
     *
     * @return False if the frame is broken.
     */
    private boolean decodeFrame(byte @NotNull [] packet, int offset, int size) {
        if (!this.isIntact(packet, offset, size)) return false;
        // The last two bytes are the checksum
        this.reader.start(packet, offset, size - 2);
        this.header.read(this.reader);
        int sampleRate = Ac3Packets.getSampleRate(packet, offset, size);
        Speaker[] speakers = this.header.mode.getSpeakers(this.header.lowFrequency);
        // The channels have other numbers if the mode is different, so their last blocks don't belong together
        if ((sampleRate != this.frameSampleRate) || (speakers != this.frameSpeakers)) this.synthesis.reset();
        this.frameSampleRate = sampleRate;
        this.frameSpeakers = speakers;
        // The first checksum is different in every frame
        this.blockDecoder.startFrame(((packet[offset + 2] & 0xFF) << 8) | (packet[offset + 3] & 0xFF));
        for (int block = 0; block < BlockDecoder.BLOCKS; block++) {
            if (!this.blockDecoder.decode(block == 0)) return false;
            for (int channel = 0; channel < speakers.length; channel++) {
                this.synthesis.write(channel, this.blockDecoder.spectrums[channel], this.blockDecoder.shortBlocks[channel], this.samples[channel], block * BlockSynthesis.BLOCK_SAMPLES);
            }
        }
        this.mixer.setFormat(sampleRate, speakers);
        this.mixer.setLevels(this.header.centerLevel, this.header.surroundLevel);
        return true;
    }

    /**
     * Checks crc2, which covers the whole frame except for the sync word (section 6.10.1). The other one, crc1, only covers the first part of it, for decoders that can't wait for the rest.
     */
    private boolean isIntact(byte @NotNull [] packet, int offset, int size) {
        return this.checksumTrust.isIntact(this.crc.calculate(packet, offset + 2, offset + size) == 0);
    }

}
