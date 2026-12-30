package de.keksuccino.persephone.media.video.av1.entropy;

import de.keksuccino.persephone.media.util.ByteAccess;
import de.keksuccino.persephone.media.video.av1.Av1Constants;
import de.keksuccino.persephone.media.video.av1.Av1Tables;
import de.keksuccino.persephone.media.video.av1.parse.BlockCommands;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Arrays;

/**
 * Reads the coefficients of transform blocks, the numbers that the difference between the prediction and the real pixels is stored as, and multiplies them with the quantizer
 * (dequantizes them). That's the second part of the coeffs syntax in section 5.11.39 of the AV1 specification. One object per thread.<br><br>
 *
 * {@link #startTile} has to get called before every tile. Then three calls follow for every transform block that isn't all 0: {@link #readEndOfBlock}, {@link #read} and
 * {@link #getCount()}.<br>
 * The absolute value of a coefficient before it gets multiplied is called its level.<br><br>
 *
 * Most of the time of the whole parser goes into the loops here, so they work on local copies of the state of the {@link RangeDecoder}. They must not call any method that the
 * JIT compiler doesn't inline, not even in rare cases: a call inside of a loop makes it keep all these variables in memory instead of registers, which costs up to 25%.<br>
 * <b>That's why {@link #readLevels2D} and {@link #readSigns} contain copies of its code.</b> Every change to the arithmetic or the fields of the decoder has to be made here
 * too.
 */
public final class CoefficientReader {

    /**
     * The CDFs for the position of the last coefficient (eob_pt_16 to eob_pt_1024), one table for every number of coefficients that a transform block can have. Every table
     * has the contexts [plane type][transform class], except for the last two, which only have the plane type.
     */
    private static final int[] EOB_CDFS = {
            Cdfs.EOB_PT_16, Cdfs.EOB_PT_32, Cdfs.EOB_PT_64, Cdfs.EOB_PT_128, Cdfs.EOB_PT_256, Cdfs.EOB_PT_512, Cdfs.EOB_PT_1024
    };
    private static final int[] EOB_CDF_SIZES = {
            Cdfs.EOB_PT_16_SIZE, Cdfs.EOB_PT_32_SIZE, Cdfs.EOB_PT_64_SIZE, Cdfs.EOB_PT_128_SIZE, Cdfs.EOB_PT_256_SIZE, Cdfs.EOB_PT_512_SIZE, Cdfs.EOB_PT_1024_SIZE
    };
    /** The highest level that coeff_base and coeff_br can have. Coefficients with this level are followed by a Golomb code. */
    private static final int MAX_LEVEL = 15;
    /** Golomb codes have to end after 20 length bits. Broken videos could have an endless one. */
    private static final int MAX_GOLOMB_ZEROS = 19;
    private static final int STRIDE = ScanTables.STRIDE;
    /** Position of the level in {@link #levels}. */
    private static final int LEVEL_SHIFT = 8;
    /** Min( ( mag + 1 ) >> 1, 4 ) for every sum of 5 neighbors: 4 bits per result, mag is the index. */
    private static final long BASE_CONTEXTS = 0x4444444443322110L;

    // Reading several signs at once, see readSigns
    /** The lowest 8 bits of SymbolRange in {@link RangeDecoder#range}, and the value that they have as soon as the range doesn't change anymore. */
    private static final long LOW_BYTE = 0xFFL << RangeDecoder.VALUE_SHIFT;
    private static final long STABLE_LOW_BYTE = 8L << RangeDecoder.VALUE_SHIFT;
    /** The position of the divisor in a stable range. SymbolRange is 8 times the divisor. */
    private static final int DIVISOR_SHIFT = RangeDecoder.VALUE_SHIFT + 3;
    /** {@link RangeDecoder#window} always has at least this many bits of the data below SymbolValue, because no symbol needs more than that. */
    private static final int MAX_SIGNS = 15;
    /** 1 / divisor as a fixed-point number with {@link #RECIPROCAL_SHIFT} bits after the point, rounded up. The index is {@code divisor >> 5}, see {@link #divide}. */
    private static final long[] RECIPROCALS = new long[256];
    private static final int RECIPROCAL_SHIFT = 44;

