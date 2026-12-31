package de.keksuccino.persephone.media.video.ac3;

import de.keksuccino.persephone.media.video.audio.PacketBitReader;
import org.jetbrains.annotations.NotNull;
import java.util.Arrays;

/**
 * Finds out how many bits every mantissa has (section 6.2 of the specification).<br><br>
 *
 * Frames don't contain these numbers. Instead, the encoder and the decoder both calculate them from the exponents, with a model of the human ear: loud frequencies hide quiet ones next to them, so
 * those need less precision, or no bits at all. The frame only has a few parameters for that model. <b>The result must be exactly the same as in the encoder.</b> If a single mantissa gets a different
 * number of bits, everything behind it in the block is garbage. So all of this uses whole numbers, and nothing in here can be simplified or rounded in another way.<br><br>
 *
 * All levels are logarithmic: 128 stands for 6 dB, one bit of precision. The steps for every channel are:
 * <ol>
 *     <li>The bins get combined into 50 bands, with about the same width for the ear.</li>
 *     <li>The masking curve tells how loud noise can be in every band until somebody hears it. A loud band also hides noise in the ones above it, but less with every band. Two "leaks" with a fast and
 *     a slow decay describe that. The curve never goes below the hearing threshold, which is what the ear hears in silence.</li>
 *     <li>The distance of every bin to the masking curve decides about its precision.</li>
 * </ol>
 */
final class BitAllocation {

