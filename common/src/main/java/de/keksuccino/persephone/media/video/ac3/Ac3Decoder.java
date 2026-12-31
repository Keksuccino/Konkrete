package de.keksuccino.persephone.media.video.ac3;

import de.keksuccino.persephone.media.video.VideoFormatException;
import de.keksuccino.persephone.media.video.audio.AudioDecoder;
import de.keksuccino.persephone.media.video.audio.ChannelMixer;
import de.keksuccino.persephone.media.video.audio.ChecksumTrust;
import de.keksuccino.persephone.media.video.audio.Crc16;
import de.keksuccino.persephone.media.video.audio.Speaker;
import org.jetbrains.annotations.NotNull;
import java.util.Arrays;

/**
 * Decodes AC-3 and E-AC-3 audio, the packets of one audio track, to 16-bit samples. A track can have both of them, because E-AC-3 is an extended version of AC-3. Not thread-safe. The docs of the
 * {@link de.keksuccino.persephone.media.video.ac3} package explain all steps and words.<br><br>
 *
 * <b>Every channel always gets decoded completely, and only the finished samples get mixed to stereo by the {@link ChannelMixer}.</b> That must stay like this, also for channels that are silent or that
 * nobody hears in the end. Leaving them out or mixing the spectrums would save a few transforms, but there are patents on ways to do that. {@link FrameSynthesis} has another rule like this.<br><br>
 *
 * Decoding can start with every packet. Its first 256 samples depend on the packet before it, and they fade in if there is none. In E-AC-3, the packet before can also tell a part that the
 * {@link TransientRepair} replaces. Without it, a bit of noise stays in front of a sudden sound.
 */
public final class Ac3Decoder implements AudioDecoder {

    private final ChannelMixer mixer;
    private final Crc16 crc = new Crc16();
    private final ChecksumTrust checksumTrust = new ChecksumTrust();
    private final NoiseGenerator noise = new NoiseGenerator();
    private final FrameReader frame = new FrameReader(this.noise);
    private final FrameSynthesis synthesis = new FrameSynthesis(this.noise);
    /** The finished samples of every channel of a frame. */
    private final float[][] samples = new float[FrameReader.MAX_CHANNELS][FrameReader.MAX_BLOCKS * BlockSynthesis.BLOCK_SAMPLES];
    /** The format of the last frame. */
    private int frameSampleRate;
    private Speaker[] frameSpeakers;

    /**
     * There is no setup data, so the format has to come from the first packet, see {@link Ac3Packets}. The output always stays the same, also if there are frames with another format later.
     *
     * @param sampleRate Samples per second.
     * @param channels Number of channels, including the one for low frequencies. The output is mono if there is only one, otherwise it's stereo.
     * @throws VideoFormatException If AC-3 can't have this sample rate or number of channels.
     */
    public Ac3Decoder(int sampleRate, int channels) throws VideoFormatException {
        if ((channels < 1) || (channels > Ac3Packets.MAX_PROGRAM_CHANNELS)) throw new VideoFormatException(VideoFormatException.Problem.AUDIO_CHANNELS, channels);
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
        // Every frame gets written on its own, and the shortest ones have a single block
        return (Ac3Packets.MAX_SAMPLES / BlockSynthesis.BLOCK_SAMPLES) * this.mixer.getMaxFrames(BlockSynthesis.BLOCK_SAMPLES, Ac3Packets.MIN_SAMPLE_RATE);
    }

    @Override
    public void reset() {
        this.synthesis.reset();
        this.mixer.reset();
    }

    @Override
    public int decode(byte @NotNull [] packet, int offset, int size, short @NotNull [] output, int outputOffset) {
        int end = offset + size;
        int read = 0;
        int written = 0;
        boolean intact = false;
        int position = Ac3Packets.findFrame(packet, offset, end);
        // The packet only has frames that don't get decoded. The next one of the main program still belongs to the last one
        if ((position == Ac3Packets.NOT_FOUND) && (Ac3Packets.getFrameSize(packet, offset, size) != 0)) return 0;
        while (position != Ac3Packets.NOT_FOUND) {
            int frameSize = Ac3Packets.getFrameSize(packet, position, end - position);
            int frameSamples = Ac3Packets.getFrameSamples(packet, position);
            read += frameSamples;
            if (read > Ac3Packets.MAX_SAMPLES) break;
            if (this.decodeFrame(packet, position, frameSize)) {
                intact = true;
            } else {
                // If the packet has other frames, they still have to be at the right time. So the silence has to be as long as the frame, which depends on its sample rate
                for (float[] channel : this.samples) Arrays.fill(channel, 0, frameSamples, 0.0F);
                this.frameSampleRate = Ac3Packets.getSampleRate(packet, position, frameSize);
                this.mixer.setFormat(this.frameSampleRate, this.frameSpeakers);
                this.synthesis.reset();
            }
            written += this.mixer.write(this.samples, 0, frameSamples, output, outputOffset + (written * this.getChannels()));
            position = Ac3Packets.findFrame(packet, position + frameSize, end);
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
        // The checksum at the end is different in every frame
        this.noise.start(((packet[(offset + size) - 2] & 0xFF) << 8) | (packet[(offset + size) - 1] & 0xFF));
        if (!this.frame.read(packet, offset, size)) return false;
        FrameHeader header = this.frame.header;
        int sampleRate = Ac3Packets.getSampleRate(packet, offset, size);
        Speaker[] speakers = header.mode.getSpeakers(header.lowFrequency);
        // The channels have other numbers if the mode is different, so their last blocks don't belong together
        if ((sampleRate != this.frameSampleRate) || (speakers != this.frameSpeakers)) this.synthesis.reset();
        this.frameSampleRate = sampleRate;
        this.frameSpeakers = speakers;
        this.synthesis.write(this.frame, this.samples);
        this.mixer.setFormat(sampleRate, speakers);
        this.mixer.setLevels(header.centerLevel, header.surroundLevel, header.lowFrequencyLevel);
        return true;
    }

    /**
     * Checks crc2, which covers the whole frame except for the sync word (sections 6.10.1 and E.2.2). AC-3 also has crc1 for the first part of the frame, for decoders that can't wait for the rest.
     */
    private boolean isIntact(byte @NotNull [] packet, int offset, int size) {
        return this.checksumTrust.isIntact(this.crc.calculate(packet, offset + 2, offset + size) == 0);
    }

}
