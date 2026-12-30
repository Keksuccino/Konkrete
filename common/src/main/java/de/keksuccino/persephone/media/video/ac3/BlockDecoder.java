package de.keksuccino.persephone.media.video.ac3;

import de.keksuccino.persephone.media.video.audio.PacketBitReader;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Arrays;

/**
 * Reads the audio blocks of a frame and calculates the spectrum of every channel (section 4.3.3 of the specification).<br><br>
 *
 * A block only has what is different from the block before, except for the first one of a frame, which has everything. So the blocks have to be read in their order, and frames don't depend on each
 * other. Most errors in broken frames are values that aren't allowed, see section 6.10.2. If one gets found, the rest of the frame is useless, because nobody knows where the next value starts.
 */
final class BlockDecoder {

    static final int BLOCKS = 6;
    /** The most channels that a frame can have, including the one for low frequencies, which always comes last. */
    static final int MAX_CHANNELS = ChannelMode.MAX_CHANNELS + 1;

    /** The number of mantissas that the channel for low frequencies always has. */
    private static final int LOW_FREQUENCY_BINS = 7;
    /** The bands for rematrixing (table 6.25): the first bin of every band, and the end of the last one. */
    private static final int[] REMATRIXING_BANDS = { 13, 25, 37, 61, 253 };
    private static final int MAX_BANDWIDTH_CODE = 60;

    // How a block changes the delta bit allocation (table 4.11)
    private static final int DELTAS_REUSE = 0;
    private static final int DELTAS_NEW = 1;
    private static final int DELTAS_NONE = 2;

    private final PacketBitReader reader;
    private final FrameHeader header;
    /** All channels of the frame, with the one for low frequencies behind the others. */
    private final CodedChannel[] channels = new CodedChannel[MAX_CHANNELS];
    private final CodedChannel couplingChannel = new CodedChannel();
    private final Coupling coupling = new Coupling();
    private final BitAllocation bitAllocation = new BitAllocation();
    private final MantissaReader mantissas = new MantissaReader();
    private final NoiseGenerator noise = new NoiseGenerator();

    /** The finished spectrum of every channel. The next block overwrites it. */
    final float[][] spectrums = new float[MAX_CHANNELS][CodedChannel.MAX_BINS];
    private final float[] couplingSpectrum = new float[CodedChannel.MAX_BINS];
    /** blksw, if the block of a channel consists of two short ones, with their bins interleaved. Always false for low frequencies. */
    final boolean[] shortBlocks = new boolean[MAX_CHANNELS];
    /** dithflag, if bins without a mantissa get filled with noise. Always false for low frequencies. */
    private final boolean[] noisy = new boolean[MAX_CHANNELS];
    /** The volume from the dynamic range control. Only the two programs of {@link ChannelMode#TWO_PROGRAMS} have different ones. */
    private final float[] gains = new float[2];
    private final boolean[] rematrixed = new boolean[REMATRIXING_BANDS.length - 1];
    /** The strategies for the exponents of the current block, see {@link CodedChannel#REUSE}. */
    private final int[] exponentStrategies = new int[MAX_CHANNELS];
    /** If the frame has too few bits for any mantissas. */
    private boolean withoutMantissas;

    /**
     * @param reader Reads the frames.
     * @param header The header of the current frame.
     */
    BlockDecoder(@NotNull PacketBitReader reader, @NotNull FrameHeader header) {
        this.reader = reader;
        this.header = header;
        for (int channel = 0; channel < MAX_CHANNELS; channel++) this.channels[channel] = new CodedChannel();
    }

    /**
     * Has to be called before the first block of every frame.
     *
     * @param noiseSeed See {@link NoiseGenerator#start(int)}.
     */
    void startFrame(int noiseSeed) {
        for (CodedChannel channel : this.channels) channel.reset();
        this.couplingChannel.reset();
        this.coupling.startFrame();
        this.noise.start(noiseSeed);
        Arrays.fill(this.gains, 1.0F);
        Arrays.fill(this.rematrixed, false);
    }

