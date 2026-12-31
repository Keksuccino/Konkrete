package de.keksuccino.persephone.media.video.ac3;

import de.keksuccino.persephone.media.video.audio.PacketBitReader;
import org.jetbrains.annotations.NotNull;
import java.util.Arrays;

/**
 * What counts for all blocks of a frame, and which values the blocks have at all. It gets reused for all frames.<br><br>
 *
 * In E-AC-3, this is the "audio frame" between the header and the first block (audfrm, sections E.1.2.3 and E.1.3.2 of the specification). It saves many flags, because most frames don't need most of
 * the tools. AC-3 doesn't have it, there every block has everything.
 */
final class FrameSettings {

    /** Ways to tell the SNR offsets (table E.1.8): once per frame, or once per block with one value for all channels or with one for every channel. */
    static final int SNR_PER_FRAME = 0;
    static final int SNR_PER_BLOCK = 1;
    static final int SNR_PER_CHANNEL = 2;
    /** For {@link #borderCodes}. */
    static final int NO_BORDER_FILTER = -1;
    /** For {@link #transients}. */
    static final int NO_TRANSIENT = -1;

    /** The most blocks in a row that can use the same exponents with the strategies D45 and D25. Exponents that are used longer have D15, the most precise one. */
    private static final int MAX_D45_BLOCKS = 1;
    private static final int MAX_D25_BLOCKS = 3;

    /** blkswe, if blocks tell which channels have short blocks. */
    boolean shortBlockFlags;
    /** dithflage, if blocks tell which channels get noise. Otherwise, all of them do. */
    boolean noiseFlags;
    /** bamode, if blocks have the parameters of the bit allocation. */
    boolean allocationModels;
    /** frmfgaincode, if blocks can have fast gain codes. Only for E-AC-3. */
    boolean fastGainCodes;
    /** dbaflde, if blocks can have a delta bit allocation. */
    boolean deltas;
    /** skipflde, if blocks can have bytes that have to be skipped. */
    boolean skippedBytes;
    /** snroffststr, one of the constants. Only for E-AC-3. */
    int snrStrategy;
    /** Only for {@link #SNR_PER_FRAME}. */
    int coarseSnrOffset;
    int fineSnrOffset;
    /** cplstre, if a block has new settings for coupling. For AC-3, the block itself tells it. */
    final boolean[] couplingChanged = new boolean[FrameReader.MAX_BLOCKS];
    /** cplinu, if a block uses coupling. For AC-3, the block itself tells it. */
    final boolean[] couplingUsed = new boolean[FrameReader.MAX_BLOCKS];
    /** The strategies for the exponents of every block and channel, see {@link CodedChannel#REUSE}. For AC-3, the blocks themselves have them. */
    final int[][] exponentStrategies = new int[FrameReader.MAX_BLOCKS][FrameReader.MAX_CHANNELS + 1];
    /** Which channels use the {@link HybridTransform}, also for the coupling channel. */
    final boolean[] hybrid = new boolean[FrameReader.MAX_CHANNELS + 1];
    /** For the {@link SpectralExtension} of every channel. */
    final int[] borderCodes = new int[ChannelMode.MAX_CHANNELS];
    /** transprocloc, where every channel has a sudden loud sound, see {@link TransientRepair}. It's the number of samples from the start of the frame, and can also be in the next one. */
    final int[] transients = new int[ChannelMode.MAX_CHANNELS];
    /** transproclen, how many samples in front of the noise also get replaced. */
    final int[] transientLengths = new int[ChannelMode.MAX_CHANNELS];

    /**
     * Sets everything for a frame of AC-3.
     */
    void setStandard() {
        this.shortBlockFlags = true;
        this.noiseFlags = true;
        this.allocationModels = true;
        this.deltas = true;
        this.skippedBytes = true;
        Arrays.fill(this.hybrid, false);
        Arrays.fill(this.transients, NO_TRANSIENT);
    }

