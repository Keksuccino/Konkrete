package de.keksuccino.persephone.media.video.opus.celt;

import de.keksuccino.persephone.media.video.opus.FrequencyTable;
import de.keksuccino.persephone.media.video.opus.RangeDecoder;
import org.jetbrains.annotations.NotNull;

/**
 * Splits the bits of a frame between its bands (RFC 6716, section 4.3.3). Most of it follows from the size of the frame, and only a few adjustments are stored. A wrong result makes the rest of the frame
 * unreadable, so everything uses integers, and the order of all steps and roundings matters.<br><br>
 *
 * All numbers of bits are in eighths of a bit, except for the fine energy.
 */
final class BitAllocation {

    /** More bits per channel are never used for the fine energy of a band. */
    static final int MAX_FINE_BITS = 8;
    private static final int BIT = Bands.BIT_FRACTIONS;
    /** Table 57: 1/32 bits per bin for every band and quality. */
    private static final short[][] STATIC_ALLOCATION = {
            {0, 90, 110, 118, 126, 134, 144, 152, 162, 172, 200},
            {0, 80, 100, 110, 119, 127, 137, 145, 155, 165, 200},
            {0, 75, 90, 103, 112, 120, 130, 138, 148, 158, 200},
            {0, 69, 84, 93, 104, 114, 124, 132, 142, 152, 200},
            {0, 63, 78, 86, 95, 103, 113, 123, 133, 143, 200},
            {0, 56, 71, 80, 89, 97, 107, 117, 127, 137, 200},
            {0, 49, 65, 75, 83, 91, 101, 111, 121, 131, 200},
            {0, 40, 58, 70, 78, 85, 95, 105, 115, 125, 200},
            {0, 34, 51, 65, 72, 78, 88, 98, 108, 118, 198},
            {0, 29, 45, 59, 66, 72, 82, 92, 102, 112, 193},
            {0, 20, 39, 53, 60, 66, 76, 86, 96, 106, 188},
            {0, 18, 32, 47, 54, 60, 70, 80, 90, 100, 183},
            {0, 10, 26, 40, 47, 54, 64, 74, 84, 94, 178},
            {0, 0, 20, 31, 39, 47, 57, 67, 77, 87, 173},
            {0, 0, 12, 23, 32, 41, 51, 61, 71, 81, 168},
            {0, 0, 0, 15, 25, 35, 45, 55, 65, 75, 163},
            {0, 0, 0, 4, 17, 29, 39, 49, 59, 69, 158},
            {0, 0, 0, 0, 12, 23, 33, 43, 53, 63, 153},
            {0, 0, 0, 0, 1, 16, 26, 36, 46, 56, 148},
            {0, 0, 0, 0, 0, 10, 15, 20, 30, 45, 129},
            {0, 0, 0, 0, 0, 1, 1, 1, 1, 20, 104},
    };
    /** One more quality above the highest one of the table: all bands get as much as they can use. */
    private static final int MAX_QUALITY = 11;
    /**
     * How much every band can use, in 1/32 bits per bin above 2 bits (cache_caps50 in the specification, which only has it in its code). There is a row for every size shift, first for mono and then for
     * stereo.
     */
    private static final short[][] MAX_ALLOCATION = {
            {224, 224, 224, 224, 224, 224, 224, 224, 160, 160, 160, 160, 185, 185, 185, 178, 178, 168, 134, 61, 37},
            {224, 224, 224, 224, 224, 224, 224, 224, 240, 240, 240, 240, 207, 207, 207, 198, 198, 183, 144, 66, 40},
            {160, 160, 160, 160, 160, 160, 160, 160, 185, 185, 185, 185, 193, 193, 193, 183, 183, 172, 138, 64, 38},
            {240, 240, 240, 240, 240, 240, 240, 240, 207, 207, 207, 207, 204, 204, 204, 193, 193, 180, 143, 66, 40},
            {185, 185, 185, 185, 185, 185, 185, 185, 193, 193, 193, 193, 193, 193, 193, 183, 183, 172, 138, 65, 39},
            {207, 207, 207, 207, 207, 207, 207, 207, 204, 204, 204, 204, 201, 201, 201, 188, 188, 176, 141, 66, 40},
            {193, 193, 193, 193, 193, 193, 193, 193, 193, 193, 193, 193, 194, 194, 194, 184, 184, 173, 139, 65, 39},
            {204, 204, 204, 204, 204, 204, 204, 204, 201, 201, 201, 201, 198, 198, 198, 187, 187, 175, 140, 66, 40},
    };
    /** Table 58. */
    private static final FrequencyTable TRIM_MODEL = FrequencyTable.of(2, 2, 5, 10, 22, 46, 22, 10, 5, 2, 2);
    private static final int DEFAULT_TRIM = 5;
    private static final int FIRST_BOOST_COST = 6;
    private static final int MIN_BOOST_COST = 2;
    /** The interpolation between two qualities has 2 to the power of this many steps. */
    private static final int INTERPOLATION_BITS = 6;
    /**
     * The fine energy of a band roughly gets as many bits as a single value of the band has on average, plus half of the logarithm of the band size, minus this (in eighths of a bit). So a larger
     * number would mean less for the energy and more for the shape.
     */
    private static final int FINE_OFFSET = 21;

