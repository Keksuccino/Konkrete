package de.keksuccino.persephone.media.video.ac3;

import de.keksuccino.persephone.media.video.audio.PacketBitReader;
import org.jetbrains.annotations.NotNull;
import java.util.Arrays;

/**
 * Reads the parameters of the bit allocation, and makes sure that the quantizers of all channels are up to date before their mantissas get read.
 */
final class BitAllocationReader {

    // How a block changes the delta bit allocation (table 4.11)
    private static final int DELTAS_REUSE = 0;
    private static final int DELTAS_NEW = 1;
    private static final int DELTAS_NONE = 2;
    /** The fast gain code of all channels in blocks of E-AC-3 that don't have own ones. */
    private static final int DEFAULT_FAST_GAIN = 4;

    private final PacketBitReader reader;
    private final FrameHeader header;
    private final FrameSettings settings;
    private final CodedChannel[] channels;
    private final CodedChannel couplingChannel;
    private final BitAllocation bitAllocation = new BitAllocation();
    /** If the last block had no mantissas at all, see {@link #hasNoMantissas}. */
    private boolean withoutMantissas;
    /** The value of all channels, for blocks of E-AC-3 where they don't have own ones. */
    private int sharedSnrOffset;
    /** If the coupling channel got the start of its leaks since coupling is used. */
    private boolean leaksKnown;

    /**
     * @param reader Reads the frames.
     * @param header The header of the current frame.
     * @param settings The settings of the current frame.
     * @param channels All channels of the current frame, see {@link FrameReader#channels}.
     */
    BitAllocationReader(@NotNull PacketBitReader reader, @NotNull FrameHeader header, @NotNull FrameSettings settings, @NotNull CodedChannel @NotNull [] channels) {
        this.reader = reader;
        this.header = header;
        this.settings = settings;
        this.channels = channels;
        this.couplingChannel = channels[FrameReader.COUPLING];
    }

    /**
     * Has to be called before the first block of every frame.
     */
    void startFrame() {
        this.leaksKnown = false;
    }

    /**
     * Reads the parameters of a block, and calculates the quantizers of all channels that something changed for.
     *
     * @param index The number of the block in its frame.
     * @param coupling If the block uses coupling.
     * @return False if they are broken.
     */
    boolean read(int index, boolean coupling) {
        boolean first = index == 0;
        boolean modelChanged = this.settings.allocationModels ? this.reader.readFlag() : first;
        if (modelChanged && this.settings.allocationModels) {
            this.bitAllocation.readModel(this.reader);
        } else if (modelChanged) {
            this.bitAllocation.setDefaultModel();
        }
        boolean offsetsChanged = this.header.extended ? this.readExtendedSnrOffsets(first, coupling) : this.readSnrOffsets(coupling);
        if (first && (!modelChanged || !offsetsChanged)) return false;
        if (this.header.convertible && this.reader.readFlag()) this.reader.skip(10); // convsnroffst
        if (!coupling) {
            this.leaksKnown = false;
        } else if (!this.readLeaks(first)) {
            return false;
        }
        boolean deltasChanged = this.settings.deltas && this.reader.readFlag();
        if (deltasChanged && !this.readDeltas(coupling)) return false;
        boolean withoutMantissas = this.hasNoMantissas(coupling);
        boolean outdated = modelChanged || offsetsChanged || deltasChanged || (withoutMantissas != this.withoutMantissas);
        this.withoutMantissas = withoutMantissas;
        this.updateQuantizers(first, coupling, outdated);
        return true;
    }

    /**
     * Reads how precise the mantissas are, for AC-3.
     *
     * @return If something changed.
     */
    private boolean readSnrOffsets(boolean coupling) {
        if (!this.reader.readFlag()) return false;
        this.bitAllocation.coarseSnrOffset = this.reader.read(6);
        if (coupling) this.readSnrOffset(this.couplingChannel);
        for (int channel = 0; channel < this.header.getChannels(); channel++) this.readSnrOffset(this.channels[channel]);
        return true;
    }

    private void readSnrOffset(@NotNull CodedChannel channel) {
        channel.fineSnrOffset = this.reader.read(4);
        channel.fastGainCode = this.reader.read(3);
    }

