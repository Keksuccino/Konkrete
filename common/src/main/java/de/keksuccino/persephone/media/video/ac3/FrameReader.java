package de.keksuccino.persephone.media.video.ac3;

import de.keksuccino.persephone.media.video.audio.PacketBitReader;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Arrays;

/**
 * Reads a complete frame: the header, the settings and all of its blocks (sections 4.3 and E.1.2 of the specification). Afterwards, {@link FrameSynthesis} makes the sound from it.<br><br>
 *
 * A block only has what is different from the block before, except for the first one of a frame, which has everything. So the blocks have to be read in their order, and frames don't depend on each
 * other. Most errors in broken frames are values that aren't allowed, see section 6.10.2. If one gets found, the rest of the frame is useless, because nobody knows where the next value starts.
 */
final class FrameReader {

    /** The most blocks that a frame can have. Frames of AC-3 always have that many. */
    static final int MAX_BLOCKS = 6;
    /** The most channels that a frame can have, including the one for low frequencies, which always comes last. */
    static final int MAX_CHANNELS = ChannelMode.MAX_CHANNELS + 1;
    /** The number of the coupling channel, in all arrays that have a place for it. */
    static final int COUPLING = MAX_CHANNELS;

    /** The number of mantissas that the channel for low frequencies always has. */
    private static final int LOW_FREQUENCY_BINS = 7;
    private static final int MAX_BANDWIDTH_CODE = 60;

    private final PacketBitReader reader = new PacketBitReader();
    final FrameHeader header = new FrameHeader();
    final FrameSettings settings = new FrameSettings();
    final Block[] blocks = new Block[MAX_BLOCKS];
    /** All channels of the frame, with the one for low frequencies behind the others, and the coupling channel. */
    final CodedChannel[] channels = new CodedChannel[MAX_CHANNELS + 1];
    private final BitAllocationReader bitAllocation;
    private final MantissaReader mantissas = new MantissaReader();
    private final HybridTransform hybridTransform = new HybridTransform();
    private final NoiseGenerator noise;

    /**
     * The spectrums of every channel and block, also for the coupling channel. They only have what was in the frame, and {@link FrameSynthesis} finishes them. For channels with the hybrid transform,
     * they aren't spectrums yet, see {@link HybridTransform}.
     */
    final float[][][] spectrums = new float[MAX_CHANNELS + 1][MAX_BLOCKS][CodedChannel.MAX_BINS];
    /** How loud the noise is in every bin of the coupling channel, for every block. 0 for bins with a mantissa. */
    final float[][] couplingNoiseLevels = new float[MAX_BLOCKS][CodedChannel.MAX_BINS];

    /**
     * @param noise Fills bins without a mantissa.
     */
    FrameReader(@NotNull NoiseGenerator noise) {
        this.noise = noise;
        for (int channel = 0; channel < this.channels.length; channel++) this.channels[channel] = new CodedChannel();
        for (int block = 0; block < MAX_BLOCKS; block++) this.blocks[block] = new Block();
        this.bitAllocation = new BitAllocationReader(this.reader, this.header, this.settings, this.channels);
    }

    /**
     * Reads a frame.
     *
     * @param offset Index of the first byte of a frame that {@link Ac3Packets#getFrameSize(byte[], int, int)} accepted.
     * @param size Size of the frame in bytes.
     * @return False if the frame is broken or uses something that isn't supported.
     */
    boolean read(byte @NotNull [] data, int offset, int size) {
        // The last two bytes are the checksum
        this.reader.start(data, offset, size - 2);
        this.header.read(this.reader, Ac3Packets.isExtended(data, offset));
        if (!this.header.extended) {
            this.settings.setStandard();
        } else if (!this.settings.readExtended(this.reader, this.header)) {
            return false;
        }
        for (CodedChannel channel : this.channels) channel.reset();
        this.bitAllocation.startFrame();
        for (int block = 0; block < this.header.blocks; block++) {
            if (!this.readBlock(block)) return false;
        }
        return true;
    }