    /** The bits for the shape of every band and all of its channels. */
    final int[] shapeBits = new int[Bands.COUNT];
    /** Whole bits per channel. */
    final int[] fineBits = new int[Bands.COUNT];
    /** Bands that get bits at the end of the frame only after all others. */
    final boolean[] lowPriority = new boolean[Bands.COUNT];
    /** Bands from here on have no shape bits. */
    int codedBands;
    /** Bands from here on only have one shape for both channels. It's behind the last band if there is no such band, and before the first one in mono packets. */
    int intensityBand;
    /** The channels are stored separately, instead of as mid and side. */
    boolean dualStereo;
    /** Bits that no band could use yet. */
    int balance;
    /** What is reserved for the flag of {@link AntiCollapse} at the end of the frame. */
    int antiCollapseBits;

    private final int[] limits = new int[Bands.COUNT];
    private final int[] boosts = new int[Bands.COUNT];
    private final int[] trims = new int[Bands.COUNT];
    /** Bands with less than this don't get any shape bits, because their spectrum would be too sparse. */
    private final int[] minimums = new int[Bands.COUNT];
    private final int[] lowerBits = new int[Bands.COUNT];
    private final int[] upperBits = new int[Bands.COUNT];

    /**
     * Reads the adjustments and calculates everything.
     */
    void read(@NotNull RangeDecoder range, @NotNull FrameSettings frame) {
        int channels = frame.channels;
        short[] maxAllocation = MAX_ALLOCATION[(2 * frame.sizeShift) + channels - 1];
        for (int band = frame.startBand; band < frame.endBand; band++) this.limits[band] = ((maxAllocation[band] + 64) * channels * getSize(frame, band)) >> 2;
        int size = range.getSize() * 8 * BIT;
        int boosted = this.readBoosts(range, frame, size);
        int trim = (range.getUsedBitFractions() + (6 * BIT) <= (size - boosted)) ? TRIM_MODEL.read(range) : DEFAULT_TRIM;
        for (int band = frame.startBand; band < frame.endBand; band++) {
            int bins = getSize(frame, band);
            this.minimums[band] = Math.max(channels * BIT, (bins * 3 * BIT) >> 4);
            this.trims[band] = (channels * bins * (trim - DEFAULT_TRIM - frame.sizeShift) * (frame.endBand - band - 1) * BIT) >> 6;
            // Bands with a single bin profit more from the energy than from the shape
            if (bins == 1) this.trims[band] -= channels * BIT;
        }

        int total = size - range.getUsedBitFractions() - 1;
        this.antiCollapseBits = (frame.isTransient && (frame.sizeShift >= 2) && (total >= ((frame.sizeShift + 2) * BIT))) ? BIT : 0;
        total = Math.max(total - this.antiCollapseBits, 0);
        int skipBits = (total >= BIT) ? BIT : 0;
        total -= skipBits;
        int intensityBits = (channels == 2) ? Bands.logarithm(frame.endBand - frame.startBand + 1) : 0;
        if (intensityBits > total) intensityBits = 0;
        total -= intensityBits;
        // The text of the specification asks for more bits than the flag needs, but the format also has it if there are exactly enough
        int dualStereoBits = ((intensityBits > 0) && (total >= BIT)) ? BIT : 0;
        total -= dualStereoBits;

        int used = this.interpolate(frame, total);
        this.readStereoAndSkippedBands(range, frame, total, used, skipBits, intensityBits, dualStereoBits);
        this.splitFineBits(frame);
    }

    private static int getSize(@NotNull FrameSettings frame, int band) {
        return (Bands.EDGES[band + 1] - Bands.EDGES[band]) << frame.sizeShift;
    }