    static {
        for (int i = 128; i < RECIPROCALS.length; i++) {
            RECIPROCALS[i] = ((1L << RECIPROCAL_SHIFT) / ((i * 32) + 1)) + 1L;
        }
    }

    /**
     * The levels of the coefficients that were already read, in the order of {@link ScanTables}: min(level, 3) &lt;&lt; 2 | level &lt;&lt; 8. So one sum of neighbors has the sums
     * for the contexts of coeff_base (lowest 8 bits, 5 neighbors) and coeff_br (the bits above them, 3 neighbors). Always all 0 between two transform blocks.
     */
    private final char[] levels = new char[STRIDE * 36];
    /**
     * Scan table entries of all coefficients that aren't 0, in reading order, so the last coefficient of the block comes first. The very first coefficient of the block (DC)
     * never has an entry, because {@link #read} handles it separately.
     */
    private final int[] entries = new int[1024];
    /** The number of coefficients that the last {@link #read} call wrote. */
    private int count;
    /** The highest value of a coefficient, the lowest one is {@code -maxValue - 1}. They have 8 more bits than the pixels, so with 8-bit video they fit into a short. */
    private int maxValue;

    /**
     * How many coefficients the last {@link #read} call wrote. That can be less than the result of {@link #readEndOfBlock}, because coefficients that are 0 get left out.
     */
    public int getCount() {
        return this.count;
    }

    /**
     * Prepares the reader for a tile. It also throws away what an exception in the middle of a transform block could have left behind, otherwise the next blocks would use wrong contexts.
     *
     * @param bitDepth Bits per pixel, 8, 10 or 12.
     */
    public void startTile(int bitDepth) {
        this.maxValue = (1 << (bitDepth + 7)) - 1;
        Arrays.fill(this.levels, (char) 0);
    }

    /**
     * Reads how many coefficients the transform block has, counted up to the last one that isn't 0 (eob of the specification). {@link #read} has to follow right after it.
     *
     * @param planeType 0 for luma, 1 for chroma.
     * @param sizeContext Context for the transform size, 0 for 4x4 to 4 for 64x64 (txSzCtx of the specification). If the sides have different lengths, it's the average of the
     *     squares with these sides, rounded up.
     * @return 1 to 1024.
     */
    public int readEndOfBlock(@NotNull RangeDecoder decoder, int planeType, int txSize, int sizeContext, int txType) {
        int multiSize = Math.min(Av1Tables.TX_WIDTH_LOG2[txSize], 5) + Math.min(Av1Tables.TX_HEIGHT_LOG2[txSize], 5) - 4;
        int context = (multiSize >= 5) ? planeType : ((planeType * 2) + ((txType < Av1Constants.V_DCT) ? 0 : 1));
        int eobPt = decoder.symbol(EOB_CDFS[multiSize] + (context * EOB_CDF_SIZES[multiSize]), 5 + multiSize) + 1;
        if (eobPt < 3) return eobPt;
        int bits = eobPt - 2;
        int endOfBlock = (1 << bits) + 1;
        if (decoder.bool(Cdfs.EOB_EXTRA + ((((((sizeContext * 2) + planeType) * 9) + eobPt - 3)) * Cdfs.EOB_EXTRA_SIZE))) endOfBlock += 1 << (bits - 1);
        return endOfBlock + decoder.literal(bits - 1);
    }

