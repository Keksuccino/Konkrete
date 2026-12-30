package de.keksuccino.persephone.media.video.av1.entropy;

import de.keksuccino.persephone.media.util.ByteAccess;
import org.jetbrains.annotations.NotNull;
import java.util.Arrays;

/**
 * Reads the symbols of a tile (section 8.2 of the AV1 specification) and adapts its CDFs while it reads. The {@link de.keksuccino.persephone.media.video.av1.entropy package}
 * explains symbols and CDFs.<br><br>
 *
 * Call {@link #start} for every tile, and then the methods for the different kinds of symbols, in exactly the order of the specification. Every thread needs its own object,
 * which can get reused for other tiles.<br>
 * Nothing here checks the data. After its end, there are only zeros, and broken data leads to wrong symbols instead of an exception. {@link #isOverrun()} tells if a tile needed more data than it
 * has.<br><br>
 *
 * <b>How it works:</b> The data of a tile is one very long number, and there is always a range of values that it can have at the moment. Every possible symbol owns a part of
 * that range, as large as its probability. The part that the number is in tells the symbol, and becomes the new range for the next one. Unlikely symbols make the range a lot
 * smaller. Then it gets scaled up again (renormalization), and that's when new bits of the data are needed.
 * <ul>
 *     <li>{@link #range} is the size of the range (SymbolRange of the specification), in the bits 47 to 62.</li>
 *     <li>{@link #window} is the position of the number inside of the range (SymbolValue), also in the bits 47 to 62. The next bits of the data are right below it, already
 *     inverted like SymbolValue needs them, followed by a marker bit that is 1 and zeros.</li>
 *     <li>The variables cur and prev of the specification are the lower and the upper end of the part of a symbol. They are at the same position in a long too, which avoids
 *     lots of shifts and conversions.</li>
 * </ul>
 * Because of the marker, the renormalization only shifts, and nothing has to count how many bits are left: when the lowest 32 bits are 0, the marker left them and there is
 * room for 4 more bytes. That's early enough, because a symbol never shifts by more than 15 bits.<br><br>
 *
 * <b>{@link CoefficientReader} works directly with the fields and has its own copies of {@link #shortSymbol}, {@link #bit()} and {@link #renormalize}.</b> Every change to
 * them has to be made there too, otherwise coefficients get read in another way than everything else.
 */
public final class RangeDecoder {

    /** Position of SymbolValue in {@link #window}, and of SymbolRange in {@link #range}. */
    static final int VALUE_SHIFT = 47;
    /** Shift to get SymbolRange &gt;&gt; 8. */
    static final int SCALE_SHIFT = VALUE_SHIFT + 8;
    static final long VALUE_MASK = 0xFFFFL << VALUE_SHIFT;
    /**
     * How many bytes {@link #position} can get behind the data. A valid tile gets new bytes at most once after its end, and a second time would need this number of them. So the position only stops there
     * if the tile is broken.
     */
    private static final int MAX_OVERRUN = 8;
    /** The number of zero bytes behind the data in {@link #data}: 4 more than the highest position, because that's how many get read at once. */
    private static final int PADDING = MAX_OVERRUN + 4;
    /** The lowest value that SymbolMaxBits of the specification can have at the end of a valid tile (section 8.2.4). Below 0, it counts the bits that got read behind the data. */
    private static final int MIN_SYMBOL_MAX_BITS = -14;
    /** The marker bit behind 4 new bytes of data in the upper half of a long, see {@link #window}. */
    static final long MARKER = 1L << 31;

