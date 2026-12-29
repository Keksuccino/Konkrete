package de.keksuccino.persephone.media.video.opus.celt;

import de.keksuccino.persephone.media.video.opus.RangeDecoder;
import org.jetbrains.annotations.NotNull;

/**
 * Decodes the shape of single bands (RFC 6716, section 4.3.4), which are vectors with the length 1.<br><br>
 *
 * Bands without enough bits get their shape from a lower band of the same frame (folding), or from noise. A band can consist of several blocks, and all methods work with bit masks of them: the "fill"
 * masks tell which blocks have something to fold, and the results tell which blocks have any sound.
 */
final class BandDecoder {

    /** Start of the source for folding if there is none. */
    static final int NO_FOLDING = -1;
    private static final int BIT = Bands.BIT_FRACTIONS;
    /** A part of a band gives the bits that it didn't need to the other part, except for this many of them (in eighths of a bit). */
    private static final int MIN_REBALANCED = 3 * BIT;
    /** A band only gets split if it has more bits than the largest codebook needs plus this (in eighths of a bit). */
    private static final int MIN_SPLIT_EXCESS = 11;
    /** Gets added to folded bins with a random sign. */
    private static final float[] FOLDING_NOISE = {-1.0F / 256.0F, 1.0F / 256.0F};

    private final boolean mayInvert;
    private final PulseCodebook codebook = new PulseCodebook();
    /** One for every level of splits, because the values of the higher levels are still necessary after the lower ones. */
    private final BandSplit[] splits = new BandSplit[Bands.MAX_SIZE_SHIFT + 2];
    private final BandSplit stereoSplit = new BandSplit();
    private final float[] foldingCopy = new float[PulseCodebook.MAX_LENGTH];
    private final float[] work = new float[PulseCodebook.MAX_LENGTH];

    private RangeDecoder range;
    private int spread;
    private int sizeShift;
    private int blocks;
    private int seed;
    /** What is left in the frame, in eighths of a bit. */
    private int freeBits;
    private int bandLogarithm;
    private int tfChange;

    /**
     * @param mayInvert The side channel can be negated in bands that only have one shape for both channels. Section 10 of RFC 8251 recommends to ignore that for mono output, because the channels would
     *                  cancel each other out.
     */
    BandDecoder(boolean mayInvert) {
        this.mayInvert = mayInvert;
        for (int i = 0; i < this.splits.length; i++) this.splits[i] = new BandSplit();
    }

    /**
     * @param seed For the noise.
     */
    void startFrame(@NotNull RangeDecoder range, @NotNull FrameSettings frame, int seed) {
        this.range = range;
        this.spread = frame.spread;
        this.sizeShift = frame.sizeShift;
        this.blocks = frame.getBlocks();
        this.seed = seed;
    }

    /**
     * @param freeBits Everything that is left in the frame, in eighths of a bit.
     */
    void startBand(@NotNull FrameSettings frame, int band, int freeBits) {
        this.freeBits = freeBits;
        this.bandLogarithm = Bands.logarithm(Bands.EDGES[band + 1] - Bands.EDGES[band]);
        this.tfChange = frame.tfChanges[band];
    }

    /**
     * The state of the noise generator.
     */
    int getSeed() {
        return this.seed;
    }

    /**
     * Decodes a band of one channel, or of the mid or side channel.
     *
     * @param bits Available bits in eighths.
     * @param folding Lower bands, scaled like the ones that this method writes to it.
     * @param foldingStart Where the source is, or {@link #NO_FOLDING}.
     * @param foldingTarget Gets the finished band for other bands, scaled so that the average of its squares is 1. {@link #NO_FOLDING} if it isn't necessary.
     * @param gain Length of the vector.
     */
    int decode(float @NotNull [] output, int start, int size, int bits, float @NotNull [] folding, int foldingStart, int foldingTarget, float gain, int fill) {
        if (size == 1) return this.decodeSign(output, start, folding, foldingTarget);
        int blocks = this.blocks;
        boolean sorted = blocks == 1;
        int joins = Math.max(this.tfChange, 0);
        int splits = Math.min(Math.max(-this.tfChange, 0), Integer.numberOfTrailingZeros(size / blocks));
        int mask;
        if ((blocks == 1) && (splits == 0)) {
            mask = this.decodePart(output, start, size, bits, 1, folding, foldingStart, this.sizeShift, gain, fill);
        } else {
            float[] source = folding;
            int sourceStart = foldingStart;
            if (foldingStart != NO_FOLDING) {
                // The source has to get the same resolution
                source = this.foldingCopy;
                sourceStart = 0;
                System.arraycopy(folding, foldingStart, source, 0, size);
                for (int i = 0; i < joins; i++) BlockTransform.transform(source, 0, size, 1 << i);
            }
            for (int i = 0; i < joins; i++) fill = BlockTransform.joinMask(fill);
            blocks >>= joins;
            for (int i = 0; i < splits; i++) {
                if (foldingStart != NO_FOLDING) BlockTransform.transform(source, 0, size, blocks);
                fill |= fill << blocks;
                blocks <<= 1;
            }
            // Joined blocks are still interleaved like before
            int interleaved = blocks << joins;
            boolean separate = blocks > 1;
            if (separate && (foldingStart != NO_FOLDING)) BlockTransform.separate(source, 0, size, interleaved, sorted, this.work);
            mask = this.decodePart(output, start, size, bits, blocks, source, sourceStart, this.sizeShift, gain, fill);
            if (separate) BlockTransform.interleave(output, start, size, interleaved, sorted, this.work);
            for (int i = 0; i < splits; i++) {
                blocks >>= 1;
                mask |= mask >> blocks;
                BlockTransform.transform(output, start, size, blocks);
            }
            for (int i = 0; i < joins; i++) {
                mask = BlockTransform.splitMask(mask);
                BlockTransform.transform(output, start, size, 1 << i);
            }
            mask &= (1 << (blocks << joins)) - 1;
        }
        if (foldingTarget != NO_FOLDING) {
            float scale = (float) Math.sqrt(size);
            for (int i = 0; i < size; i++) folding[foldingTarget + i] = scale * output[start + i];
        }
        return mask;
    }

