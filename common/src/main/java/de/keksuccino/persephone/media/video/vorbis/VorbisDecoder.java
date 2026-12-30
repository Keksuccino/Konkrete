package de.keksuccino.persephone.media.video.vorbis;

import de.keksuccino.persephone.media.video.VideoFormatException;
import de.keksuccino.persephone.media.video.audio.AudioDecoder;
import de.keksuccino.persephone.media.video.audio.ChannelMixer;
import de.keksuccino.persephone.media.video.audio.InverseMdct;
import de.keksuccino.persephone.media.video.audio.Speaker;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Arrays;

/**
 * Decodes Vorbis I audio, the packets of one audio track, to 16-bit samples (section 4.3 of the specification). Tracks with 3 to 255 channels get mixed to stereo, see
 * {@link Speaker#getVorbisDefaults(int)}. Not thread-safe. The docs of the {@link de.keksuccino.persephone.media.video.vorbis} package explain all steps and words.<br><br>
 *
 * Every packet is a block of samples that overlaps with its neighbors. So the first packet after creating the decoder and after {@link #reset()} gives no samples, it's
 * only needed for the next one. After that, every packet gives a quarter of its own block size plus a quarter of the previous block size.
 */
public final class VorbisDecoder implements AudioDecoder {

    /** The mixer needs the range of 16-bit samples. */
    private static final double SCALE = 32768.0D;

    private final VorbisHeaders headers;
    private final BitReader reader = new BitReader();
    private final InverseMdct shortMdct;
    private final InverseMdct longMdct;
    private final OverlapAdd overlapAdd;
    private final ChannelMixer mixer;
    /** The spectrum of every channel, which later gets replaced with its samples. */
    private float[][] spectrums;
    /** The samples of the previous block, for the overlap. */
    private float[][] previousSamples;
    /** Half of the previous block size, or 0 if there is none. */
    private int previousLength;
    /** The finished samples of every channel. */
    private final float[][] samples;
    private final float[][] floorCurves;
    /** If the floor of a channel is unused, which means that it's silent. */
    private final boolean[] silent;
    /** If the residue of a channel isn't in the packet. */
    private final boolean[] unusedResidues;
    /** The channels of one submap. */
    private final float[][] submapSpectrums;
    private final boolean[] submapUnused;
    private final float[] work;

    /**
     * @param codecPrivate The three Vorbis headers with Xiph lacing, see {@link VorbisHeaders}.
     */
    public VorbisDecoder(byte @NotNull [] codecPrivate) throws VideoFormatException {
        this.headers = new VorbisHeaders(codecPrivate);
        this.shortMdct = new InverseMdct(this.headers.shortBlockSize / 2, SCALE);
        this.longMdct = (this.headers.longBlockSize == this.headers.shortBlockSize) ? this.shortMdct : new InverseMdct(this.headers.longBlockSize / 2, SCALE);
        this.overlapAdd = new OverlapAdd(this.headers.shortBlockSize, this.headers.longBlockSize);
        int channels = this.headers.channels;
        this.mixer = new ChannelMixer(this.headers.sampleRate, Speaker.getVorbisDefaults(channels));
        int maxLength = this.headers.longBlockSize / 2;
        this.spectrums = new float[channels][maxLength];
        this.previousSamples = new float[channels][maxLength];
        this.samples = new float[channels][maxLength];
        this.floorCurves = new float[channels][maxLength];
        this.silent = new boolean[channels];
        this.unusedResidues = new boolean[channels];
        this.submapSpectrums = new float[channels][];
        this.submapUnused = new boolean[channels];
        this.work = new float[maxLength];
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
        return this.headers.longBlockSize / 2;
    }

    @Override
    public void reset() {
        this.previousLength = 0;
        this.mixer.reset();
    }

    @Override
    public int decode(byte @NotNull [] packet, int offset, int size, short @NotNull [] output, int outputOffset) {
        VorbisHeaders.Mode mode = this.startPacket(packet, offset, size);
        if (mode == null) return 0;
        int length = mode.blockSize() / 2;
        this.readSpectrums(mode.mapping(), length);

        int channels = this.headers.channels;
        InverseMdct mdct = (mode.blockSize() == this.headers.longBlockSize) ? this.longMdct : this.shortMdct;
        for (int channel = 0; channel < channels; channel++) {
            // The transform of silence is silence
            if (!this.silent[channel]) mdct.transform(this.spectrums[channel], 0, 1, this.spectrums[channel], 0, this.work);
        }

        int written = 0;
        if (this.previousLength != 0) {
            int samples = (this.previousLength + length) / 2;
            for (int channel = 0; channel < channels; channel++) {
                this.overlapAdd.write(this.previousSamples[channel], this.previousLength, this.spectrums[channel], length, this.samples[channel]);
            }
            written = this.mixer.write(this.samples, 0, samples, output, outputOffset);
        }
        float[][] current = this.spectrums;
        this.spectrums = this.previousSamples;
        this.previousSamples = current;
        this.previousLength = length;
        return written;
    }

