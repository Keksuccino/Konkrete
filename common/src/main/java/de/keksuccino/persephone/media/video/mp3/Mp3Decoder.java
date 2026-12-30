package de.keksuccino.persephone.media.video.mp3;

import de.keksuccino.persephone.media.video.VideoFormatException;
import de.keksuccino.persephone.media.video.audio.AudioDecoder;
import de.keksuccino.persephone.media.video.audio.ChannelMixer;
import de.keksuccino.persephone.media.video.audio.Speaker;
import org.jetbrains.annotations.NotNull;

/**
 * Decodes MP3 audio, the packets of one audio track, to 16-bit samples: Layer III of MPEG-1, MPEG-2 and MPEG-2.5 with all bitrates and sample rates. Not thread-safe.<br><br>
 *
 * Every complete frame gives 1152 or 576 samples, from the first one on. The first 529 samples of a track are the delay of the filterbanks, and encoders add even more in front of the sound. The containers
 * know about that, and the times of their packets already include it.<br><br>
 *
 * The data of a frame can start several frames earlier. After {@link #reset()}, frames whose data isn't complete are silent. How long that takes depends on the bitrate, but normally it's less than 10
 * frames.
 */
public final class Mp3Decoder implements AudioDecoder {

    /** Enough for all frames of a packet. If their sample rate gets converted, there can be more samples than that. Then the last frames get left out. */
    private static final int MAX_SAMPLES = Mp3Packets.MAX_FRAMES * FrameDecoder.MAX_SAMPLES;
    private static final Speaker[][] SPEAKERS = { Speaker.getDefaults(1), Speaker.getDefaults(2) };

    private final ChannelMixer mixer;
    private final FrameDecoder frameDecoder = new FrameDecoder();

    /**
     * The header of every frame has its own sample rate and number of channels. But the decoder needs to know them before the first frame comes, so {@link Mp3Packets} has methods that find them out.
     *
     * @param sampleRate Samples per second of the output. Frames with another sample rate get converted.
     * @param channels Number of channels of the output, 1 or 2. Frames with another number get converted.
     */
    public Mp3Decoder(int sampleRate, int channels) throws VideoFormatException {
        if ((channels < 1) || (channels > FrameDecoder.MAX_CHANNELS)) throw new VideoFormatException(VideoFormatException.Problem.AUDIO_CHANNELS, channels);
        if (!FrameHeader.isSampleRate(sampleRate)) throw new VideoFormatException(VideoFormatException.Problem.BROKEN_DATA, "MP3 sample rate " + sampleRate);
        this.mixer = new ChannelMixer(sampleRate, SPEAKERS[channels - 1]);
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
        return MAX_SAMPLES;
    }

    @Override
    public void reset() {
        this.frameDecoder.reset();
        this.mixer.reset();
    }

    @Override
    public int decode(byte @NotNull [] packet, int offset, int size, short @NotNull [] output, int outputOffset) {
        int end = offset + size;
        int position = FrameFinder.find(packet, offset, end);
        if (position < 0) {
            // The whole frame is lost, so the next one doesn't continue where the last one ended
            this.reset();
            return 0;
        }
        int samples = 0;
        int frameEnd = position;
        for (int i = 0; (i < Mp3Packets.MAX_FRAMES) && (position >= 0); i++) {
            int header = FrameFinder.getHeader(packet, position);
            int frameSamples = FrameHeader.getSamples(header);
            int frameRate = FrameHeader.getSampleRate(header);
            if ((samples + this.mixer.getMaxFrames(frameSamples, frameRate)) > MAX_SAMPLES) break;
            frameEnd = position + FrameFinder.getLength(packet, position, end);
            this.frameDecoder.decode(packet, position, frameEnd, header);
            this.mixer.setFormat(frameRate, SPEAKERS[FrameHeader.getChannels(header) - 1]);
            samples += this.mixer.write(this.frameDecoder.samples, 0, frameSamples, output, outputOffset + (samples * this.getChannels()));
            position = FrameFinder.find(packet, frameEnd, end);
        }
        // Another frame that is cut, or more of them than allowed
        if (FrameFinder.isHeader(packet, frameEnd, end)) this.frameDecoder.loseMainData();
        return samples;
    }

}