    /**
     * A band with a single bin only has a sign.
     */
    private int decodeSign(float @NotNull [] output, int start, float @NotNull [] folding, int foldingTarget) {
        boolean negative = false;
        if (this.freeBits >= BIT) {
            negative = this.range.readRawBits(1) != 0;
            this.freeBits -= BIT;
        }
        output[start] = negative ? -1.0F : 1.0F;
        if (foldingTarget != NO_FOLDING) folding[foldingTarget] = output[start];
        return 1;
    }

    /**
     * Decodes a band of two channels that are stored as mid and side. The parameters are the same as for one channel, and only the mid channel gets folded.
     *
     * @param intensity The band only has one shape for both channels.
     */
    int decodeStereo(float @NotNull [] left, float @NotNull [] right, int start, int size, int bits, boolean intensity, float @NotNull [] folding, int foldingStart, int foldingTarget, int fill) {
        if (size == 1) {
            this.decodeSign(left, start, folding, foldingTarget);
            return this.decodeSign(right, start, folding, NO_FOLDING);
        }
        BandSplit split = this.stereoSplit;
        split.read(this.range, size, bits, this.freeBits, false, true, intensity, this.bandLogarithm + (this.sizeShift * BIT));
        bits -= split.cost;
        this.freeBits -= split.cost;
        if (size == 2) return this.decodeStereoPair(left, right, start, bits, folding, foldingStart, foldingTarget, fill);
        int blocks = this.blocks;
        int midFill = (split.angle == BandSplit.RIGHT_ANGLE) ? 0 : (fill & ((1 << blocks) - 1));
        int midBits = Math.max(Math.min(bits, (bits - split.bitDifference) / 2), 0);
        int sideBits = bits - midBits;
        int before = this.freeBits;
        int mask;
        // The mid channel keeps the length 1 until the end, because it's also the source for folding
        if (midBits >= sideBits) {
            mask = this.decode(left, start, size, midBits, folding, foldingStart, foldingTarget, 1.0F, midFill);
            int unused = midBits - (before - this.freeBits);
            if ((unused > MIN_REBALANCED) && (split.angle != 0)) sideBits += unused - MIN_REBALANCED;
            mask |= this.decode(right, start, size, sideBits, folding, NO_FOLDING, NO_FOLDING, split.secondGain, 0);
        } else {
            mask = this.decode(right, start, size, sideBits, folding, NO_FOLDING, NO_FOLDING, split.secondGain, 0);
            int unused = sideBits - (before - this.freeBits);
            if ((unused > MIN_REBALANCED) && (split.angle != BandSplit.RIGHT_ANGLE)) midBits += unused - MIN_REBALANCED;
            mask |= this.decode(left, start, size, midBits, folding, foldingStart, foldingTarget, 1.0F, midFill);
        }
        UnitVectors.joinStereo(left, right, start, size, split.firstGain);
        if (split.inverted && this.mayInvert) {
            for (int i = start; i < (start + size); i++) right[i] = -right[i];
        }
        return mask;
    }

    /**
     * With two bins, the side channel is orthogonal to the mid channel, so only its sign has to be stored.
     */
    private int decodeStereoPair(float @NotNull [] left, float @NotNull [] right, int start, int bits, float @NotNull [] folding, int foldingStart, int foldingTarget, int fill) {
        BandSplit split = this.stereoSplit;
        boolean hasBoth = (split.angle != 0) && (split.angle != BandSplit.RIGHT_ANGLE);
        // The louder channel is the one that gets stored completely
        boolean sideFirst = split.angle > (BandSplit.RIGHT_ANGLE / 2);
        float[] first = sideFirst ? right : left;
        float[] second = sideFirst ? left : right;
        float sign = 1.0F;
        if (hasBoth) {
            bits -= BIT;
            this.freeBits -= BIT;
            if (this.range.readRawBits(1) != 0) sign = -1.0F;
        }
        int mask = this.decode(first, start, 2, bits, folding, foldingStart, foldingTarget, 1.0F, fill);
        second[start] = -sign * first[start + 1];
        second[start + 1] = sign * first[start];
        for (int i = start; i < (start + 2); i++) {
            float mid = split.firstGain * left[i];
            float side = split.secondGain * right[i];
            left[i] = mid - side;
            right[i] = mid + side;
        }
        if (split.inverted && this.mayInvert) {
            right[start] = -right[start];
            right[start + 1] = -right[start + 1];
        }
        return mask;
    }