    /**
     * The same for E-AC-3, which has more ways to tell it.
     */
    private boolean readExtendedSnrOffsets(boolean first, boolean coupling) {
        int strategy = this.settings.snrStrategy;
        boolean changed = first || ((strategy != FrameSettings.SNR_PER_FRAME) && this.reader.readFlag());
        if (changed) {
            boolean perFrame = strategy == FrameSettings.SNR_PER_FRAME;
            this.bitAllocation.coarseSnrOffset = perFrame ? this.settings.coarseSnrOffset : this.reader.read(6);
            if (strategy == FrameSettings.SNR_PER_CHANNEL) {
                if (coupling) this.couplingChannel.fineSnrOffset = this.reader.read(4);
                for (int channel = 0; channel < this.header.getChannels(); channel++) this.channels[channel].fineSnrOffset = this.reader.read(4);
            } else {
                this.sharedSnrOffset = perFrame ? this.settings.fineSnrOffset : this.reader.read(4);
            }
        }
        if (strategy != FrameSettings.SNR_PER_CHANNEL) {
            // Also for channels that only start to be used in this block
            for (CodedChannel channel : this.channels) channel.fineSnrOffset = this.sharedSnrOffset;
        }
        boolean fastGainCodes = this.settings.fastGainCodes && this.reader.readFlag();
        if (coupling) changed |= this.setFastGain(this.couplingChannel, fastGainCodes);
        for (int channel = 0; channel < this.header.getChannels(); channel++) changed |= this.setFastGain(this.channels[channel], fastGainCodes);
        return changed;
    }

    /**
     * @return If it's different from the one of the block before.
     */
    private boolean setFastGain(@NotNull CodedChannel channel, boolean inBlock) {
        int code = inBlock ? this.reader.read(3) : DEFAULT_FAST_GAIN;
        boolean changed = code != channel.fastGainCode;
        channel.fastGainCode = code;
        return changed;
    }

    /**
     * Reads where the leaks of the coupling channel start.
     *
     * @return False if they are missing.
     */
    private boolean readLeaks(boolean first) {
        // In E-AC-3, the first block with coupling has no flag, because it always needs them
        if (!(this.header.extended && !this.leaksKnown) && !this.reader.readFlag()) return !first;
        this.couplingChannel.fastLeak = (this.reader.read(3) << 8) + 768;
        this.couplingChannel.slowLeak = (this.reader.read(3) << 8) + 768;
        this.couplingChannel.quantizersOutdated = true;
        this.leaksKnown = true;
        return true;
    }

    private boolean readDeltas(boolean coupling) {
        int couplingCode = coupling ? this.reader.read(2) : DELTAS_REUSE;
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

    /**
     * Section 6.2.2.1: if the SNR offsets of all channels that the block uses are 0, there are no mantissas at all.
     */
    private boolean hasNoMantissas(boolean coupling) {
        if ((this.bitAllocation.coarseSnrOffset != 0) || (coupling && (this.couplingChannel.fineSnrOffset != 0))) return false;
        for (int channel = 0; channel < this.header.getChannels(); channel++) {
            if (this.channels[channel].fineSnrOffset != 0) return false;
        }
        return true;
    }

    private void updateQuantizers(boolean first, boolean coupling, boolean outdated) {
        if (coupling) this.updateQuantizers(FrameReader.COUPLING, first, outdated);
        for (int channel = 0; channel < this.header.getChannels(); channel++) this.updateQuantizers(channel, first, outdated);
    }

    private void updateQuantizers(int channel, boolean first, boolean outdated) {
        CodedChannel coded = this.channels[channel];
        if (!outdated && !coded.quantizersOutdated) return;
        coded.quantizersOutdated = false;
        // The first block has all values of such a channel. Its quantizers have to stay, because they still tell which bins get noise
        boolean hybrid = this.settings.hybrid[channel];
        if (hybrid && !first) return;
        if (this.withoutMantissas) {
            Arrays.fill(coded.quantizers, (byte) 0);
        } else {
            this.bitAllocation.allocate(coded, this.header.rateCode, hybrid);
        }
    }

}