    /** From the tables 6.6 to 6.11. */
    private static final int[] SLOW_DECAYS = { 0x0F, 0x11, 0x13, 0x15 };
    private static final int[] FAST_DECAYS = { 0x3F, 0x53, 0x67, 0x7B };
    private static final int[] SLOW_GAINS = { 0x540, 0x4D8, 0x478, 0x410 };
    private static final int[] KNEES = { 0x000, 0x700, 0x900, 0xB00 };
    /** The last one is 0xF800 in the specification, that's a negative number with 16 bits. */
    private static final int[] FLOORS = { 0x2F0, 0x2B0, 0x270, 0x230, 0x1F0, 0x170, 0x0F0, -0x800 };
    private static final int[] FAST_GAINS = { 0x080, 0x100, 0x180, 0x200, 0x280, 0x300, 0x380, 0x400 };
    /** bndtab (table 6.12): the first bin of every band, and the end of the last one. */
    private static final short[] BAND_STARTS = { 0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16, 17, 18, 19, 20, 21, 22, 23, 24, 25, 26, 27, 28, 31, 34, 37, 40, 43, 46, 49, 55, 61, 67, 73, 79, 85, 97, 109, 121, 133, 157, 181, 205, 229, 253 };
    /** masktab (table 6.13): the band of every bin. */
    private static final byte[] BANDS_OF_BINS = new byte[CodedChannel.MAX_BINS];
    /** latab (table 6.14): how much louder two sounds are together than the louder one of them. The index is half of the difference between them. */
    private static final byte[] ADDITIONS = {
            64, 63, 62, 61, 60, 59, 58, 57, 56, 55, 54, 53, 52, 52, 51, 50, 49, 48, 47, 47, 46, 45, 44, 44, 43, 42, 41, 41, 40, 39, 38, 38,
            37, 36, 36, 35, 35, 34, 33, 33, 32, 32, 31, 30, 30, 29, 29, 28, 28, 27, 27, 26, 26, 25, 25, 24, 24, 23, 23, 22, 22, 21, 21, 21,
            20, 20, 19, 19, 19, 18, 18, 18, 17, 17, 17, 16, 16, 16, 15, 15, 15, 14, 14, 14, 13, 13, 13, 13, 12, 12, 12, 12, 11, 11, 11, 11,
            10, 10, 10, 10, 10, 9, 9, 9, 9, 9, 8, 8, 8, 8, 8, 8, 7, 7, 7, 7, 7, 7, 6, 6, 6, 6, 6, 6, 6, 6, 5, 5,
            5, 5, 5, 5, 5, 5, 4, 4, 4, 4, 4, 4, 4, 4, 4, 4, 4, 3, 3, 3, 3, 3, 3, 3, 3, 3, 3, 3, 3, 3, 3, 2,
            2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1,
            1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0,
            0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0
    };
    /** hth (table 6.15): the hearing threshold of every band for 48, 44.1 and 32 kHz. */
    private static final short[][] HEARING_THRESHOLDS = {
            { 0x4D0, 0x4D0, 0x440, 0x400, 0x3E0, 0x3C0, 0x3B0, 0x3B0, 0x3A0, 0x3A0, 0x3A0, 0x3A0, 0x3A0, 0x390, 0x390, 0x390, 0x380, 0x380, 0x370, 0x370, 0x360, 0x360, 0x350, 0x350, 0x340, 0x340, 0x330, 0x320, 0x310, 0x300, 0x2F0, 0x2F0, 0x2F0, 0x2F0, 0x300, 0x310, 0x340, 0x390, 0x3E0, 0x420, 0x460, 0x490, 0x4A0, 0x460, 0x440, 0x440, 0x520, 0x800, 0x840, 0x840 },
            { 0x4F0, 0x4F0, 0x460, 0x410, 0x3E0, 0x3D0, 0x3C0, 0x3B0, 0x3B0, 0x3A0, 0x3A0, 0x3A0, 0x3A0, 0x3A0, 0x390, 0x390, 0x390, 0x380, 0x380, 0x380, 0x370, 0x370, 0x360, 0x360, 0x350, 0x350, 0x340, 0x340, 0x320, 0x310, 0x300, 0x2F0, 0x2F0, 0x2F0, 0x2F0, 0x300, 0x320, 0x350, 0x390, 0x3E0, 0x420, 0x450, 0x4A0, 0x490, 0x460, 0x440, 0x480, 0x630, 0x840, 0x840 },
            { 0x580, 0x580, 0x4B0, 0x450, 0x420, 0x3F0, 0x3E0, 0x3D0, 0x3C0, 0x3B0, 0x3B0, 0x3B0, 0x3A0, 0x3A0, 0x3A0, 0x3A0, 0x3A0, 0x3A0, 0x3A0, 0x3A0, 0x390, 0x390, 0x390, 0x390, 0x380, 0x380, 0x380, 0x370, 0x360, 0x350, 0x340, 0x330, 0x320, 0x310, 0x300, 0x2F0, 0x2F0, 0x2F0, 0x300, 0x310, 0x330, 0x350, 0x3C0, 0x410, 0x470, 0x4A0, 0x460, 0x440, 0x450, 0x4E0 }
    };
    /** baptab (table 6.16): the quantizer for every distance to the masking curve, in steps of 1.5 dB. */
    private static final byte[] QUANTIZERS = { 0, 1, 1, 1, 1, 1, 2, 2, 3, 3, 3, 4, 4, 5, 5, 6, 6, 6, 6, 7, 7, 7, 7, 8, 8, 8, 8, 9, 9, 9, 9, 10, 10, 10, 10, 11, 11, 11, 11, 12, 12, 12, 12, 13, 13, 13, 13, 14, 14, 14, 14, 14, 14, 14, 14, 15, 15, 15, 15, 15, 15, 15, 15, 15 };
    /** hebaptab (table E.2.1): the same for the {@link HybridTransform}, which has other quantizers. */
    private static final byte[] HYBRID_QUANTIZERS = { 0, 1, 2, 3, 4, 5, 6, 7, 8, 8, 8, 8, 9, 9, 9, 10, 10, 10, 10, 11, 11, 11, 11, 12, 12, 12, 12, 13, 13, 13, 13, 14, 14, 14, 14, 15, 15, 15, 15, 16, 16, 16, 16, 17, 17, 17, 17, 18, 18, 18, 18, 18, 18, 18, 18, 19, 19, 19, 19, 19, 19, 19, 19, 19 };

