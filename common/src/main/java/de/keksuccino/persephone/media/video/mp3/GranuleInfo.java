package de.keksuccino.persephone.media.video.mp3;

import de.keksuccino.persephone.media.video.audio.PacketBitReader;
import org.jetbrains.annotations.NotNull;

/**
 * The settings for one channel of one granule, which are a part of the side info (table 4, section 4.2.4).<br><br>
 *
 * The lines of a granule are stored in three parts. The lowest ones can have any value and come in pairs ("big values"). They are split into three regions with an own Huffman table for each. After that
 * come groups of four lines with values from -1 to 1, until {@link #dataLength} is reached. All lines above are 0.
 */
final class GranuleInfo {

    /** One long block with the normal window. */
    static final int NORMAL_BLOCK = 0;
    /** One long block that is followed by short ones. */
    static final int START_BLOCK = 1;
    /** Three short blocks. */
    static final int SHORT_BLOCKS = 2;
    /** One long block that follows after short ones. */
    static final int STOP_BLOCK = 3;

    /** Number of bits of the main data that belong to this, for the scale factors and the lines together. */
    int dataLength;
    /** The end of every region of the big values. The last one is the end of all of them. It can be larger than the number of lines if the data is broken. */
    final int[] regionEnds = new int[3];
    /** Number of the Huffman table of every region, 0 to 31. */
    final int[] tables = new int[3];
    /** If the groups of four lines use the second one of both tables for them. */
    boolean secondQuadTable;
    /** How loud everything is, in steps of 1.5 dB. */
    int globalGain;
    /** How much quieter every one of the short blocks is, in steps of 12 dB. */
    final int[] blockGains = new int[3];
    /** Decides about the number of bits of the scale factors. */
    int scaleFactorCompress;
    /** If a step of the scale factors is 6 dB instead of 3 dB. */
    boolean coarseScaleFactors;
    /** If the scale factors get {@link ScaleFactors#PRE_EMPHASIS} added. Only for MPEG-1, for the others it's a part of {@link #scaleFactorCompress}. */
    boolean preEmphasis;
    int blockType;
    /** How many of the lowest subbands have a long block with the normal window, no matter what the block type is ("mixed blocks"). Mostly 0. */
    int mixedSubbands;
    BandLayout layout;

    /**
     * Reads the settings of the next channel.
     *
     * @return False if they are broken.
     */
    boolean read(@NotNull PacketBitReader reader, boolean mpeg1, @NotNull ScaleFactorBands bands) {
        this.dataLength = reader.read(12);
        int bigValuesEnd = 2 * reader.read(9);
        this.globalGain = reader.read(8);
        this.scaleFactorCompress = reader.read(mpeg1 ? 4 : 9);
        boolean special = reader.readFlag();
        int firstRegionBands;
        int secondRegionBands;
        if (special) {
            this.blockType = reader.read(2);
            this.mixedSubbands = reader.readFlag() ? bands.mixedLongSubbands : 0;
            this.tables[0] = reader.read(5);
            this.tables[1] = reader.read(5);
            this.tables[2] = 0;
            for (int block = 0; block < 3; block++) this.blockGains[block] = reader.read(3);
            // There are only two regions, and the first one has a fixed size. In mixed blocks of MPEG-2, it ends between two short blocks. That looks strange, but the notes about region0_count in section
            // 4.2.4 describe exactly this case. FFmpeg and mpg123 let it end with the long block instead, so they give another sound for such blocks. Apple's decoder does the same as this one
            firstRegionBands = ((this.blockType == SHORT_BLOCKS) && (this.mixedSubbands == 0)) ? 9 : 8;
            secondRegionBands = BandLayout.MAX_BANDS;
        } else {
            this.blockType = NORMAL_BLOCK;
            this.mixedSubbands = 0;
            for (int region = 0; region < 3; region++) this.tables[region] = reader.read(5);
            firstRegionBands = reader.read(4) + 1;
            secondRegionBands = reader.read(3) + 1;
        }
        this.preEmphasis = mpeg1 && reader.readFlag();
        this.coarseScaleFactors = reader.readFlag();
        this.secondQuadTable = reader.readFlag();

        if (this.blockType != SHORT_BLOCKS) {
            this.layout = bands.longBlock;
        } else {
            this.layout = (this.mixedSubbands > 0) ? bands.mixedBlocks : bands.shortBlocks;
        }
        this.regionEnds[0] = Math.min(bigValuesEnd, this.layout.starts[firstRegionBands]);
        this.regionEnds[1] = Math.min(bigValuesEnd, this.layout.starts[Math.min(this.layout.count, firstRegionBands + secondRegionBands)]);
        this.regionEnds[2] = bigValuesEnd;
        // The normal block type can only be chosen by leaving out the special settings
        return (bigValuesEnd <= FrameDecoder.GRANULE_SAMPLES) && (!special || (this.blockType != NORMAL_BLOCK));
    }

}