    /**
     * Reads all coefficients of a transform block and writes the ones that aren't 0 in the format of {@link BlockCommands}. The
     * position is {@code row * min(width, 32) + column}.
     *
     * @param planeType 0 for luma, 1 for chroma.
     * @param sizeContext Context for the transform size, the same as for {@link #readEndOfBlock}.
     * @param endOfBlock What that method returned.
     * @param dcSignContext Context for the sign of the first coefficient (dc_sign): 0 if the transform blocks above and on the left have as many positive as negative first
     *     coefficients, 1 if there are more negative ones, 2 if there are more positive ones.
     * @param dcQuantizer The factor for the first coefficient (DC).
     * @param acQuantizer The factor for all other coefficients (AC).
     * @param matrices Quantizer matrices, or NULL if the block doesn't use one.
     * @param matrix Index of the first value of the matrix.
     * @param output Needs room for {@code endOfBlock} coefficients. {@link #getCount()} tells how many it got.
     * @param index Where the first coefficient gets written in {@code output}.
     * @return What later transform blocks need to calculate their contexts: the lowest 6 bits are the sum of all levels, at most 63 (culLevel). The 2 bits above them are the
     *     sign of the first coefficient: 0 if it's 0, 1 if it's negative, 2 if it's positive (dcCategory).
     */
    public int read(@NotNull RangeDecoder decoder, int planeType, int txSize, int sizeContext, int txType, int endOfBlock, int dcSignContext, int dcQuantizer, int acQuantizer, byte @Nullable [] matrices, int matrix, int @NotNull [] output, int index) {
        boolean is2D = txType < Av1Constants.V_DCT;
        int[] scan = ScanTables.get(txSize, is2D ? ScanTables.CLASS_2D : ((txType & 1) == 0) ? ScanTables.CLASS_VERTICAL : ScanTables.CLASS_HORIZONTAL);
        int tableContext = (sizeContext * 2) + planeType;
        int baseCdfs = Cdfs.COEFF_BASE + (tableContext * 42 * Cdfs.COEFF_BASE_SIZE);
        int rangeCdfs = Cdfs.COEFF_BR + (((Math.min(sizeContext, 3) * 2) + planeType) * 21 * Cdfs.COEFF_BR_SIZE);
        int last = endOfBlock - 1;
        int entry = scan[last];
        int lastContext = (last == 0) ? 0 : (last <= (scan.length >> 3)) ? 1 : (last <= (scan.length >> 2)) ? 2 : 3;
        int level = decoder.symbol(Cdfs.COEFF_BASE_EOB + (((tableContext * 4) + lastContext) * Cdfs.COEFF_BASE_EOB_SIZE), 3) + 1;
        if (level == 3) level = readRange(decoder, rangeCdfs + rangeOffset(entry));
        int dcLevel = level;
        int count = 0;
        if (last > 0) {
            this.levels[entry & ScanTables.LEVEL_INDEX_MASK] = encodeLevel(level);
            this.entries[0] = entry;
            count = 1;
            if (last > 1) count = (is2D && decoder.adapt) ? this.readLevels2D(decoder, scan, last - 1, baseCdfs, rangeCdfs) : this.readLevels(decoder, scan, last - 1, is2D, baseCdfs, rangeCdfs);
            dcLevel = this.readDcLevel(decoder, scan[0], is2D, baseCdfs, rangeCdfs);
        }
        // dqDenom: 2 above 256 pixels, 4 above 1024 pixels
        int sizeLog2 = Av1Tables.TX_WIDTH_LOG2[txSize] + Av1Tables.TX_HEIGHT_LOG2[txSize];
        int shift = (sizeLog2 > 10) ? 2 : (sizeLog2 > 8) ? 1 : 0;
        int levelSum = 0;
        int dcCategory = 0;
        this.count = count;
        if (dcLevel != 0) {
            boolean negative = decoder.bool(Cdfs.DC_SIGN + (((planeType * 3) + dcSignContext) * Cdfs.DC_SIGN_SIZE));
            dcCategory = negative ? 1 : 2;
            if (dcLevel == MAX_LEVEL) dcLevel = readGolomb(decoder);
            levelSum = dcLevel;
            if (matrices != null) dcQuantizer = weight(dcQuantizer, matrices[matrix]);
            output[index++] = dequantize(0, dcLevel, negative ? -1 : 0, dcQuantizer, shift, this.maxValue);
            this.count++;
        }
        if (count > 0) levelSum += this.readSigns(decoder, count, shift, acQuantizer, matrices, matrix, output, index);
        return Math.min(levelSum, 63) | (dcCategory << 6);
    }