    /**
     * Reads the next block.
     *
     * @return False if it's broken. The rest of the frame can't be read then.
     */
    private boolean readBlock(int index) {
        PacketBitReader reader = this.reader;
        Block block = this.blocks[index];
        if (index == 0) {
            block.reset();
        } else {
            block.copyFrom(this.blocks[index - 1]);
        }
        int mainChannels = this.header.mode.channels;
        for (int channel = 0; channel < mainChannels; channel++) block.shortBlocks[channel] = this.settings.shortBlockFlags && reader.readFlag();
        for (int channel = 0; channel < mainChannels; channel++) block.noisy[channel] = !this.settings.noiseFlags || reader.readFlag();
        block.shortBlocks[mainChannels] = false;
        block.noisy[mainChannels] = false;
        this.readGain(block, 0);
        if (this.header.mode == ChannelMode.TWO_PROGRAMS) this.readGain(block, 1);
        if (this.header.extended) {
            if (((index == 0) || reader.readFlag()) && !block.extension.readStrategy(reader, this.header.mode)) return false;
            block.extension.readCoordinates(reader);
        }
        if (!this.readCoupling(index)) return false;
        if ((this.header.mode == ChannelMode.STEREO) && !this.readRematrixing(index)) return false;
        if (!this.readExponents(index) || !this.bitAllocation.read(index, block.coupling.used)) return false;
        if (this.settings.skippedBytes && reader.readFlag()) reader.skip(reader.read(9) * 8); // skipl, skipfld
        return this.readMantissas(index) && !reader.isExhausted();
    }

    /**
     * Reads dynrng, the volume for this block and the ones after it (section 6.7.2). Encoders make loud passages quieter with it, and quiet ones louder.
     */
    private void readGain(@NotNull Block block, int program) {
        if (!this.reader.readFlag()) return;
        int exponent = this.reader.readSigned(3) + 1;
        // The mantissa has 6 bits, but the highest one is always set and not in the frame
        int mantissa = 32 + this.reader.read(5);
        block.gains[program] = Math.scalb((float) mantissa, exponent - 6);
    }

    private boolean readCoupling(int index) {
        Block block = this.blocks[index];
        boolean extended = this.header.extended;
        boolean changed = extended ? this.settings.couplingChanged[index] : this.reader.readFlag();
        if (changed) {
            boolean used = extended ? this.settings.couplingUsed[index] : this.reader.readFlag();
            if (!used) {
                block.coupling.disable();
            } else if (!block.coupling.readStrategy(this.reader, this.header.mode, extended ? block.extension : null)) {
                return false;
            }
        } else if (!extended && (index == 0)) {
            return false;
        }
        return !block.coupling.used || block.coupling.readCoordinates(this.reader, extended);
    }

    /**
     * Reads for which bands of a stereo frame the channels are the sum and the difference of left and right.
     */
    private boolean readRematrixing(int index) {
        Block block = this.blocks[index];
        // See table 4.10 and section E.2.3.2. There are only bands that start below the shared and the extended frequencies
        int end = block.coupling.used ? block.coupling.start : (block.extension.used ? block.extension.start : CodedChannel.MAX_BINS);
        block.rematrixingBands = 0;
        while ((block.rematrixingBands < block.rematrixed.length) && (Block.REMATRIXING_BANDS[block.rematrixingBands] < end)) block.rematrixingBands++;
        boolean first = index == 0;
        // In E-AC-3, the first block has no flag, because it always needs them
        if (!(first && this.header.extended) && !this.reader.readFlag()) return !first;
        for (int band = 0; band < block.rematrixingBands; band++) block.rematrixed[band] = this.reader.readFlag();
        return true;
    }