    /**
     * Reads the settings of a frame of E-AC-3, and goes to the first block.
     *
     * @return False if they are broken.
     */
    boolean readExtended(@NotNull PacketBitReader reader, @NotNull FrameHeader header) {
        boolean complete = header.blocks == FrameReader.MAX_BLOCKS;
        boolean strategiesPerBlock = !complete || reader.readFlag(); // expstre
        boolean hybridAllowed = complete && reader.readFlag(); // ahte
        this.snrStrategy = reader.read(2);
        boolean transients = reader.readFlag(); // transproce
        this.shortBlockFlags = reader.readFlag();
        this.noiseFlags = reader.readFlag();
        this.allocationModels = reader.readFlag();
        this.fastGainCodes = reader.readFlag();
        this.deltas = reader.readFlag();
        this.skippedBytes = reader.readFlag();
        boolean borderFilters = reader.readFlag(); // spxattene
        int coupledBlocks = this.readCoupling(reader, header);
        this.readExponentStrategies(reader, header, strategiesPerBlock, coupledBlocks > 0);
        // convexpstr
        if (header.convertible && (complete || reader.readFlag())) reader.skip(5 * header.mode.channels);
        this.readHybridChannels(reader, header, hybridAllowed, coupledBlocks == FrameReader.MAX_BLOCKS);
        if (this.snrStrategy == SNR_PER_FRAME) {
            this.coarseSnrOffset = reader.read(6);
            this.fineSnrOffset = reader.read(4);
        }
        for (int channel = 0; channel < header.mode.channels; channel++) {
            boolean exists = transients && reader.readFlag(); // chintransproc
            this.transients[channel] = exists ? (4 * reader.read(10)) : NO_TRANSIENT;
            if (exists) this.transientLengths[channel] = reader.read(8);
        }
        for (int channel = 0; channel < header.mode.channels; channel++) this.borderCodes[channel] = (borderFilters && reader.readFlag()) ? reader.read(5) : NO_BORDER_FILTER;
        // blkstrtinfo, where all other blocks start. The logarithm gets rounded up
        if ((header.blocks > 1) && reader.readFlag()) reader.skip((header.blocks - 1) * (4 + (32 - Integer.numberOfLeadingZeros(header.words - 1))));
        return (this.snrStrategy <= SNR_PER_CHANNEL) && !reader.isExhausted();
    }

    /**
     * @return How many blocks use coupling.
     */
    private int readCoupling(@NotNull PacketBitReader reader, @NotNull FrameHeader header) {
        boolean possible = header.mode.ordinal() >= ChannelMode.STEREO.ordinal();
        int count = 0;
        for (int block = 0; block < header.blocks; block++) {
            this.couplingChanged[block] = possible && ((block == 0) || reader.readFlag());
            this.couplingUsed[block] = this.couplingChanged[block] ? reader.readFlag() : ((block > 0) && this.couplingUsed[block - 1]);
            if (this.couplingUsed[block]) count++;
        }
        return count;
    }

    private void readExponentStrategies(@NotNull PacketBitReader reader, @NotNull FrameHeader header, boolean perBlock, boolean coupling) {
        int channels = header.mode.channels;
        if (perBlock) {
            for (int block = 0; block < header.blocks; block++) {
                int[] strategies = this.exponentStrategies[block];
                strategies[FrameReader.COUPLING] = this.couplingUsed[block] ? reader.read(2) : CodedChannel.REUSE;
                for (int channel = 0; channel < channels; channel++) strategies[channel] = reader.read(2);
            }
        } else {
            this.setStrategies(FrameReader.COUPLING, coupling ? reader.read(5) : 0);
            for (int channel = 0; channel < channels; channel++) this.setStrategies(channel, reader.read(5));
        }
        if (!header.lowFrequency) return;
        for (int block = 0; block < header.blocks; block++) this.exponentStrategies[block][channels] = reader.readFlag() ? CodedChannel.D15 : CodedChannel.REUSE;
    }

    /**
     * Sets the strategies of a channel for all blocks. That's table E.1.9, but it can also be calculated: every bit of the code tells if a block after the first one has new exponents, starting with the
     * highest bit, and the strategy depends on how many blocks use them.
     */
    private void setStrategies(int channel, int code) {
        int used = 0;
        for (int block = FrameReader.MAX_BLOCKS - 1; block >= 0; block--) {
            used++;
            if ((block > 0) && ((code & (1 << (FrameReader.MAX_BLOCKS - 1 - block))) == 0)) {
                this.exponentStrategies[block][channel] = CodedChannel.REUSE;
                continue;
            }
            this.exponentStrategies[block][channel] = (used <= MAX_D45_BLOCKS) ? CodedChannel.D45 : ((used <= MAX_D25_BLOCKS) ? CodedChannel.D25 : CodedChannel.D15);
            used = 0;
        }
    }

    /**
     * Reads which channels use the hybrid transform. Only the ones with the same exponents in all blocks can do it, so the others don't have a flag (section E.2.4.2).
     */
    private void readHybridChannels(@NotNull PacketBitReader reader, @NotNull FrameHeader header, boolean allowed, boolean alwaysCoupled) {
        Arrays.fill(this.hybrid, false);
        if (!allowed) return;
        this.hybrid[FrameReader.COUPLING] = alwaysCoupled && this.hasOneSet(FrameReader.COUPLING) && reader.readFlag();
        for (int channel = 0; channel < header.getChannels(); channel++) this.hybrid[channel] = this.hasOneSet(channel) && reader.readFlag();
    }

    private boolean hasOneSet(int channel) {
        int sets = 0;
        for (int block = 0; block < FrameReader.MAX_BLOCKS; block++) {
            if ((this.exponentStrategies[block][channel] != CodedChannel.REUSE) || ((channel == FrameReader.COUPLING) && this.couplingChanged[block])) sets++;
        }
        return sets == 1;
    }

}