    private int readDcLevel(RangeDecoder decoder, int entry, boolean is2D, int baseCdfs, int rangeCdfs) {
        char[] levels = this.levels;
        int sum = levels[1] + levels[STRIDE] + levels[is2D ? (STRIDE + 1) : (2 * STRIDE)];
        int context = 0;
        if (!is2D) context = baseContext(entry, sum + levels[3 * STRIDE] + levels[4 * STRIDE]);
        int level = decoder.symbol(baseCdfs + context, 4);
        return (level == 3) ? readRange(decoder, rangeCdfs + rangeContext(entry, sum)) : level;
    }

    /**
     * Reads the rest of a level that is at least 3 (coeff_br).
     *
     * @return The level, 3 to 15. With 15, a Golomb code follows later.
     */
    private static int readRange(RangeDecoder decoder, int cdf) {
        int level = 3;
        int range;
        do {
            range = decoder.symbol(cdf, 4);
            level += range;
        } while ((range == 3) && (level < MAX_LEVEL));
        return level;
    }

    /**
     * Reads the rest of a level that is at least 15 (golomb_length_bit and golomb_data_bit).
     *
     * @return The level.
     */
    private static int readGolomb(RangeDecoder decoder) {
        int zeros = 0;
        while ((decoder.bit() == 0) && (zeros < MAX_GOLOMB_ZEROS)) {
            zeros++;
        }
        return ((1 << zeros) + decoder.literal(zeros) + MAX_LEVEL - 1) & 0xFFFFF;
    }

    private static char encodeLevel(int level) {
        return (char) ((Math.min(level, 3) << 2) | (level << LEVEL_SHIFT));
    }

    private static int rangeOffset(int entry) {
        return (entry >> ScanTables.RANGE_OFFSET_SHIFT) & ScanTables.RANGE_OFFSET_MASK;
    }

    /**
     * The context for {@link #readRange}.
     *
     * @param sum The sum of 3 neighbors in {@link #levels}.
     */
    private static int rangeContext(int entry, int sum) {
        return rangeOffset(entry) + Math.min(((sum >> LEVEL_SHIFT) + 1) >> 1, 6);
    }

    /**
     * The context for the first part of a level, 0 to 3 (coeff_base).
     *
     * @param sum The sum of 5 neighbors in {@link #levels}.
     */
    private static int baseContext(int entry, int sum) {
        // Shifts of longs only use the lowest 6 bits of the distance, which are mag * 4
        return (entry >>> ScanTables.BASE_OFFSET_SHIFT) + ((int) (BASE_CONTEXTS >>> sum) & 7);
    }

    /**
     * The sum of the 5 neighbors for the context of coeff_base in the class TX_CLASS_2D.
     */
    private static int sumOfNeighbors2D(char[] levels, int entry) {
        int index = entry & ScanTables.LEVEL_INDEX_MASK;
        return levels[index + 1] + levels[index + 2] + levels[index + STRIDE] + levels[index + STRIDE + 1] + levels[index + (2 * STRIDE)];
    }

