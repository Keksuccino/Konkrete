package de.keksuccino.persephone.media.video.opus;

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;

/**
 * Reads the values of an Opus frame (RFC 6716, section 4.1). Most of them are stored with a range coder from the start of the frame on, and some raw bits come from its end backwards.<br><br>
 *
 * A range coder stores all values together as one very long number. Every value narrows down the range in which this number is, and the more likely a value is, the less it narrows the range. So
 * likely values need less than one bit. This only works if the decoder knows exactly the same probabilities as the encoder.<br><br>
 *
 * <b>Every value has to be read, also the ones that nobody needs, in exactly the order and with the probabilities of the specification.</b> After a single mistake, all later values of the frame are
 * garbage, and nothing throws an exception. To find such a mistake, compare {@link #getFinalRange()} with the one of the encoder or of another decoder.<br><br>
 *
 * Frames may end anywhere. Everything behind their end is zero, like the specification wants it, so broken frames only give strange values and never an exception. The SILK and the CELT part of a
 * frame share one decoder, because the second one starts right where the first one ended.
 */
@ApiStatus.Internal
public final class RangeDecoder {

    /** The range gets extended with more bytes as soon as it isn't larger than this. */
    private static final int MIN_RANGE = 1 << 23;
    /** Larger numbers are too much for the range coder, so {@link #readUniform(int)} stores the bits below these ones as raw bits. */
    private static final int MAX_UNIFORM_BITS = 8;
    /** The highest numbers with 16 bits for which the procedure in section 4.1.6.2 gives a logarithm with a fraction of 0/8, 1/8 and so on. */
    private static final int[] FRACTION_LIMITS = { 35733, 38967, 42495, 46340, 50535, 55109, 60097, 65535 };

    private byte[] data;
    private int start;
    /** Up to where the frame belongs to this decoder. */
    private int end;
    /** The next byte for the range coder. */
    private int position;
    /** Behind the next byte for the raw bits. */
    private int rawPosition;
    private int rawBits;
    private int rawCount;
    /** The last byte that got read. Only a part of its bits is in the value yet. */
    private int lastByte;
    /** Unsigned, because it can be 2 to the power of 31, but never more. It's larger than {@link #MIN_RANGE} between two calls. */
    private int range;
    /** The difference between the upper end of the range and the code, like in the specification. It's always smaller than the range, so it's never negative. */
    private int value;
    /** How many bits got read so far, before the size of the current range gets taken into account. */
    private int totalBits;
    /** The size of one step of the last {@link #readFrequency(int)}. */
    private int step;

    /**
     * Starts with a new frame. The data doesn't get copied, so it must not change while the frame gets read.
     */
    public void start(byte @NotNull [] data, int offset, int size) {
        this.data = data;
        this.start = offset;
        this.end = offset + size;
        this.position = offset;
        this.rawPosition = this.end;
        this.rawBits = 0;
        this.rawCount = 0;
        this.lastByte = this.readByte();
        this.range = 128;
        this.value = 127 - (this.lastByte >> 1);
        this.totalBits = 9;
        this.normalize();
    }

    private int readByte() {
        return (this.position < this.end) ? (this.data[this.position++] & 0xFF) : 0;
    }

    /**
     * Reads more bytes until the range is large enough for the next value (section 4.1.2.1). Has to be called after everything that makes the range smaller. The range has to be at least 1, otherwise
     * this never ends.
     */
    private void normalize() {
        while (Integer.compareUnsigned(this.range, MIN_RANGE) <= 0) {
            this.totalBits += 8;
            this.range <<= 8;
            int next = this.readByte();
            int symbol = ((this.lastByte << 8) | next) >> 1;
            this.lastByte = next;
            this.value = ((this.value << 8) + (~symbol & 0xFF)) & Integer.MAX_VALUE;
        }
    }

    /**
     * Returns a number below the total that says which symbol comes next: the one whose range of cumulative frequencies contains it. {@link #skip(int, int, int)} has to follow.
     *
     * @param total Sum of all frequencies, 2 to 65535.
     */
    public int readFrequency(int total) {
        this.step = Integer.divideUnsigned(this.range, total);
        return total - Math.min((this.value / this.step) + 1, total);
    }