    /** The level of a bin with the exponent 0. */
    private static final int MAX_LEVEL = 3072;
    /** The highest level of a band: all 24 bins of the largest ones have the exponent 0. */
    private static final int MAX_BAND_LEVEL = 3361;
    /**
     * How loud a band is together with another bin. Every step needs the result of the one before, so a single access to this table is much faster than calculating it with {@link #ADDITIONS}. The
     * index is the level of the band plus the distance of the bin to {@link #MAX_LEVEL}, and the result is also higher by that distance.
     */
    private static final short[] SUMS = new short[MAX_BAND_LEVEL + (CodedChannel.MAX_EXPONENT << 7) + 1];
    /** Only below this band, tones that are much louder than the band before them make the masking curve lower. */
    private static final int LOW_BANDS = 22;

    static {
        // The louder one of both, and what gets added to it. That's 0 for all differences that are too large for the other table
        Arrays.fill(SUMS, 0, MAX_LEVEL, (short) MAX_LEVEL);
        for (int i = MAX_LEVEL; i < SUMS.length; i++) SUMS[i] = (short) i;
        for (int difference = 0; difference < (2 * ADDITIONS.length); difference++) {
            SUMS[MAX_LEVEL + difference] += ADDITIONS[difference >> 1];
            if (difference > 0) SUMS[MAX_LEVEL - difference] += ADDITIONS[difference >> 1];
        }
        for (int band = 0; band < CodedChannel.BANDS; band++) {
            for (int bin = BAND_STARTS[band]; bin < BAND_STARTS[band + 1]; bin++) BANDS_OF_BINS[bin] = (byte) band;
        }
    }

    // The parameters that count for all channels. The names in the comments are the ones of the specification
    /** sdecay. */
    private int slowDecay;
    /** fdecay. */
    private int fastDecay;
    /** sgain. */
    private int slowGain;
    /** dbknee: quiet bands below this level get a higher masking curve. */
    private int knee;
    private int floor;
    /** csnroffst, how much precision there is altogether. */
    int coarseSnrOffset;
    /** The level of every band (bndpsd). */
    private final int[] levels = new int[CodedChannel.BANDS];
    /** The address in the table of the quantizers for a bin with the exponent 0, for every band. */
    private final int[] addresses = new int[CodedChannel.BANDS];

    /**
     * Reads the parameters of the model.
     */
    void readModel(@NotNull PacketBitReader reader) {
        this.slowDecay = SLOW_DECAYS[reader.read(2)];
        this.fastDecay = FAST_DECAYS[reader.read(2)];
        this.slowGain = SLOW_GAINS[reader.read(2)];
        this.knee = KNEES[reader.read(2)];
        this.floor = FLOORS[reader.read(3)];
    }

    /**
     * Sets the parameters for frames of E-AC-3 that don't have any (section E.1.2.4).
     */
    void setDefaultModel() {
        this.slowDecay = SLOW_DECAYS[2];
        this.fastDecay = FAST_DECAYS[1];
        this.slowGain = SLOW_GAINS[1];
        this.knee = KNEES[2];
        this.floor = FLOORS[7];
    }

    static int getBand(int bin) {
        return BANDS_OF_BINS[bin];
    }