    /**
     * Reads the levels of the coefficients {@code first} to 1 (coeff_base and coeff_br) for the class TX_CLASS_2D, and adapts the CDFs.<br>
     * For speed, it contains the code of {@link RangeDecoder#shortSymbol} and {@link RangeDecoder#renormalize} twice. If anything changes there, it has to change here too.<br><br>
     *
     * <b>The order of the steps looks strange, but it's important for the speed:</b> every round calculates the context of the next coefficient before it looks at the level of its own one. Nobody can
     * predict if a level is 0, so the processor often continues with the wrong side of that branch. When it notices that, it throws away everything behind the branch, also what doesn't depend on it.
     * The context needs 5 loads. Behind the branch, the next symbol would have to wait for them after every wrong guess. In front of it, they are done already. That saves 5 to 13% of the time of the
     * whole parser, although it takes more instructions.<br>
     * The only level that isn't known at that point is the one of the current coefficient. The context gets calculated as if it was 0, like most of them, and corrected if it isn't. That's rare,
     * because the next coefficient needs {@link ScanTables#AFTER_NEIGHBOR} for it.
     *
     * @return The number of coefficients that aren't 0, including the last coefficient of the block. Their entries are in {@link #entries}.
     */
    private int readLevels2D(RangeDecoder decoder, int[] scan, int first, int baseCdfs, int rangeCdfs) {
        char[] levels = this.levels;
        int[] entries = this.entries;
        long[] cdfs = decoder.cdfs;
        byte[] data = decoder.data;
        int end = decoder.end;
        int position = decoder.position;
        long range = decoder.range;
        long window = decoder.window;
        int count = 1;
        int nextEntry = scan[first];
        // The mask changes nothing, but without it the JIT compiler calculates the index twice, as int and as long
        int nextCdf = (baseCdfs + baseContext(nextEntry, sumOfNeighbors2D(levels, nextEntry))) & Cdfs.INDEX_MASK;
        for (int c = first; c > 0; c--) {
            int entry = nextEntry;
            int cdf = nextCdf;
            // Has to stay in front of the first branch. In the last round it's the first coefficient of the block (DC), which has another context, so nobody uses it.
            nextEntry = scan[c - 1];
            int nextSum = sumOfNeighbors2D(levels, nextEntry);
            nextCdf = (baseCdfs + baseContext(nextEntry, nextSum)) & Cdfs.INDEX_MASK;
            long values = cdfs[cdf];
            int rate = (int) (values >>> 61);
            long products = RangeDecoder.multiply(values, range, RangeDecoder.MINIMUMS_4);
            long cur = (products << RangeDecoder.CUR_0_SHIFT) & RangeDecoder.VALUE_MASK;
            if (rate != RangeDecoder.LAST_RATE) values += RangeDecoder.COUNT;
            if (window >= cur) {
                // More than half of all coefficients are 0
                cdfs[cdf] = RangeDecoder.adaptDown(values, rate);
                window -= cur;
                range -= cur;
                int shift = Long.numberOfLeadingZeros(range) - 1;
                window <<= shift;
                range <<= shift;
                if ((int) window == 0) {
                    int marker = Long.numberOfTrailingZeros(window);
                    window = (window & (window - 1L)) | ((((long) ~(int) ByteAccess.BIG_ENDIAN_INTS.get(data, position) << 32) | RangeDecoder.MARKER) >>> (63 - marker));
                    position = Math.min(position + 4, end);
                }
                continue;
            }
            int level;
            long next = (products << RangeDecoder.CUR_1_SHIFT) & RangeDecoder.VALUE_MASK;
            if (window >= next) {
                cdfs[cdf] = RangeDecoder.adapt(values, 0x7FFFL, rate);
                window -= next;
                range = cur - next;
                level = 1;
            } else {
                cur = (products << RangeDecoder.CUR_2_SHIFT) & RangeDecoder.VALUE_MASK;
                if (window >= cur) {
                    cdfs[cdf] = RangeDecoder.adapt(values, 0x7FFFL | (0x7FFFL << 19), rate);
                    window -= cur;
                    range = next - cur;
                    level = 2;
                } else {
                    cdfs[cdf] = RangeDecoder.adapt(values, RangeDecoder.VALUES, rate);
                    range = cur;
                    level = 3;
                }
            }
            int shift = Long.numberOfLeadingZeros(range) - 1;
            window <<= shift;
            range <<= shift;
            if ((int) window == 0) {
                int marker = Long.numberOfTrailingZeros(window);
                window = (window & (window - 1L)) | ((((long) ~(int) ByteAccess.BIG_ENDIAN_INTS.get(data, position) << 32) | RangeDecoder.MARKER) >>> (63 - marker));
                position = Math.min(position + 4, end);
            }
            int index = entry & ScanTables.LEVEL_INDEX_MASK;
            if (level == 3) {
                int sum = levels[index + 1] + levels[index + STRIDE] + levels[index + STRIDE + 1];
                cdf = (rangeCdfs + rangeContext(entry, sum)) & Cdfs.INDEX_MASK;
                int symbol;
                do {
                    values = cdfs[cdf];
                    rate = (int) (values >>> 61);
                    products = RangeDecoder.multiply(values, range, RangeDecoder.MINIMUMS_4);
                    cur = (products << RangeDecoder.CUR_0_SHIFT) & RangeDecoder.VALUE_MASK;
                    if (rate != RangeDecoder.LAST_RATE) values += RangeDecoder.COUNT;
                    if (window >= cur) {
                        cdfs[cdf] = RangeDecoder.adaptDown(values, rate);
                        window -= cur;
                        range -= cur;
                        symbol = 0;
                    } else {
                        next = (products << RangeDecoder.CUR_1_SHIFT) & RangeDecoder.VALUE_MASK;
                        if (window >= next) {
                            cdfs[cdf] = RangeDecoder.adapt(values, 0x7FFFL, rate);
                            window -= next;
                            range = cur - next;
                            symbol = 1;
                        } else {
                            cur = (products << RangeDecoder.CUR_2_SHIFT) & RangeDecoder.VALUE_MASK;
                            if (window >= cur) {
                                cdfs[cdf] = RangeDecoder.adapt(values, 0x7FFFL | (0x7FFFL << 19), rate);
                                window -= cur;
                                range = next - cur;
                                symbol = 2;
                            } else {
                                cdfs[cdf] = RangeDecoder.adapt(values, RangeDecoder.VALUES, rate);
                                range = cur;
                                symbol = 3;
                            }
                        }
                    }
                    shift = Long.numberOfLeadingZeros(range) - 1;
                    window <<= shift;
                    range <<= shift;
                    if ((int) window == 0) {
                        int marker = Long.numberOfTrailingZeros(window);
                        window = (window & (window - 1L)) | ((((long) ~(int) ByteAccess.BIG_ENDIAN_INTS.get(data, position) << 32) | RangeDecoder.MARKER) >>> (63 - marker));
                        position = Math.min(position + 4, end);
                    }
                    level += symbol;
                } while ((symbol == 3) && (level < MAX_LEVEL));
            }
            char encodedLevel = encodeLevel(level);
            levels[index] = encodedLevel;
            entries[count++] = entry;
            if ((nextEntry & ScanTables.AFTER_NEIGHBOR) != 0) nextCdf = (baseCdfs + baseContext(nextEntry, nextSum + encodedLevel)) & Cdfs.INDEX_MASK;
        }
        decoder.position = position;
        decoder.range = range;
        decoder.window = window;
        return count;
    }