    /**
     * Goes on behind the symbol that {@link #readFrequency(int)} told.
     *
     * @param low Sum of the frequencies of all symbols before this one.
     * @param high The same including this one.
     */
    public void skip(int low, int high, int total) {
        int offset = this.step * (total - high);
        this.value -= offset;
        this.range = (low > 0) ? (this.step * (high - low)) : (this.range - offset);
        this.normalize();
    }

    /**
     * Reads a flag that is true with a certain probability.
     *
     * @param logProbability The probability is 1 divided by 2 to the power of this: 50% for 1, 25% for 2, 12.5% for 3.
     */
    public boolean readFlag(int logProbability) {
        int size = this.range >>> logProbability;
        boolean flag = this.value < size;
        if (flag) {
            this.range = size;
        } else {
            this.value -= size;
            this.range -= size;
        }
        this.normalize();
        return flag;
    }

    /**
     * Reads a symbol with a table of its probabilities, see {@link FrequencyTable}.
     *
     * @param table For every symbol, the sum of the frequencies of all symbols behind it. The last value is 0. That's the total minus the cumulative frequencies of the tables in the specification.
     * @param totalBits The sum of all frequencies is 2 to the power of this.
     */
    int readSymbol(short @NotNull [] table, int totalBits) {
        int step = this.range >>> totalBits;
        int value = this.value;
        int high;
        int low = this.range;
        int symbol = -1;
        do {
            high = low;
            low = step * table[++symbol];
        } while (value < low);
        this.value = value - low;
        this.range = high - low;
        this.normalize();
        return symbol;
    }

    /**
     * Reads a number for which all values have the same probability (section 4.1.5).
     *
     * @param total How many values there are, at least 2. It's unsigned, like the result: the largest codebooks of CELT need all 32 bits. Broken frames can give a number that is too large, which gets
     *              limited to the highest value.
     */
    public int readUniform(int total) {
        int max = total - 1;
        int lowBits = 32 - MAX_UNIFORM_BITS - Integer.numberOfLeadingZeros(max);
        if (lowBits <= 0) {
            int value = this.readFrequency(total);
            this.skip(value, value + 1, total);
            return value;
        }
        int highTotal = (max >>> lowBits) + 1;
        int high = this.readFrequency(highTotal);
        this.skip(high, high + 1, highTotal);
        int value = (high << lowBits) | this.readRawBits(lowBits);
        return (Integer.compareUnsigned(value, max) > 0) ? max : value;
    }

    /**
     * Reads bits from the end of the frame (section 4.1.4).
     *
     * @param count Up to 25.
     */
    public int readRawBits(int count) {
        while (this.rawCount < count) {
            if (this.rawPosition > this.start) this.rawBits |= (this.data[--this.rawPosition] & 0xFF) << this.rawCount;
            this.rawCount += 8;
        }
        int bits = this.rawBits & ((1 << count) - 1);
        this.rawBits >>>= count;
        this.rawCount -= count;
        this.totalBits += count;
        return bits;
    }

    /**
     * How many bits of the frame are used so far, rounded up (section 4.1.6.1).
     */
    public int getUsedBits() {
        return this.totalBits - 32 + Integer.numberOfLeadingZeros(this.range);
    }

    /**
     * How many bits of the frame are used so far, in eighths of a bit and rounded up (section 4.1.6.2).
     */
    public int getUsedBitFractions() {
        int bits = 32 - Integer.numberOfLeadingZeros(this.range);
        int size = this.range >>> (bits - 16);
        // A straight line between two powers of 2 is less than an eighth below the logarithm, so only one other value is possible
        int fraction = (size >> 12) - 8;
        if (size > FRACTION_LIMITS[fraction]) fraction++;
        return (this.totalBits << 3) - (bits << 3) - fraction;
    }

    /**
     * Size of the frame in bytes.
     */
    public int getSize() {
        return this.end - this.start;
    }

    /**
     * Cuts bytes off at the end of the frame that belong to something else. Only allowed before the first raw bits get read.
     */
    void removeEnd(int bytes) {
        this.end -= bytes;
        this.rawPosition = this.end;
    }

    /**
     * The state after the last value of a frame. It's the same as in the encoder if everything got read correctly, so it's the best check for tests.
     */
    public int getFinalRange() {
        return this.range;
    }

}