    /**
     * Reads the next block and calculates {@link #spectrums} and {@link #shortBlocks}.
     *
     * @param first If it's the first block of the frame.
     * @return False if the block is broken. The rest of the frame can't be decoded then.
     */
    boolean decode(boolean first) {
        PacketBitReader reader = this.reader;
        int mainChannels = this.header.mode.channels;
        for (int channel = 0; channel < mainChannels; channel++) this.shortBlocks[channel] = reader.readFlag();
        for (int channel = 0; channel < mainChannels; channel++) this.noisy[channel] = reader.readFlag();
        this.shortBlocks[mainChannels] = false;
        this.noisy[mainChannels] = false;
        this.readGain(0);
        if (this.header.mode == ChannelMode.TWO_PROGRAMS) this.readGain(1);
        boolean couplingChanged = reader.readFlag();
        if (couplingChanged) {
            if (!this.coupling.readStrategy(reader, this.header.mode)) return false;
        } else if (first) {
            return false;
        }
        if (this.coupling.used && !this.coupling.readCoordinates(reader)) return false;
        if ((this.header.mode == ChannelMode.STEREO) && !this.readRematrixing(first)) return false;
        if (!this.readExponents() || !this.readBitAllocation(first)) return false;
        if (reader.readFlag()) reader.skip(reader.read(9) * 8); // skipl, skipfld
        this.readMantissas();
        if (reader.isExhausted()) return false;
        this.finishSpectrums();
        return true;
    }

    /**
     * Reads dynrng, the volume for this block and the ones after it (section 6.7.2). Encoders make loud passages quieter with it, and quiet ones louder.
     */
    private void readGain(int program) {
        if (!this.reader.readFlag()) return;
        int exponent = this.reader.readSigned(3) + 1;
        // The mantissa has 6 bits, but the highest one is always set and not in the frame
        int mantissa = 32 + this.reader.read(5);
        this.gains[program] = Math.scalb((float) mantissa, exponent - 6);
    }

    /**
     * Reads for which bands of a stereo frame the channels are the sum and the difference of left and right.
     */
    private boolean readRematrixing(boolean first) {
        if (!this.reader.readFlag()) return !first;
        // See table 4.10. Bands that belong to the coupling channel completely don't have a flag
        int bands = 4;
        if (this.coupling.used && (this.coupling.firstSubBand <= 2)) bands = (this.coupling.firstSubBand == 0) ? 2 : 3;
        for (int band = 0; band < bands; band++) this.rematrixed[band] = this.reader.readFlag();
        return true;
    }

    /**
     * Reads the strategies, the bandwidths and the exponents of all channels.
     */
    private boolean readExponents() {
        PacketBitReader reader = this.reader;
        int mainChannels = this.header.mode.channels;
        int couplingStrategy = this.coupling.used ? reader.read(2) : CodedChannel.REUSE;
        for (int channel = 0; channel < mainChannels; channel++) this.exponentStrategies[channel] = reader.read(2);
        this.exponentStrategies[mainChannels] = (this.header.lowFrequency && reader.readFlag()) ? CodedChannel.D15 : CodedChannel.REUSE;
        for (int channel = 0; channel < mainChannels; channel++) {
            CodedChannel coded = this.channels[channel];
            int end = coded.end;
            if (this.coupling.coupled[channel]) {
                end = this.coupling.start;
            } else if (this.exponentStrategies[channel] != CodedChannel.REUSE) {
                int code = reader.read(6); // chbwcod
                if (code > MAX_BANDWIDTH_CODE) return false;
                end = ((code + 12) * 3) + 37;
            }
            if (!setRange(coded, 0, end, this.exponentStrategies[channel])) return false;
        }
        if (this.header.lowFrequency && !setRange(this.channels[mainChannels], 0, LOW_FREQUENCY_BINS, this.exponentStrategies[mainChannels])) return false;

        if (this.coupling.used) {
            if (!setRange(this.couplingChannel, this.coupling.start, this.coupling.end, couplingStrategy)) return false;
            // cplabsexp has only the upper 4 of 5 bits. It isn't an exponent of a bin, only the start for the differences
            if ((couplingStrategy != CodedChannel.REUSE) && !this.couplingChannel.readExponents(reader, couplingStrategy, reader.read(4) << 1, this.coupling.start)) return false;
        } else {
            // If it gets used again, everything has to be new (section 4.5)
            this.couplingChannel.reset();
        }
        for (int channel = 0; channel < this.getChannels(); channel++) {
            if (this.exponentStrategies[channel] == CodedChannel.REUSE) continue;
            CodedChannel coded = this.channels[channel];
            int exponent = reader.read(4);
            coded.exponents[0] = (byte) exponent;
            if (!coded.readExponents(reader, this.exponentStrategies[channel], exponent, 1)) return false;
            if (channel < mainChannels) reader.skip(2); // gainrng, only useful for decoders with whole numbers
        }
        return true;
    }