    /**
     * Does the same as {@link #readLevels2D}, but for all transform classes, and also if the CDFs must not change. It's slower, but rarely needed.
     */
    private int readLevels(RangeDecoder decoder, int[] scan, int first, boolean is2D, int baseCdfs, int rangeCdfs) {
        char[] levels = this.levels;
        // Sig_Ref_Diff_Offset and Mag_Ref_Offset_With_Tx_Class of the specification. The first two neighbors are the same for all classes.
        int neighbor3 = is2D ? (STRIDE + 1) : (2 * STRIDE);
        int neighbor4 = is2D ? 2 : (3 * STRIDE);
        int neighbor5 = is2D ? (2 * STRIDE) : (4 * STRIDE);
        int count = 1;
        for (int c = first; c > 0; c--) {
            int entry = scan[c];
            int index = entry & ScanTables.LEVEL_INDEX_MASK;
            int sum = levels[index + 1] + levels[index + STRIDE] + levels[index + neighbor3];
            int context = baseContext(entry, sum + levels[index + neighbor4] + levels[index + neighbor5]);
            int level = decoder.symbol(baseCdfs + context, 4);
            if (level == 0) continue;
            if (level == 3) level = readRange(decoder, rangeCdfs + rangeContext(entry, sum));
            levels[index] = encodeLevel(level);
            this.entries[count++] = entry;
        }
        return count;
    }