    /** The lowest bit of all three values of a long, see {@link Cdfs}. */
    static final long ONES = 1L | (1L << 19) | (1L << 38);
    /** All 15 bits of all three values of a long, see {@link Cdfs}. */
    static final long VALUES = ONES * 0x7FFFL;
    /** The highest bit of the lanes of a product, which is still free. */
    private static final int SIGN_SHIFT = 18;
    private static final long SIGNS = ONES << SIGN_SHIFT;
    /** The bits of the values that are left after a shift by EC_PROB_SHIFT. */
    static final long PROBABILITIES = ONES * 0x1FFL;
    /** The bits of the values that are left after a shift by 4 to 7. Everything above them comes from the value above. */
    static final long CHANGES = ONES * 0x7FFL;
    /** Adds 1 to the adaptation counter. */
    static final long COUNT = 1L << 57;
    /** The highest adaptation rate of CDFs with more than 3 symbols. Once a CDF has it, its counter stops. */
    static final int LAST_RATE = 7;
    /** The highest adaptation rate of CDFs with 2 or 3 symbols. Once a CDF has it, its counter stops. */
    static final int LAST_RATE_SMALL = 6;
    /** Shifts that move the variable cur of the first, second and third symbol from the products to the position of SymbolValue. The lowest bit of a product gets lost. */
    static final int CUR_0_SHIFT = VALUE_SHIFT - 1;
    static final int CUR_1_SHIFT = VALUE_SHIFT - 20;
    static final int CUR_2_SHIFT = VALUE_SHIFT - 39;
    /** For bits without a CDF, the variable cur of the specification is ((SymbolRange &gt;&gt; 8) &lt;&lt; 7) + 4. */
    static final long HALF_MASK = 0x7F80L << VALUE_SHIFT;
    static final long HALF_MINIMUM = 4L << VALUE_SHIFT;
    /**
     * What {@link #multiply} adds, so every symbol keeps a small part of the range, even if its probability is nearly 0. For each of the three values of a long, that's 2 *
     * EC_MIN_PROB for every symbol that comes after the one of the value. The index is how many symbols are left, counted from the one of the first value.
     */
    private static final long[] MINIMUMS = new long[17];
    /** The entry of {@link #MINIMUMS} for 4 symbols as a constant, for {@link CoefficientReader}. */
    static final long MINIMUMS_4 = 24L | (16L << 19) | (8L << 38);

    static {
        for (int symbols = 2; symbols < MINIMUMS.length; symbols++) {
            MINIMUMS[symbols] = (8L * (symbols - 1)) | ((8L * (symbols - 2)) << 19) | ((8L * Math.max(0, symbols - 3)) << 38);
        }
    }

    /** A copy of the data of the tile with zero bytes behind it, so reading 4 bytes at once never needs to look at the end. */
    byte[] data = new byte[1 << 16];
    /** Index of the next byte of {@link #data}, at most {@link #end}. */
    int position;
    /** Where {@link #position} stops, {@link #MAX_OVERRUN} bytes behind the data. */
    int end;
    /** SymbolValue with the next bits of the data below it, see the Javadoc of the class. */
    long window;
    /** SymbolRange &lt;&lt; {@link #VALUE_SHIFT}. */
    long range;
    long[] cdfs;
    /** If CDFs change after every symbol, false for frames with disable_cdf_update. */
    boolean adapt;

    /**
     * Starts to read a tile.
     *
     * @param cdfs The CDFs of the tile. They get changed while reading if {@code adapt} is true.
     * @param adapt False if the frame has disable_cdf_update set.
     */
    public void start(byte @NotNull [] data, int offset, int size, @NotNull CdfContext cdfs, boolean adapt) {
        if (this.data.length < (size + PADDING)) this.data = new byte[size + (size >> 2) + PADDING];
        System.arraycopy(data, offset, this.data, 0, size);
        Arrays.fill(this.data, size, size + PADDING, (byte) 0);
        this.cdfs = cdfs.values;
        this.adapt = adapt;
        this.position = 0;
        this.end = size + MAX_OVERRUN;
        // No data, only the marker. The highest bit of SymbolValue stays 0, because it starts with 15 bits
        this.renormalize(1L << (VALUE_SHIFT + 14), 1L << (VALUE_SHIFT + 15));
    }

    /**
     * If the symbols until here need more data than the tile has. That's never the case for valid tiles, not even after their last symbol. So all later symbols are only made of the zeros behind the data.
     */
    public boolean isOverrun() {
        // The bits between SymbolValue and the marker are the ones that didn't get used yet
        int unused = VALUE_SHIFT - 1 - Long.numberOfTrailingZeros(this.window);
        return (((this.end - MAX_OVERRUN - this.position) * 8) + unused) < MIN_SYMBOL_MAX_BITS;
    }

