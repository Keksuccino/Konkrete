package de.keksuccino.persephone.media.video.opus.celt;

import de.keksuccino.persephone.media.video.audio.InverseMdct;
import de.keksuccino.persephone.media.video.opus.FrequencyTable;
import de.keksuccino.persephone.media.video.opus.RangeDecoder;
import org.jetbrains.annotations.NotNull;
import java.util.Arrays;

/**
 * Decodes the CELT part of Opus frames (RFC 6716, section 4.3), which is made for music.<br><br>
 *
 * The spectrum of a frame is split into bands. A frame has the energy of every band ({@link EnergyEnvelope}) and its shape ({@link SpectrumDecoder}), and {@link BitAllocation} finds out how many bits
 * every band uses for both. The inverse MDCT turns the spectrum into blocks of samples, and {@link ChannelOutput} connects them to a continuous signal. When a frame is missing, {@link PeriodicExtension}
 * repeats the last tone, or there is noise with the last energies.
 */
public final class CeltDecoder {

    private static final FrequencyTable TAPSET_MODEL = FrequencyTable.of(2, 1, 1);
    /** Missing frames repeat the last period for up to 100 ms. */
    private static final int MAX_REPEATED = 4800;
    /** One for every size shift. */
    private static final InverseMdct[] TRANSFORMS = new InverseMdct[Bands.MAX_SIZE_SHIFT + 1];

    static {
        for (int i = 0; i < TRANSFORMS.length; i++) TRANSFORMS[i] = new InverseMdct(Bands.SHORT_BLOCK << i, 1.0D);
    }

    private final int channels;
    private final FrameSettings frame = new FrameSettings();
    private final EnergyEnvelope envelope = new EnergyEnvelope();
    private final BitAllocation allocation = new BitAllocation();
    private final SpectrumDecoder spectrumDecoder;
    private final float[][] spectra = new float[2][Bands.MAX_FRAME];
    private final float[] work = new float[Bands.MAX_FRAME];
    private final ChannelOutput[] outputs;
    /** The noise of a frame depends on the final range of the frame before it. */
    private int seed;
    private final PeriodicExtension extension = new PeriodicExtension();
    /** Samples since the last frame that wasn't missing. */
    private int missingSamples;
    /** If the current gap started with the repetition of the last tone. Otherwise, it only has noise. */
    private boolean periodic;

    /**
     * @param channels Channels of the output, 1 or 2.
     */
    public CeltDecoder(int channels) {
        this.channels = channels;
        this.spectrumDecoder = new SpectrumDecoder(channels == 2);
        this.outputs = new ChannelOutput[channels];
        for (int i = 0; i < channels; i++) this.outputs[i] = new ChannelOutput();
        this.reset();
    }

    /**
     * Forgets all frames so far.
     */
    public void reset() {
        this.envelope.reset();
        for (ChannelOutput output : this.outputs) output.reset();
        this.seed = 0;
        this.frame.start(1, 0, 0, Bands.SHORT_BLOCK);
        this.missingSamples = 0;
    }

    /**
     * Decodes the CELT part of one Opus frame.
     *
     * @param range Has the frame. For hybrid frames, it's right behind the SILK part.
     * @param codedChannels Channels in the packet, 1 or 2. Can be different from the channels of the output, and can change with every packet.
     * @param startBand The first coded band: 0, or 17 for hybrid frames.
     * @param endBand Behind the last coded band: 13, 17, 19 or 21, depending on the bandwidth.
     * @param samples Length of the frame in samples per channel: 120, 240, 480 or 960.
     * @param output One array per channel of the output, for samples with 48000 Hz and the range of 16-bit samples (-32768 to 32767). The samples get replaced, nothing gets added.
     * @param outputOffset Where to start in the output arrays.
     */
    public void decode(@NotNull RangeDecoder range, int codedChannels, int startBand, int endBand, int samples, float @NotNull [] @NotNull [] output, int outputOffset) {
        FrameSettings frame = this.frame;
        frame.start(codedChannels, startBand, endBand, samples);
        boolean silent = (FrameSettings.getFreeBits(range) <= 0) || ((range.getUsedBits() == 1) && range.readFlag(15));
        int period = 0;
        float gain = 0.0F;
        int tapset = 0;
        for (int channel = 0; channel < codedChannels; channel++) Arrays.fill(this.spectra[channel], 0.0F);
        if (!silent) {
            if ((startBand == 0) && (FrameSettings.getFreeBits(range) >= 16) && range.readFlag(1)) {
                int octave = range.readUniform(6);
                period = (16 << octave) + range.readRawBits(4 + octave) - 1;
                gain = (range.readRawBits(3) + 1) * (3.0F / 32.0F);
                if (FrameSettings.getFreeBits(range) >= 2) tapset = TAPSET_MODEL.read(range);
            }
            this.readSpectrum(range);
        }
        this.envelope.finishFrame(frame, silent);
        this.seed = range.getFinalRange();
        this.missingSamples = 0;

        this.synthesize(samples, period, gain, tapset);
        this.writeOutput(samples, output, outputOffset);
    }