    /**
     * Reads the signs and the Golomb codes of all coefficients except for the first one, dequantizes them (section 7.12.3 of the specification) and writes them.<br>
     * For speed, it contains the code of {@link RangeDecoder#bit()}, {@link RangeDecoder#renormalize} and {@link #readGolomb}. If anything changes there, it has to change
     * here too.<br><br>
     *
     * <b>Most of the signs get read with a single division, up to {@link #MAX_SIGNS} at once.</b> That's possible because of the way how bits without a CDF split the range: at
     * {@code (H << 7) + 4}, where H are the highest 8 bits of SymbolRange. After the first bit that is 1, this is the new range, and the renormalization doubles it to {@code (H << 8) + 8}. It gets split
     * exactly in the middle from there on, so both halves lead to the same range again, and it stays like that until the next symbol with a CDF.<br>
     * Reading a bit only means then: if SymbolValue is in the upper half, subtract half of the range (the bit is 0), and double the rest. That's how a division on paper works. So the bits
     * are the inverted digits of the quotient of SymbolValue and half of the range, and the rest of the division is the next SymbolValue. A Golomb code can come after every sign, but dropping digits at
     * the end of a quotient gives the correct shorter quotient, so it's enough to subtract only the signs that were really used.
     *
     * @return The sum of the levels.
     */
    private int readSigns(RangeDecoder decoder, int count, int denominatorShift, int quantizer, byte[] matrices, int matrix, int[] output, int index) {
        char[] levels = this.levels;
        int[] entries = this.entries;
        byte[] data = decoder.data;
        int end = decoder.end;
        int position = decoder.position;
        long range = decoder.range;
        long window = decoder.window;
        int maxValue = this.maxValue;
        int levelSum = 0;
        int i = count - 1;
        while (i >= 0) {
            // The inverted signs of the next coefficients. The one of the first coefficient is the highest bit, and left is the number of signs that aren't used yet.
            int signs;
            int left;
            int divisor = 0;
            if ((range & LOW_BYTE) == STABLE_LOW_BYTE) {
                divisor = (int) (range >>> DIVISOR_SHIFT);
                left = Math.min(i + 1, MAX_SIGNS);
                signs = divide(window >>> (DIVISOR_SHIFT - left), divisor);
            } else {
                // A single sign_bit without branches, because nobody can predict it: mask is -1 if the bit is 1
                long cur = ((range >>> 1) & RangeDecoder.HALF_MASK) + RangeDecoder.HALF_MINIMUM;
                window -= cur;
                long mask = window >> 63;
                window += cur & mask;
                range = (range - cur) + (((cur << 1) - range) & mask);
                signs = 1 + (int) mask;
                left = 1;
                int shift = Long.numberOfLeadingZeros(range) - 1;
                range <<= shift;
                window <<= shift;
            }
            int used = left;
            int coefficient;
            int level;
            int sign;
            do {
                int entry = entries[i--];
                int levelIndex = entry & ScanTables.LEVEL_INDEX_MASK;
                level = levels[levelIndex] >> LEVEL_SHIFT;
                levels[levelIndex] = 0;
                coefficient = (entry >> ScanTables.POSITION_SHIFT) & ScanTables.POSITION_MASK;
                left--;
                sign = ((signs >> left) & 1) - 1;
                if (level == MAX_LEVEL) break;
                levelSum += level;
                output[index++] = dequantize(coefficient, level, sign, (matrices != null) ? weight(quantizer, matrices[matrix + coefficient]) : quantizer, denominatorShift, maxValue);
            } while (left > 0);
            if (divisor != 0) {
                used -= left;
                window = (window - (((long) (signs >> left) * divisor) << (DIVISOR_SHIFT - used))) << used;
            }
            if ((int) window == 0) {
                int marker = Long.numberOfTrailingZeros(window);
                window = (window & (window - 1L)) | ((((long) ~(int) ByteAccess.BIG_ENDIAN_INTS.get(data, position) << 32) | RangeDecoder.MARKER) >>> (63 - marker));
                position = Math.min(position + 4, end);
            }
            if (level != MAX_LEVEL) continue;
            // golomb_length_bit until the first 1, afterwards as many golomb_data_bit as there were zeros
            int zeros = 0;
            int x = 0;
            do {
                long cur = ((range >>> 1) & RangeDecoder.HALF_MASK) + RangeDecoder.HALF_MINIMUM;
                window -= cur;
                long mask = window >> 63;
                window += cur & mask;
                range = (range - cur) + (((cur << 1) - range) & mask);
                int bit = (int) mask;
                int shift = Long.numberOfLeadingZeros(range) - 1;
                range <<= shift;
                window <<= shift;
                if ((int) window == 0) {
                    int marker = Long.numberOfTrailingZeros(window);
                    window = (window & (window - 1L)) | ((((long) ~(int) ByteAccess.BIG_ENDIAN_INTS.get(data, position) << 32) | RangeDecoder.MARKER) >>> (63 - marker));
                    position = Math.min(position + 4, end);
                }
                if (x != 0) {
                    x = (x << 1) - bit;
                    zeros--;
                } else if ((bit != 0) || (zeros == MAX_GOLOMB_ZEROS)) {
                    x = 1;
                } else {
                    zeros++;
                }
            } while ((x == 0) || (zeros > 0));
            level = (x + MAX_LEVEL - 1) & 0xFFFFF;
            levelSum += level;
            output[index++] = dequantize(coefficient, level, sign, (matrices != null) ? weight(quantizer, matrices[matrix + coefficient]) : quantizer, denominatorShift, maxValue);
        }
        decoder.position = position;
        decoder.range = range;
        decoder.window = window;
        return levelSum;
    }