    /**
     * Calculates the variable cur of the specification, the lower end of the part of a symbol, for the three symbols of a long with a single multiplication. See
     * {@link #CUR_0_SHIFT} for how to get them.
     *
     * @param values Three values of a CDF.
     * @param range SymbolRange at the start of the symbol, see {@link #range}.
     * @param minimums See {@link #MINIMUMS}. They are doubled, because the shift by 7 - EC_PROB_SHIFT comes later.
     */
    static long multiply(long values, long range, long minimums) {
        return (((values >>> 6) & PROBABILITIES) * (range >>> SCALE_SHIFT)) + minimums;
    }

    /**
     * Makes a symbol more likely after it got read, for three values of its CDF that all belong to this symbol or to later ones. All of them get closer to 0. That's a faster
     * version of {@link #adapt(long, long, int)} for this case, with the same {@code rate}.
     */
    static long adaptDown(long values, int rate) {
        return values - ((values >>> rate) & CHANGES);
    }

    /**
     * Makes a symbol more likely after it got read, for three values of its CDF. The values are inverse (see {@link Cdfs}), so the ones of all symbols before it get closer to
     * 32768, and its own one and all later ones get closer to 0:
     * <pre>
     * symbols before it   value + ((32768 - value) &gt;&gt; rate)
     * all others          value - (value &gt;&gt; rate)
     * </pre>
     * It doesn't change the adaptation counter. The caller has to add {@link #COUNT} until the rate is the highest one.
     *
     * @param before {@link #VALUES}, but only the bits of the values whose symbols come before the one that got read. Flipping these bits turns a value into 32767 - value, so
     *     the same subtraction works for both cases.
     * @param rate 4 to 7, the higher the slower the CDF changes. It's in the highest 3 bits of the first long of the CDF.
     */
    static long adapt(long values, long before, int rate) {
        values ^= before;
        return (values - (((values + (before & ONES)) >>> rate) & CHANGES)) ^ before;
    }

    /**
     * Reads a symbol with a CDF, and adapts the CDF (descriptor S() of the specification).
     *
     * @param cdf Index of the CDF: a constant of {@link Cdfs} plus the context times the {@code _SIZE} constant of the table.
     * @param symbols Number of possible symbols, 2 to 16. It has to be the number from the Javadoc of the constant, nothing checks it.
     * @return 0 to {@code symbols - 1}.
     */
    public int symbol(int cdf, int symbols) {
        if (symbols > 4) return this.longSymbol(cdf, symbols);
        return this.shortSymbol(cdf, MINIMUMS[symbols], (symbols < 4) ? LAST_RATE_SMALL : LAST_RATE);
    }

    /**
     * Reads a symbol of a CDF with up to 4 symbols, which is a single long.
     */
    private int shortSymbol(int cdf, long minimums, int lastRate) {
        long window = this.window;
        long range = this.range;
        long values = this.cdfs[cdf];
        int rate = (int) (values >>> 61);
        long products = multiply(values, range, minimums);
        long cur0 = (products << CUR_0_SHIFT) & VALUE_MASK;
        long cur1 = (products << CUR_1_SHIFT) & VALUE_MASK;
        if (rate < lastRate) values += COUNT;
        int symbol;
        if (window >= cur0) {
            values = adaptDown(values, rate);
            window -= cur0;
            range -= cur0;
            symbol = 0;
        } else if (window >= cur1) {
            values = adapt(values, 0x7FFFL, rate);
            window -= cur1;
            range = cur0 - cur1;
            symbol = 1;
        } else {
            long cur2 = (products << CUR_2_SHIFT) & VALUE_MASK;
            if (window >= cur2) {
                values = adapt(values, 0x7FFFL | (0x7FFFL << 19), rate);
                window -= cur2;
                range = cur1 - cur2;
                symbol = 2;
            } else {
                values = adapt(values, VALUES, rate);
                range = cur2;
                symbol = 3;
            }
        }
        if (this.adapt) this.cdfs[cdf] = values;
        this.renormalize(window, range);
        return symbol;
    }