    /**
     * Every band can get more bits in several steps.
     *
     * @return The sum of all boosts.
     */
    private int readBoosts(@NotNull RangeDecoder range, @NotNull FrameSettings frame, int size) {
        int sum = 0;
        int firstCost = FIRST_BOOST_COST;
        int used = range.getUsedBitFractions();
        for (int band = frame.startBand; band < frame.endBand; band++) {
            int bins = frame.channels * getSize(frame, band);
            int step = Math.min(bins * BIT, Math.max(6 * BIT, bins));
            int boost = 0;
            int cost = firstCost;
            while (((used + (cost * BIT)) < (size - sum)) && (boost < this.limits[band])) {
                boolean more = range.readFlag(cost);
                used = range.getUsedBitFractions();
                if (!more) break;
                boost += step;
                sum += step;
                cost = 1;
            }
            this.boosts[band] = boost;
            if (boost > 0) firstCost = Math.max(firstCost - 1, MIN_BOOST_COST);
        }
        return sum;
    }

    /**
     * Finds the highest quality that fits into the total, and fills the shape bits with it.
     *
     * @return How many bits that needs.
     */
    private int interpolate(@NotNull FrameSettings frame, int total) {
        int low = 0;
        int high = MAX_QUALITY;
        while ((high - low) > 1) {
            int middle = (low + high) >> 1;
            this.fillStatic(frame, middle, this.shapeBits);
            if (this.sum(frame) > total) {
                high = middle;
            } else {
                low = middle;
            }
        }
        this.fillStatic(frame, low, this.lowerBits);
        this.fillStatic(frame, high, this.upperBits);
        int step = 0;
        for (int size = 1 << (INTERPOLATION_BITS - 1); size > 0; size >>= 1) {
            this.fillInterpolated(frame, step + size);
            if (this.sum(frame) <= total) step += size;
        }
        this.fillInterpolated(frame, step);

        int sum = 0;
        boolean enough = false;
        for (int band = frame.endBand - 1; band >= frame.startBand; band--) {
            int bits = this.shapeBits[band];
            enough |= bits >= this.minimums[band];
            if (!enough) bits = (bits >= (frame.channels * BIT)) ? (frame.channels * BIT) : 0;
            bits = Math.min(bits, this.limits[band]);
            this.shapeBits[band] = bits;
            sum += bits;
        }
        return sum;
    }

    private void fillStatic(@NotNull FrameSettings frame, int quality, int @NotNull [] result) {
        for (int band = frame.startBand; band < frame.endBand; band++) {
            int bits = (quality == MAX_QUALITY) ? this.limits[band] : ((frame.channels * getSize(frame, band) * STATIC_ALLOCATION[band][quality]) >> 2);
            if (bits > 0) bits = Math.max(bits + this.trims[band], 0);
            if (quality > 0) bits += this.boosts[band];
            result[band] = bits;
        }
    }

    private void fillInterpolated(@NotNull FrameSettings frame, int step) {
        for (int band = frame.startBand; band < frame.endBand; band++) {
            int lower = this.lowerBits[band];
            this.shapeBits[band] = lower + ((step * Math.max(this.upperBits[band] - lower, 0)) >> INTERPOLATION_BITS);
        }
    }

    /**
     * What the current shape bits would really use. The highest bands without enough bits only keep one bit per channel for the fine energy, but bands below a band with enough bits keep all of theirs.
     */
    private int sum(@NotNull FrameSettings frame) {
        int floor = frame.channels * BIT;
        int sum = 0;
        int band = frame.endBand - 1;
        for (; (band >= frame.startBand) && (this.shapeBits[band] < this.minimums[band]); band--) {
            if (this.shapeBits[band] >= floor) sum += floor;
        }
        for (; band >= frame.startBand; band--) sum += Math.min(this.shapeBits[band], this.limits[band]);
        return sum;
    }