    /**
     * Calculates the quantizers of all bins of a channel.
     *
     * @param rateCode See {@link FrameHeader#rateCode}. The hearing threshold depends on the sample rate.
     * @param hybrid If the channel uses the {@link HybridTransform}.
     */
    void allocate(@NotNull CodedChannel channel, int rateCode, boolean hybrid) {
        this.calculateLevels(channel);
        int[] levels = this.levels;
        short[] thresholds = HEARING_THRESHOLDS[rateCode];
        byte[] table = hybrid ? HYBRID_QUANTIZERS : QUANTIZERS;
        int firstBand = getBand(channel.start);
        int endBand = getBand(channel.end - 1) + 1;
        int fastGain = FAST_GAINS[channel.fastGainCode];
        int snrOffset = (((this.coarseSnrOffset - 15) << 4) + channel.fineSnrOffset) << 2;

        // The coupling channel starts in the middle of the spectrum, so it needs the state of the leaks from the frame. In all other channels, every band starts them again until one isn't louder than
        // the next one. That can be band 2 at the earliest and band 6 at the latest
        boolean coupling = channel.start != 0;
        boolean leaking = coupling;
        int fastLeak = channel.fastLeak;
        int slowLeak = channel.slowLeak;
        int toneOffset = 0;
        for (int band = firstBand; band < endBand; band++) {
            int level = levels[band];
            boolean last = band == (endBand - 1);
            if (coupling || (band >= LOW_BANDS)) {
                toneOffset = 0;
            } else if (!last) {
                toneOffset = updateToneOffset(toneOffset, band, level, levels[band + 1]);
            }
            fastLeak = leaking ? Math.max(fastLeak - this.fastDecay, level - fastGain) : (level - fastGain);
            slowLeak = leaking ? Math.max(slowLeak - this.slowDecay, level - this.slowGain) : (level - this.slowGain);
            int mask = fastLeak - toneOffset;
            if (leaking) mask = Math.max(mask, slowLeak);
            if ((band >= 2) && ((band >= 6) || (level <= levels[band + 1]))) leaking = true;

            if (level < this.knee) mask += (this.knee - level) >> 2;
            mask = Math.max(mask, thresholds[band]) + channel.deltas[band - firstBand];
            mask = (Math.max(0, mask - snrOffset - this.floor) & 0x1FE0) + this.floor;
            this.addresses[band] = (MAX_LEVEL - mask) >> 5;
        }
        this.setQuantizers(channel, table);
    }

    /**
     * Combines the bins of every band to one level (sections 6.2.2.2 and 6.2.2.3).
     */
    private void calculateLevels(@NotNull CodedChannel channel) {
        byte[] exponents = channel.exponents;
        int bin = channel.start;
        for (int band = getBand(bin); bin < channel.end; band++) {
            int end = Math.min(BAND_STARTS[band + 1], channel.end);
            int level = MAX_LEVEL - (exponents[bin++] << 7);
            for (; bin < end; bin++) {
                int distance = exponents[bin] << 7;
                level = SUMS[level + distance] - distance;
            }
            this.levels[band] = level;
        }
    }

    /**
     * calc_lowcomp (section 6.2.2.4). Noise below a loud low tone isn't hidden well, so it needs more precision there. That's the case if the next band is exactly 12 dB louder, which is the most that
     * exponents allow.
     */
    private static int updateToneOffset(int offset, int band, int level, int nextLevel) {
        if (band >= 20) return Math.max(0, offset - 128);
        if ((level + 256) == nextLevel) return (band < 7) ? 384 : 320;
        return (level > nextLevel) ? Math.max(0, offset - 64) : offset;
    }

    /**
     * Section 6.2.2.7. The address for the table is {@code (level - mask) >> 5}, and the level of a bin is {@link #MAX_LEVEL} minus 128 times its exponent. So with every exponent, the address just
     * gets smaller by 4. This is a single loop over all bins and not one per band, because most bands are very short.
     *
     * @param table The quantizer for every address.
     */
    private void setQuantizers(@NotNull CodedChannel channel, byte @NotNull [] table) {
        byte[] exponents = channel.exponents;
        byte[] quantizers = channel.quantizers;
        int[] addresses = this.addresses;
        int end = channel.end;
        for (int bin = channel.start; bin < end; bin++) quantizers[bin] = table[Math.max(0, Math.min(table.length - 1, addresses[BANDS_OF_BINS[bin]] - (4 * exponents[bin])))];
    }

}