    /**
     * Reads a symbol of a CDF with more than 4 symbols. Every round looks at the three values of a long, until the symbol is among them. Which one of the three it is gets
     * calculated without branches, because it's hard to predict.
     */
    private int longSymbol(int cdf, int symbols) {
        long[] cdfs = this.cdfs;
        long window = this.window;
        long range = this.range;
        // 2 * SymbolValue + 2 - SIGN in every lane. A product minus that has the sign bit if SymbolValue is below cur, so if the symbol comes later.
        long compared = ((((window >>> (VALUE_SHIFT - 1)) | 1L) + 1L) * ONES) - SIGNS;
        long previous = range;
        int index = cdf;
        int last = cdf + ((symbols + 1) / 3) - 1;
        int symbol = 0;
        long values = cdfs[cdf];
        int rate = (int) (values >>> 61);
        long counter = (rate < LAST_RATE) ? COUNT : 0L;
        long products;
        long reached;
        while (true) {
            products = multiply(values, range, MINIMUMS[symbols - symbol]);
            reached = ~(products - compared) & SIGNS;
            if ((reached != 0L) || (index == last)) break;
            if (this.adapt) cdfs[index] = adapt(values, VALUES, rate) + counter;
            counter = 0L;
            previous = (products << CUR_2_SHIFT) & VALUE_MASK;
            symbol += 3;
            values = cdfs[++index];
        }
        // Position of the lane of the symbol: 0, 19 or 38, or 57 for the last symbol of a CDF that uses all values of its longs. That lane is empty, so cur is 0.
        int lane = (reached != 0L) ? (Long.numberOfTrailingZeros(reached) - SIGN_SHIFT) : 57;
        long cur = ((products >>> lane) << CUR_0_SHIFT) & VALUE_MASK;
        if (lane != 0) previous = ((products >>> (lane - 19)) << CUR_0_SHIFT) & VALUE_MASK;
        if (this.adapt) {
            cdfs[index] = adapt(values, VALUES & ((1L << lane) - 1L), rate) + counter;
            while (++index <= last) cdfs[index] = adaptDown(cdfs[index], rate);
        }
        this.renormalize(window - cur, previous - cur);
        // lane / 19
        return symbol + ((lane * 27) >> 9);
    }

    /**
     * Stores the new state after a symbol: shifts until SymbolRange has 16 bits again, and gets new data if there's room for it.
     */
    private void renormalize(long window, long range) {
        int shift = Long.numberOfLeadingZeros(range) - 1;
        window <<= shift;
        this.range = range << shift;
        if ((int) window == 0) {
            // Replaces the marker by new data with a new marker behind it
            int marker = Long.numberOfTrailingZeros(window);
            window = (window & (window - 1L)) | ((((long) ~(int) ByteAccess.BIG_ENDIAN_INTS.get(this.data, this.position) << 32) | MARKER) >>> (63 - marker));
            this.position = Math.min(this.position + 4, this.end);
        }
        this.window = window;
    }

    /**
     * Reads a symbol of a CDF with two symbols, and adapts the CDF.
     *
     * @param cdf Index of the CDF, see {@link #symbol(int, int)}.
     * @return True for symbol 1.
     */
    public boolean bool(int cdf) {
        long window = this.window;
        long range = this.range;
        long values = this.cdfs[cdf];
        int value = (int) values & 0x7FFF;
        int rate = (int) (values >>> 61);
        long cur = ((((range >>> SCALE_SHIFT) * (value >> 6)) >>> 1) + 4L) << VALUE_SHIFT;
        if (rate < LAST_RATE_SMALL) values += COUNT;
        boolean symbol = window < cur;
        if (symbol) {
            values += (32768 - value) >> rate;
            range = cur;
        } else {
            values -= value >> rate;
            window -= cur;
            range -= cur;
        }
        if (this.adapt) this.cdfs[cdf] = values;
        this.renormalize(window, range);
        return symbol;
    }