    /**
     * Decodes a vector, or splits it into two halves if it has more bits than a single codebook can use.
     *
     * @param blocks The vector consists of this many blocks behind each other.
     * @param level Counts down with every split. The last level is -1.
     */
    private int decodePart(float @NotNull [] output, int start, int size, int bits, int blocks, float @NotNull [] folding, int foldingStart, int level, float gain, int fill) {
        if ((level < 0) || (size <= 2) || (bits <= (PulseCodebook.getMaxCost(size) + MIN_SPLIT_EXCESS))) return this.decodeVector(output, start, size, bits, blocks, folding, foldingStart, gain, fill);
        size >>= 1;
        level--;
        int partBlocks = (blocks + 1) >> 1;
        // Both halves of a single block can use the same source
        if (blocks == 1) fill = (fill & 1) | (fill << 1);
        BandSplit split = this.splits[level + 1];
        split.read(this.range, size, bits, this.freeBits, blocks > 1, false, false, this.bandLogarithm + (level * BIT));
        bits -= split.cost;
        this.freeBits -= split.cost;
        int angle = split.angle;
        int partMask = (1 << partBlocks) - 1;
        if (angle == 0) {
            fill &= partMask;
        } else if (angle == BandSplit.RIGHT_ANGLE) {
            fill &= partMask << partBlocks;
        }
        int bitDifference = split.bitDifference;
        if ((blocks > 1) && (angle != 0) && (angle != BandSplit.RIGHT_ANGLE)) {
            // The halves are different points in time, and loud sounds mask quiet ones after them and shortly before them
            if (angle > (BandSplit.RIGHT_ANGLE / 2)) {
                bitDifference -= bitDifference >> (4 - level);
            } else {
                bitDifference = Math.min(bitDifference + ((size * BIT) >> (5 - level)), 0);
            }
        }
        int firstBits = Math.max(Math.min(bits, (bits - bitDifference) / 2), 0);
        int secondBits = bits - firstBits;
        int secondFolding = (foldingStart == NO_FOLDING) ? NO_FOLDING : (foldingStart + size);
        float firstGain = gain * split.firstGain;
        float secondGain = gain * split.secondGain;
        int maskShift = blocks >> 1;
        int before = this.freeBits;
        int mask;
        if (firstBits >= secondBits) {
            mask = this.decodePart(output, start, size, firstBits, partBlocks, folding, foldingStart, level, firstGain, fill);
            int unused = firstBits - (before - this.freeBits);
            if ((unused > MIN_REBALANCED) && (angle != 0)) secondBits += unused - MIN_REBALANCED;
            mask |= this.decodePart(output, start + size, size, secondBits, partBlocks, folding, secondFolding, level, secondGain, fill >> partBlocks) << maskShift;
        } else {
            mask = this.decodePart(output, start + size, size, secondBits, partBlocks, folding, secondFolding, level, secondGain, fill >> partBlocks) << maskShift;
            int unused = secondBits - (before - this.freeBits);
            if ((unused > MIN_REBALANCED) && (angle != BandSplit.RIGHT_ANGLE)) firstBits += unused - MIN_REBALANCED;
            mask |= this.decodePart(output, start, size, firstBits, partBlocks, folding, foldingStart, level, firstGain, fill);
        }
        return mask;
    }

    private int decodeVector(float @NotNull [] output, int start, int size, int bits, int blocks, float @NotNull [] folding, int foldingStart, float gain, int fill) {
        int choice = PulseCodebook.getChoice(size, bits);
        // The frame can end before the bits that the allocation planned
        while ((choice > 0) && (PulseCodebook.getCost(size, choice) > this.freeBits)) choice--;
        if (choice > 0) {
            this.freeBits -= PulseCodebook.getCost(size, choice);
            int pulses = PulseCodebook.getPulses(choice);
            this.codebook.read(this.range, size, pulses);
            int mask = this.codebook.write(output, start, size, gain, blocks);
            Spreading.apply(output, start, size, blocks, pulses, this.spread);
            return mask;
        }
        int allBlocks = (1 << blocks) - 1;
        fill &= allBlocks;
        if (fill == 0) return 0;
        if (foldingStart == NO_FOLDING) {
            this.seed = UnitVectors.fillWithNoise(output, start, size, gain, this.seed);
            return allBlocks;
        }
        int seed = this.seed;
        for (int i = 0; i < size; i++) {
            seed = UnitVectors.nextRandom(seed);
            output[start + i] = folding[foldingStart + i] + FOLDING_NOISE[(seed >>> 15) & 1];
        }
        this.seed = seed;
        UnitVectors.normalize(output, start, size, gain);
        return fill;
    }

}
