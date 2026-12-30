package de.keksuccino.persephone.media.video.mp3;

import de.keksuccino.persephone.media.video.audio.PacketBitReader;
import org.jetbrains.annotations.NotNull;
import java.util.Arrays;

/**
 * The scale factors of one channel: how much quieter every band is than {@link GranuleInfo#globalGain} (sections 4.2.4 and 4.3.7). Encoders use them to hide the errors of the quantization where nobody
 * hears them. They stay there until the next granule, because the second granule of a frame can use the ones of the first.<br><br>
 *
 * In the right channel of frames with intensity stereo, they are the position between left and right instead, for all bands that have no own values in there, see {@link JointStereo}.
 */
final class ScaleFactors {

    /** The position of a band that isn't stored with intensity stereo. */
    static final int NO_POSITION = -1;
    /** From table 23: what gets added to the bands of a long block with {@link GranuleInfo#preEmphasis}. */
    static final int[] PRE_EMPHASIS = { 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1, 1, 1, 1, 2, 2, 3, 3, 3, 2, 0 };
    /** From table 16: number of bits for the lower and the upper bands with MPEG-1. */
    private static final int[] LOWER_BITS = { 0, 0, 0, 0, 3, 1, 1, 1, 2, 2, 2, 3, 3, 3, 4, 4 };
    private static final int[] UPPER_BITS = { 0, 1, 2, 3, 0, 1, 2, 3, 1, 2, 3, 1, 2, 3, 2, 3 };
    /** From table 15: the groups of bands that can be shared by both granules of a frame. */
    private static final int[] SHARED_GROUPS = { 0, 6, 11, 16, 21 };
    /** For MPEG-1, the largest number is no position. */
    private static final int MAX_POSITION_MPEG1 = 6;
    /**
     * For MPEG-2, the bands are split into four groups with an own number of bits (section 4.2.4, scalefac_compress). There are 6 ways to split them, the last three are only for intensity stereo. For
     * each of them, this has the size of the groups for a long block, for short blocks, and for mixed ones.
     */
    private static final int[][][] GROUPS_MPEG2 = {
            { { 6, 5, 5, 5 }, { 9, 9, 9, 9 }, { 6, 9, 9, 9 } },
            { { 6, 5, 7, 3 }, { 9, 9, 12, 6 }, { 6, 9, 12, 6 } },
            { { 11, 10, 0, 0 }, { 18, 18, 0, 0 }, { 15, 18, 0, 0 } },
            { { 7, 7, 7, 0 }, { 12, 12, 12, 0 }, { 6, 15, 12, 0 } },
            { { 6, 6, 6, 3 }, { 12, 9, 9, 6 }, { 6, 12, 9, 6 } },
            { { 8, 8, 5, 0 }, { 15, 12, 9, 0 }, { 6, 18, 9, 0 } }
    };

    /** For every band of the {@link BandLayout}. */
    final int[] values = new int[BandLayout.MAX_BANDS];
    /** If the values have {@link #PRE_EMPHASIS} added. */
    boolean preEmphasis;
    /** Only for the right channel of frames with intensity stereo: the position of every band, or {@link #NO_POSITION}. */
    final int[] positions = new int[BandLayout.MAX_BANDS];
    /** Only for intensity stereo with MPEG-2: if a step of the position is 3 dB instead of 1.5 dB. */
    boolean coarsePositions;
    /** Number of bits of every group. */
    private final int[] groupBits = new int[4];

    /**
     * Reads the scale factors of a granule with MPEG-1.
     *
     * @param shared See {@link SideInfo#sharedScaleFactors}. Has to be 0 for the first granule of a frame.
     * @param intensity If this is the right channel of a frame with intensity stereo.
     */
    void readMpeg1(@NotNull PacketBitReader reader, @NotNull GranuleInfo info, int shared, boolean intensity) {
        int lowerBits = LOWER_BITS[info.scaleFactorCompress];
        int upperBits = UPPER_BITS[info.scaleFactorCompress];
        this.preEmphasis = info.preEmphasis;
        int count = info.layout.count;
        if (info.blockType == GranuleInfo.SHORT_BLOCKS) {
            // The upper bits are for the bands 6 to 11 of the three blocks. The last band never has a scale factor
            int end = count - 3;
            this.readGroup(reader, 0, end - 18, lowerBits);
            this.readGroup(reader, end - 18, end, upperBits);
            Arrays.fill(this.values, end, count, 0);
        } else {
            for (int group = 0; group < 4; group++) {
                if ((shared & (8 >> group)) == 0) this.readGroup(reader, SHARED_GROUPS[group], SHARED_GROUPS[group + 1], (group < 2) ? lowerBits : upperBits);
            }
            this.values[count - 1] = 0;
        }
        if (intensity) {
            for (int band = 0; band < count; band++) this.positions[band] = (this.values[band] <= MAX_POSITION_MPEG1) ? this.values[band] : NO_POSITION;
            this.finishPositions(info.layout);
        }
    }