    /**
     * Decides which of the highest bands don't get any shape bits, reads the stereo modes, and gives all bits that are left to the other bands.
     *
     * @param used The sum of all shape bits.
     * @param skipBits What is reserved for the flag that ends the skipping. The same for the other parameters: they are 0 if there is no space for a value.
     */
    private void readStereoAndSkippedBands(@NotNull RangeDecoder range, @NotNull FrameSettings frame, int total, int used, int skipBits, int intensityBits, int dualStereoBits) {
        int channels = frame.channels;
        int start = frame.startBand;
        int[] edges = Bands.EDGES;
        int[] bits = this.shapeBits;
        // Neither the first band nor one with a boost can be skipped
        int lastFixed = start;
        for (int band = start; band < frame.endBand; band++) {
            if (this.boosts[band] > 0) lastFixed = band;
        }
        int coded = frame.endBand;
        while (true) {
            int band = coded - 1;
            if (band <= lastFixed) {
                // There is no flag in this case
                total += skipBits;
                break;
            }
            // What this band would get if it's the last one
            int left = total - used;
            int bins = edges[coded] - edges[start];
            int perBin = left / bins;
            int rest = Math.max(left - (bins * perBin) - (edges[band] - edges[start]), 0);
            int bandBits = bits[band] + (perBin * (edges[coded] - edges[band])) + rest;
            if (bandBits >= Math.max(this.minimums[band], (channels + 1) * BIT)) {
                if (range.readFlag(1)) break;
                used += BIT;
                bandBits -= BIT;
            }
            // Fewer bands also need fewer bits for the intensity band
            int nextIntensityBits = (intensityBits > 0) ? Bands.logarithm(band - start + 1) : 0;
            used += nextIntensityBits - intensityBits - bits[band];
            intensityBits = nextIntensityBits;
            bits[band] = (bandBits >= (channels * BIT)) ? (channels * BIT) : 0;
            used += bits[band];
            coded = band;
        }
        this.codedBands = coded;

        this.intensityBand = (intensityBits > 0) ? (start + range.readUniform(coded + 1 - start)) : 0;
        this.dualStereo = false;
        if (this.intensityBand <= start) {
            total += dualStereoBits;
        } else if (dualStereoBits > 0) {
            this.dualStereo = range.readFlag(1);
        }

        int left = total - used;
        int bins = edges[coded] - edges[start];
        int perBin = left / bins;
        left -= bins * perBin;
        for (int band = start; band < coded; band++) {
            int size = edges[band + 1] - edges[band];
            int extra = Math.min(left, size);
            bits[band] += (perBin * size) + extra;
            left -= extra;
        }
    }

    /**
     * Splits the bits of every band into fine energy and shape.
     */
    private void splitFineBits(@NotNull FrameSettings frame) {
        int channels = frame.channels;
        int balance = 0;
        for (int band = frame.startBand; band < this.codedBands; band++) {
            int bins = getSize(frame, band);
            int bits = this.shapeBits[band] + balance;
            int excess;
            int fine = 0;
            boolean lowPriority = true;
            if (bins > 1) {
                excess = Math.max(bits - this.limits[band], 0);
                bits -= excess;
                // Mid and side have one more degree of freedom, their angle
                int dimensions = (channels * bins) + (((channels == 2) && (bins > 2) && !this.dualStereo && (band < this.intensityBand)) ? 1 : 0);
                int logarithms = dimensions * (Bands.logarithm(bins >> frame.sizeShift) + (frame.sizeShift * BIT));
                int offset = (logarithms >> 1) - (dimensions * FINE_OFFSET);
                if (bins == 2) offset += (dimensions * BIT) >> 2;
                // The second and the third bit need a bit more
                if ((bits + offset) < (dimensions * 2 * BIT)) {
                    offset += logarithms >> 2;
                } else if ((bits + offset) < (dimensions * 3 * BIT)) {
                    offset += logarithms >> 3;
                }
                fine = Math.max(bits + offset + (dimensions * (BIT / 2)), 0) / (dimensions * BIT);
                fine = Math.min(Math.min(fine, bits / (channels * BIT)), MAX_FINE_BITS);
                lowPriority = (fine * dimensions * BIT) >= (bits + offset);
                bits -= fine * channels * BIT;
            } else {
                // Everything except for the sign goes to the energy
                excess = Math.max(bits - (channels * BIT), 0);
                bits -= excess;
            }
            if (excess > 0) {
                int extra = Math.min(excess / (channels * BIT), MAX_FINE_BITS - fine);
                int extraBits = extra * channels * BIT;
                fine += extra;
                lowPriority = extraBits >= (excess - balance);
                excess -= extraBits;
            }
            this.shapeBits[band] = bits;
            this.fineBits[band] = fine;
            this.lowPriority[band] = lowPriority;
            balance = excess;
        }
        this.balance = balance;
        for (int band = this.codedBands; band < frame.endBand; band++) {
            this.fineBits[band] = this.shapeBits[band] / (channels * BIT);
            this.lowPriority[band] = this.fineBits[band] < 1;
            this.shapeBits[band] = 0;
        }
    }

}