    /**
     * Changes which bins a channel has.
     *
     * @return False if the bins are different from the block before, but the exponents are the same. The first block of a frame has no block before, so it always needs exponents.
     */
    private static boolean setRange(@NotNull CodedChannel channel, int start, int end, int strategy) {
        if ((strategy == CodedChannel.REUSE) && ((channel.start != start) || (channel.end != end) || (end == 0))) return false;
        channel.start = start;
        channel.end = end;
        return true;
    }

    /**
     * Reads the parameters of the bit allocation, and calculates the quantizers of all channels that something changed for.
     */
    private boolean readBitAllocation(boolean first) {
        PacketBitReader reader = this.reader;
        boolean modelChanged = reader.readFlag();
        if (modelChanged) this.bitAllocation.readModel(reader);
        boolean offsetsChanged = reader.readFlag();
        if (offsetsChanged) this.readSnrOffsets();
        if (first && (!modelChanged || !offsetsChanged)) return false;
        if (this.coupling.used) {
            if (reader.readFlag()) {
                this.couplingChannel.fastLeak = (reader.read(3) << 8) + 768;
                this.couplingChannel.slowLeak = (reader.read(3) << 8) + 768;
                this.couplingChannel.quantizersOutdated = true;
            } else if (first) {
                return false;
            }
        }
        boolean deltasChanged = reader.readFlag();
        if (deltasChanged && !this.readDeltas()) return false;

        boolean outdated = modelChanged || offsetsChanged || deltasChanged;
        if (this.coupling.used) this.updateQuantizers(this.couplingChannel, outdated);
        for (int channel = 0; channel < this.getChannels(); channel++) this.updateQuantizers(this.channels[channel], outdated);
        return true;
    }

    private void readSnrOffsets() {
        int sum = this.bitAllocation.readCoarseSnrOffset(this.reader);
        if (this.coupling.used) sum += readSnrOffset(this.reader, this.couplingChannel);
        for (int channel = 0; channel < this.getChannels(); channel++) sum += readSnrOffset(this.reader, this.channels[channel]);
        // Section 6.2.2.1: if all of them are 0, there are no mantissas at all
        this.withoutMantissas = sum == 0;
    }

    private static int readSnrOffset(@NotNull PacketBitReader reader, @NotNull CodedChannel channel) {
        channel.fineSnrOffset = reader.read(4);
        channel.fastGainCode = reader.read(3);
        return channel.fineSnrOffset;
    }