    /**
     * Divides two numbers with a multiplication, which is a lot faster. The result is exact, not only close to it: the reciprocal is too large by at most 1, which adds at most
     * {@code dividend / 2^44} to the quotient before it gets rounded down. With the limits below, that's never enough to reach the next whole number.
     *
     * @param dividend At most 28 bits, 13 of the divisor and up to {@link #MAX_SIGNS} for the result.
     * @param divisor {@code 32 * n + 1}, with 128 to 255 as n. That's what a stable range has, see {@link #readSigns}.
     */
    static int divide(long dividend, int divisor) {
        // The mask changes nothing, but saves the bounds check
        return (int) ((dividend * RECIPROCALS[(divisor >> 5) & 0xFF]) >>> RECIPROCAL_SHIFT);
    }

    /**
     * Multiplies a quantizer with an entry of a quantizer matrix.
     */
    private static int weight(int quantizer, byte weight) {
        return ((quantizer * (weight & 0xFF)) + 16) >> 5;
    }

    /**
     * Multiplies a level with the quantizer and returns the coefficient in the format of the command stream.
     *
     * @param sign -1 for negative coefficients, otherwise 0.
     */
    private static int dequantize(int position, int level, int sign, int quantizer, int denominatorShift, int maxValue) {
        // The product can overflow, but only its lowest 24 bits are used. Negative values can be one larger than positive ones
        int value = Math.min(((level * quantizer) & 0xFFFFFF) >> denominatorShift, maxValue - sign);
        return (position << BlockCommands.COEFFICIENT_POSITION_SHIFT) | (((value ^ sign) - sign) & BlockCommands.COEFFICIENT_VALUE_MASK);
    }

}