    /**
     * Reads the scale factors of a granule with MPEG-2 and MPEG-2.5.
     */
    void readMpeg2(@NotNull PacketBitReader reader, @NotNull GranuleInfo info, boolean intensity) {
        int split = this.setGroupBits(info.scaleFactorCompress, intensity);
        this.preEmphasis = split == 2;
        int layout = (info.blockType != GranuleInfo.SHORT_BLOCKS) ? 0 : ((info.mixedSubbands > 0) ? 2 : 1);
        int[] sizes = GROUPS_MPEG2[split][layout];
        int start = 0;
        for (int group = 0; group < 4; group++) {
            int end = start + sizes[group];
            int bits = this.groupBits[group];
            this.readGroup(reader, start, end, bits);
            if (intensity) {
                // The largest number that a group can have is no position (section 4.3.11.2), except for groups without any bits, which have the position 0 (section 4.2.4). FFmpeg and mpg123 play these
                // bands as if the number was a real position, so they give another sound for them. Apple's decoder does the same as this one
                int max = (bits == 0) ? 0 : ((1 << bits) - 2);
                for (int band = start; band < end; band++) this.positions[band] = (this.values[band] <= max) ? this.values[band] : NO_POSITION;
            }
            start = end;
        }
        Arrays.fill(this.values, start, info.layout.count, 0);
        if (intensity) this.finishPositions(info.layout);
    }

    /**
     * Reads how the scale factors are stored with MPEG-2.
     *
     * @return Index for {@link #GROUPS_MPEG2}.
     */
    private int setGroupBits(int compress, boolean intensity) {
        int[] bits = this.groupBits;
        if (!intensity) {
            if (compress < 400) {
                bits[0] = (compress >> 4) / 5;
                bits[1] = (compress >> 4) % 5;
                bits[2] = (compress >> 2) & 3;
                bits[3] = compress & 3;
                return 0;
            }
            bits[3] = 0;
            if (compress < 500) {
                bits[0] = ((compress - 400) >> 2) / 5;
                bits[1] = ((compress - 400) >> 2) % 5;
                bits[2] = compress & 3;
                return 1;
            }
            bits[0] = (compress - 500) / 3;
            bits[1] = (compress - 500) % 3;
            bits[2] = 0;
            return 2;
        }
        this.coarsePositions = (compress & 1) != 0;
        int rest = compress >> 1;
        bits[3] = 0;
        if (rest < 180) {
            bits[0] = rest / 36;
            bits[1] = (rest % 36) / 6;
            bits[2] = rest % 6;
            return 3;
        }
        if (rest < 244) {
            bits[0] = (rest - 180) >> 4;
            bits[1] = ((rest - 180) >> 2) & 3;
            bits[2] = (rest - 180) & 3;
            return 4;
        }
        bits[0] = (rest - 244) / 3;
        bits[1] = (rest - 244) % 3;
        bits[2] = 0;
        return 5;
    }

    private void readGroup(@NotNull PacketBitReader reader, int start, int end, int bits) {
        for (int band = start; band < end; band++) this.values[band] = reader.read(bits);
    }

    /**
     * The highest band has no scale factor, so it has the position of the band below it. With short blocks, that's the case for every block.
     */
    private void finishPositions(@NotNull BandLayout layout) {
        int last = layout.count - 1;
        if (layout.isShort(last)) {
            for (int band = last - 2; band <= last; band++) this.positions[band] = this.positions[band - 3];
        } else {
            this.positions[last] = this.positions[last - 1];
        }
    }

}