    private boolean readDeltas() {
        int couplingCode = this.coupling.used ? this.reader.read(2) : DELTAS_REUSE;
        int mainChannels = this.header.mode.channels;
        int codes = this.reader.read(2 * mainChannels);
        if (!this.readDeltas(this.couplingChannel, couplingCode)) return false;
        for (int channel = 0; channel < mainChannels; channel++) {
            if (!this.readDeltas(this.channels[channel], (codes >> (2 * (mainChannels - 1 - channel))) & 3)) return false;
        }
        return true;
    }

    private boolean readDeltas(@NotNull CodedChannel channel, int code) {
        return switch (code) {
            case DELTAS_REUSE -> true;
            case DELTAS_NEW -> channel.readDeltas(this.reader, BitAllocation.getBand(channel.start));
            case DELTAS_NONE -> {
                channel.clearDeltas();
                yield true;
            }
            default -> false;
        };
    }

    private void updateQuantizers(@NotNull CodedChannel channel, boolean outdated) {
        if (!outdated && !channel.quantizersOutdated) return;
        channel.quantizersOutdated = false;
        if (this.withoutMantissas) {
            Arrays.fill(channel.quantizers, (byte) 0);
        } else {
            this.bitAllocation.allocate(channel, this.header.rateCode);
        }
    }

    /**
     * Reads the mantissas of all channels. The ones of the coupling channel come right behind the first channel that uses it.
     */
    private void readMantissas() {
        this.mantissas.startBlock();
        boolean couplingRead = false;
        for (int channel = 0; channel < this.getChannels(); channel++) {
            CodedChannel coded = this.channels[channel];
            this.mantissas.read(this.reader, coded, this.spectrums[channel], this.getNoise(channel));
            Arrays.fill(this.spectrums[channel], coded.end, CodedChannel.MAX_BINS, 0.0F);
            if ((channel < ChannelMode.MAX_CHANNELS) && this.coupling.coupled[channel] && !couplingRead) {
                this.mantissas.read(this.reader, this.couplingChannel, this.couplingSpectrum, null);
                couplingRead = true;
            }
        }
    }

    /**
     * Undoes the coupling and the rematrixing, and applies the volume.
     */
    private void finishSpectrums() {
        int mainChannels = this.header.mode.channels;
        for (int channel = 0; channel < mainChannels; channel++) {
            if (this.coupling.coupled[channel]) this.coupling.decouple(channel, this.couplingChannel, this.couplingSpectrum, this.spectrums[channel], this.getNoise(channel));
        }
        if (this.header.mode == ChannelMode.STEREO) this.undoRematrixing();
        for (int channel = 0; channel < this.getChannels(); channel++) {
            float gain = this.gains[((this.header.mode == ChannelMode.TWO_PROGRAMS) && (channel == 1)) ? 1 : 0];
            if (gain != 1.0F) multiply(this.spectrums[channel], gain);
        }
    }

    /**
     * Section 6.5.4: calculates left and right from their sum and their difference. That only works for bins that both channels have.
     */
    private void undoRematrixing() {
        float[] left = this.spectrums[0];
        float[] right = this.spectrums[1];
        int limit = Math.min(this.channels[0].end, this.channels[1].end);
        for (int band = 0; band < this.rematrixed.length; band++) {
            if (!this.rematrixed[band]) continue;
            int end = Math.min(REMATRIXING_BANDS[band + 1], limit);
            for (int bin = REMATRIXING_BANDS[band]; bin < end; bin++) {
                float sum = left[bin];
                float difference = right[bin];
                left[bin] = sum + difference;
                right[bin] = sum - difference;
            }
        }
    }

    private static void multiply(float @NotNull [] spectrum, float factor) {
        for (int bin = 0; bin < spectrum.length; bin++) spectrum[bin] *= factor;
    }

    @Nullable
    private NoiseGenerator getNoise(int channel) {
        return this.noisy[channel] ? this.noise : null;
    }

    /**
     * The number of channels of the current frame, including the one for low frequencies.
     */
    int getChannels() {
        return this.header.mode.channels + (this.header.lowFrequency ? 1 : 0);
    }

}