    /**
     * Starts to read a packet. Its first bits only tell its mode (section 4.3.1).
     *
     * @return The mode of the packet, or null if the packet is broken.
     */
    @Nullable
    private VorbisHeaders.Mode startPacket(byte @NotNull [] packet, int offset, int size) {
        BitReader reader = this.reader;
        reader.start(packet, offset, size);
        boolean audio = reader.read(1) == 0;
        int number = reader.read(this.headers.modeBits);
        if (!audio || (number >= this.headers.modes.length)) return null;
        VorbisHeaders.Mode mode = this.headers.modes[number];
        // The window flags aren't needed, see OverlapAdd
        if (mode.longBlock()) reader.read(2);
        return reader.isExhausted() ? null : mode;
    }

    /**
     * Reads the rest of a packet and calculates the finished spectrum of every channel (sections 4.3.2 to 4.3.6). Silent channels get a spectrum of zeros.
     */
    private void readSpectrums(@NotNull Mapping mapping, int length) {
        for (int channel = 0; channel < this.silent.length; channel++) {
            this.silent[channel] = !mapping.floors[mapping.submaps[channel]].decode(this.reader, this.floorCurves[channel], length);
            this.unusedResidues[channel] = this.silent[channel];
            Arrays.fill(this.spectrums[channel], 0, length, 0.0F);
        }
        for (int i = 0; i < mapping.magnitudes.length; i++) {
            // The residue of a coupled channel is needed if only one of both channels is silent
            boolean unused = this.unusedResidues[mapping.magnitudes[i]] && this.unusedResidues[mapping.angles[i]];
            this.unusedResidues[mapping.magnitudes[i]] = unused;
            this.unusedResidues[mapping.angles[i]] = unused;
        }
        for (int submap = 0; submap < mapping.residues.length; submap++) {
            int count = 0;
            for (int channel = 0; channel < this.silent.length; channel++) {
                if (mapping.submaps[channel] != submap) continue;
                this.submapSpectrums[count] = this.spectrums[channel];
                this.submapUnused[count++] = this.unusedResidues[channel];
            }
            mapping.residues[submap].decode(this.reader, this.submapSpectrums, this.submapUnused, count, length);
        }
        for (int i = mapping.magnitudes.length - 1; i >= 0; i--) decouple(this.spectrums[mapping.magnitudes[i]], this.spectrums[mapping.angles[i]], length);
        for (int channel = 0; channel < this.silent.length; channel++) {
            if (this.silent[channel]) {
                Arrays.fill(this.spectrums[channel], 0, length, 0.0F);
            } else {
                multiply(this.spectrums[channel], this.floorCurves[channel], length);
            }
        }
    }

    /**
     * Section 4.3.5: calculates two channels from their magnitude and angle. If the angle is positive, it belongs to the second channel, otherwise to the first one, and the other channel is the
     * magnitude. If the magnitude isn't positive, the angle has the other sign.<br><br>
     *
     * All of these signs are random, so the CPU can't guess what comes next, and conditions would make it wait most of the time. That's why this calculates with the bits of the numbers instead. The
     * highest bit of a float is its sign.
     */
    private static void decouple(float @NotNull [] magnitudes, float @NotNull [] angles, int length) {
        for (int i = 0; i < length; i++) {
            float magnitude = magnitudes[i];
            int angle = Float.floatToRawIntBits(angles[i]);
            // The sign that the angle has to get flipped with. Subtracting 1 makes 0 negative, because 0 counts as not positive too
            int flip = (Float.floatToRawIntBits(magnitude) - 1) & Integer.MIN_VALUE;
            // All bits are 1 if the angle is negative
            int negative = angle >> 31;
            magnitudes[i] = magnitude + Float.intBitsToFloat((angle & negative) ^ flip);
            angles[i] = magnitude - Float.intBitsToFloat((angle & ~negative) ^ flip);
        }
    }

    private static void multiply(float @NotNull [] spectrum, float @NotNull [] curve, int length) {
        for (int i = 0; i < length; i++) spectrum[i] *= curve[i];
    }

}