    /**
     * Reads the partition of a square at the bottom edge of the frame (split_or_horz, section 8.3.2 of the specification). Its lower half is completely outside, so there are
     * only two possibilities: four smaller squares, or a horizontal split. The probability comes from the partition CDF, which doesn't get adapted.
     *
     * @param partitionCdf Index of a partition CDF with 10 symbols, or with 8 symbols if {@code is128} is true.
     * @param is128 If the square has 128x128 pixels.
     * @return True for PARTITION_SPLIT, false for PARTITION_HORZ.
     */
    public boolean splitOrHorz(int partitionCdf, boolean is128) {
        // VERT + SPLIT + HORZ_A, VERT_A + VERT_B, VERT_4
        int sum = this.value(partitionCdf, 1) - this.value(partitionCdf, 4) + this.value(partitionCdf, 5) - this.value(partitionCdf, 7);
        if (!is128) sum += this.value(partitionCdf, 8);
        return this.fixedBool(sum);
    }

    /**
     * Reads the partition of a square at the right edge of the frame (split_or_vert, section 8.3.2 of the specification). Its right half is completely outside, so there are
     * only two possibilities: four smaller squares, or a vertical split. The probability comes from the partition CDF, which doesn't get adapted.
     *
     * @param partitionCdf Index of a partition CDF with 10 symbols, or with 8 symbols if {@code is128} is true.
     * @param is128 If the square has 128x128 pixels.
     * @return True for PARTITION_SPLIT, false for PARTITION_VERT.
     */
    public boolean splitOrVert(int partitionCdf, boolean is128) {
        // HORZ, SPLIT + HORZ_A + HORZ_B + VERT_A, HORZ_4
        int sum = this.value(partitionCdf, 0) - this.value(partitionCdf, 1) + this.value(partitionCdf, 2) - this.value(partitionCdf, 6);
        if (!is128) sum += this.value(partitionCdf, 7) - this.value(partitionCdf, 8);
        return this.fixedBool(sum);
    }

    /**
     * The inverse value of a CDF: the probability of all symbols after {@code index}.
     */
    private int value(int cdf, int index) {
        return (int) (this.cdfs[cdf + (index / 3)] >>> ((index % 3) * 19)) & 0x7FFF;
    }

    /**
     * Reads one bit without a CDF (read_bool of the specification). 0 and 1 have the same probability.
     */
    public int bit() {
        // Without branches, because nobody can predict the bit: mask is -1 if it's 1
        long cur = ((this.range >>> 1) & HALF_MASK) + HALF_MINIMUM;
        long window = this.window - cur;
        long mask = window >> 63;
        this.renormalize(window + (cur & mask), (this.range - cur) + (((cur << 1) - this.range) & mask));
        return (int) -mask;
    }

    /**
     * Reads a symbol of the CDF {32768 - probability, 32768}, without adapting it.
     *
     * @param probability How likely the result is true, 0 to 32768.
     */
    private boolean fixedBool(int probability) {
        long cur = (((((this.range >>> SCALE_SHIFT) * (probability >> 6)) >>> 1) + 4L) << VALUE_SHIFT);
        long rest = this.window - cur;
        if (rest >= 0L) {
            this.renormalize(rest, this.range - cur);
            return false;
        }
        this.renormalize(this.window, cur);
        return true;
    }

    /**
     * Reads an unsigned number (descriptor L(n) of the specification), the highest bit first.
     */
    public int literal(int bits) {
        int x = 0;
        for (int i = 0; i < bits; i++) {
            x = (x << 1) | this.bit();
        }
        return x;
    }

    /**
     * Reads a number from 0 to {@code count - 1} (descriptor NS(n) of the specification).
     */
    public int uniform(int count) {
        int bits = 31 - Integer.numberOfLeadingZeros(count);
        int shortCodes = (2 << bits) - count;
        int value = this.literal(bits);
        return (value < shortCodes) ? value : ((value << 1) - shortCodes + this.bit());
    }

}