    /**
     * Reads the strategies, the bandwidths and the exponents of all channels.
     */
    private boolean readExponents(int index) {
        PacketBitReader reader = this.reader;
        Block block = this.blocks[index];
        Coupling coupling = block.coupling;
        int mainChannels = this.header.mode.channels;
        int[] strategies = this.settings.exponentStrategies[index];
        if (!this.header.extended) {
            strategies[COUPLING] = coupling.used ? reader.read(2) : CodedChannel.REUSE;
            for (int channel = 0; channel < mainChannels; channel++) strategies[channel] = reader.read(2);
            if (this.header.lowFrequency) strategies[mainChannels] = reader.readFlag() ? CodedChannel.D15 : CodedChannel.REUSE;
        }
        for (int channel = 0; channel < mainChannels; channel++) {
            int end = this.channels[channel].end;
            if (coupling.coupled[channel]) {
                end = coupling.start;
            } else if (block.extension.extended[channel]) {
                end = block.extension.start;
            } else if (strategies[channel] != CodedChannel.REUSE) {
                int code = reader.read(6); // chbwcod
                if (code > MAX_BANDWIDTH_CODE) return false;
                end = ((code + 12) * 3) + 37;
            }
            if (!this.channels[channel].setRange(0, end, strategies[channel])) return false;
        }
        if (this.header.lowFrequency && !this.channels[mainChannels].setRange(0, LOW_FREQUENCY_BINS, strategies[mainChannels])) return false;
        if (this.header.mode == ChannelMode.STEREO) block.rematrixingEnd = Math.min(this.channels[0].end, this.channels[1].end);

        CodedChannel couplingChannel = this.channels[COUPLING];
        if (coupling.used) {
            if (!couplingChannel.setRange(coupling.start, coupling.end, strategies[COUPLING])) return false;
            // cplabsexp has only the upper 4 of 5 bits. It isn't an exponent of a bin, only the start for the differences
            if ((strategies[COUPLING] != CodedChannel.REUSE) && !couplingChannel.readExponents(reader, strategies[COUPLING], reader.read(4) << 1, coupling.start)) return false;
        } else {
            // If it gets used again, everything has to be new (section 4.5)
            couplingChannel.reset();
        }
        for (int channel = 0; channel < this.header.getChannels(); channel++) {
            if (strategies[channel] == CodedChannel.REUSE) continue;
            CodedChannel coded = this.channels[channel];
            int exponent = reader.read(4);
            coded.exponents[0] = (byte) exponent;
            if (!coded.readExponents(reader, strategies[channel], exponent, 1)) return false;
            if (channel < mainChannels) reader.skip(2); // gainrng, only useful for decoders with whole numbers
        }
        return true;
    }

    /**
     * Reads the mantissas of all channels. The ones of the coupling channel come right behind the first channel that uses it.
     */
    private boolean readMantissas(int index) {
        Block block = this.blocks[index];
        this.mantissas.startBlock();
        boolean couplingRead = false;
        for (int channel = 0; channel < this.header.getChannels(); channel++) {
            if (!this.readSpectrum(index, channel, block.noisy[channel] ? this.noise : null)) return false;
            if ((channel < ChannelMode.MAX_CHANNELS) && block.coupling.coupled[channel] && !couplingRead) {
                if (!this.readSpectrum(index, COUPLING, null)) return false;
                this.setCouplingNoiseLevels(this.couplingNoiseLevels[index]);
                couplingRead = true;
            }
        }
        return true;
    }

    private boolean readSpectrum(int index, int channel, @Nullable NoiseGenerator noise) {
        CodedChannel coded = this.channels[channel];
        float[][] spectrums = this.spectrums[channel];
        if (!this.settings.hybrid[channel]) {
            this.mantissas.read(this.reader, coded, spectrums[index], noise);
            Arrays.fill(spectrums[index], coded.end, CodedChannel.MAX_BINS, 0.0F);
            return true;
        }
        // The first block has the values for all blocks
        if (index > 0) return true;
        for (float[] spectrum : spectrums) Arrays.fill(spectrum, coded.end, CodedChannel.MAX_BINS, 0.0F);
        return this.hybridTransform.read(this.reader, coded, spectrums);
    }

    private void setCouplingNoiseLevels(float @NotNull [] levels) {
        CodedChannel coded = this.channels[COUPLING];
        float scale = this.settings.hybrid[COUPLING] ? HybridTransform.NOISE_SCALE : 1.0F;
        for (int bin = coded.start; bin < coded.end; bin++) levels[bin] = (coded.quantizers[bin] == 0) ? (scale * MantissaReader.getScale(coded.exponents[bin])) : 0.0F;
    }

}