    /**
     * Reads everything behind the parameters of the post-filter.
     */
    private void readSpectrum(@NotNull RangeDecoder range) {
        FrameSettings frame = this.frame;
        frame.readTransient(range);
        this.envelope.readCoarse(range, frame);
        frame.readResolutions(range);
        this.allocation.read(range, frame);
        this.envelope.readFine(range, frame, this.allocation);
        int seed = this.spectrumDecoder.read(range, frame, this.allocation, this.spectra, this.seed);
        boolean antiCollapse = (this.allocation.antiCollapseBits > 0) && (range.readRawBits(1) != 0);
        this.envelope.readFinal(range, frame, this.allocation);
        if (antiCollapse) AntiCollapse.apply(frame, this.allocation, this.envelope, this.spectrumDecoder.masks, this.spectra, seed);
        this.applyEnergies();
    }

    /**
     * Gives every band its real loudness by multiplying its shape with its amplitude (section 4.3.6). Everything that needs the normalized spectrum has to run before this.
     */
    private void applyEnergies() {
        FrameSettings frame = this.frame;
        for (int channel = 0; channel < frame.channels; channel++) {
            float[] spectrum = this.spectra[channel];
            for (int band = frame.startBand; band < frame.endBand; band++) {
                float amplitude = this.envelope.getAmplitude(channel, band);
                int end = Bands.EDGES[band + 1] << frame.sizeShift;
                for (int i = Bands.EDGES[band] << frame.sizeShift; i < end; i++) spectrum[i] *= amplitude;
            }
        }
    }

    /**
     * Transforms the spectra of all blocks, overlaps them, and applies the post-filter.
     */
    private void synthesize(int samples, int period, float gain, int tapset) {
        FrameSettings frame = this.frame;
        float[] spectrum = this.spectra[0];
        if ((this.channels == 1) && (frame.channels == 2)) {
            float[] right = this.spectra[1];
            for (int i = 0; i < samples; i++) spectrum[i] = 0.5F * (spectrum[i] + right[i]);
        }
        int blocks = frame.getBlocks();
        int blockSize = samples / blocks;
        InverseMdct transform = TRANSFORMS[(blocks > 1) ? 0 : frame.sizeShift];
        for (int channel = 0; channel < this.channels; channel++) {
            ChannelOutput output = this.outputs[channel];
            output.startFrame(samples);
            int start = output.position + ChannelOutput.HALF_OVERLAP;
            if (channel < frame.channels) {
                for (int block = 0; block < blocks; block++) transform.transform(this.spectra[channel], block, blocks, output.signal, start + (block * blockSize), this.work);
            } else {
                System.arraycopy(this.outputs[0].signal, this.outputs[0].position + ChannelOutput.HALF_OVERLAP, output.signal, start, samples);
            }
        }
        for (ChannelOutput output : this.outputs) {
            for (int block = 0; block < blocks; block++) output.overlap(block * blockSize);
            output.postFilter.apply(output.signal, output.position, samples, period, gain, tapset);
        }
    }

    private void writeOutput(int samples, float @NotNull [] @NotNull [] output, int outputOffset) {
        for (int channel = 0; channel < this.channels; channel++) this.outputs[channel].finishFrame(samples, output[channel], outputOffset);
    }

    /**
     * Fills in a frame that is missing or empty (section 4.4). It goes on from the frames before it and gets quieter over time.
     *
     * @param samples Any multiple of 120.
     */
    public void conceal(int startBand, int endBand, int samples, float @NotNull [] @NotNull [] output, int outputOffset) {
        if (this.missingSamples == 0) this.periodic = (startBand == 0) && (this.frame.startBand == 0) && this.extension.start(this.outputs);
        int done = 0;
        while (done < samples) {
            int size = Integer.highestOneBit(Math.min(samples - done, Bands.MAX_FRAME) / Bands.SHORT_BLOCK) * Bands.SHORT_BLOCK;
            float fade = this.envelope.fade(size);
            if (this.periodic && (this.missingSamples < MAX_REPEATED)) {
                this.extension.write(this.outputs, size, fade);
            } else {
                this.synthesizeNoise(startBand, endBand, size);
            }
            this.writeOutput(size, output, outputOffset + done);
            this.missingSamples = Math.min(this.missingSamples + size, MAX_REPEATED);
            done += size;
        }
    }

    /**
     * Fills all bands that the last frame had with noise of the same energy.
     */
    private void synthesizeNoise(int startBand, int endBand, int samples) {
        FrameSettings frame = this.frame;
        frame.start(frame.channels, Math.max(startBand, frame.startBand), Math.min(endBand, frame.endBand), samples);
        for (int channel = 0; channel < frame.channels; channel++) {
            float[] spectrum = this.spectra[channel];
            Arrays.fill(spectrum, 0.0F);
            for (int band = frame.startBand; band < frame.endBand; band++) {
                int start = Bands.EDGES[band] << frame.sizeShift;
                int end = Bands.EDGES[band + 1] << frame.sizeShift;
                this.seed = UnitVectors.fillWithNoise(spectrum, start, end - start, 1.0F, this.seed);
            }
        }
        this.applyEnergies();
        this.synthesize(samples, 0, 0.0F, 0);
    }

}
