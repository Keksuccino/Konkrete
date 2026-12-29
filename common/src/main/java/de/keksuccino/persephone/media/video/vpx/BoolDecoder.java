package de.keksuccino.persephone.media.video.vpx;

import de.keksuccino.persephone.media.util.ByteAccess;
import org.jetbrains.annotations.NotNull;

/**
 * The arithmetic decoder of VP8 (section 7 of RFC 6386) and VP9 (section 9.2 of the specification). It reads bits that each have their own probability.<br><br>
 *
 * BoolValue is in the bits 55 to 62 of {@link #window}, the bits below it are the next bits of the data, followed by a marker bit that is 1 and zeros. So the renormalization only shifts, and
 * nothing has to count how many bits are left: when the lowest 32 bits are 0, the marker left them and there is room for 4 more bytes. That's early enough, because a bit never shifts by more
 * than 7. The data ends with zero bits, like the specifications want it.<br>
 * BoolRange is at the same position in a long. Loops that read lots of bits work with local copies of the fields, {@link #bit(int)} shows what they have to do for every bit.
 */
public final class BoolDecoder {

    /** Position of BoolValue in {@link #window}, and of BoolRange in {@link #range}. */
    public static final int VALUE_SHIFT = 55;
    /** The lowest bit of BoolValue and BoolRange. */
    public static final long ONE = 1L << VALUE_SHIFT;
    /** All bits of BoolValue and BoolRange. */
    public static final long VALUE_MASK = 0xFFL << VALUE_SHIFT;
    /** The marker bit behind 4 new bytes of data in the upper half of a long, see {@link #window}. */
    public static final long MARKER = 1L << 31;
    /** The number of zero bytes behind the data in {@link #data}. */
    private static final int PADDING = 4;

    /** A copy of the data with zero bytes behind it, so reading 4 bytes at once never needs to look at the end. */
    public byte @NotNull [] data = new byte[1 << 12];
    /** Index of the next byte of {@link #data}. Behind {@link #end} it only counts how many zero bytes got read. */
    public int position;
    /** Index behind the last byte of the data in {@link #data}. Zero bytes follow there. */
    public int end;
    /** BoolValue and the next bits of the data, see the description of this class. */
    public long window;
    /** BoolRange &lt;&lt; {@link #VALUE_SHIFT}. */
    public long range;

    /**
     * Starts to read a part of the data, which gets copied. VP9 has a marker bit at the start, which the caller has to read.
     */
    public void start(byte @NotNull [] data, int offset, int size) {
        if (this.data.length < (size + PADDING)) this.data = new byte[size + (size >> 2) + PADDING];
        System.arraycopy(data, offset, this.data, 0, size);
        ByteAccess.BIG_ENDIAN_INTS.set(this.data, size, 0);
        this.end = size;
        this.window = (((long) (int) ByteAccess.BIG_ENDIAN_INTS.get(this.data, 0) << 32) | MARKER) >>> 1;
        this.position = 4;
        this.range = 255L << VALUE_SHIFT;
    }

    /**
     * Reads a bit.
     *
     * @param probability The probability that the bit is 0, from 0 to 255 (of 256). Even with 0, both values are possible.
     */
    public int bit(int probability) {
        long range = this.range;
        long window = this.window;
        // 1 + (((BoolRange - 1) * probability) >> 8)
        long split = ((((range - ONE) >>> 8) * probability) & VALUE_MASK) + ONE;
        int bit;
        if (window >= split) {
            window -= split;
            range -= split;
            bit = 1;
        } else {
            range = split;
            bit = 0;
        }
        int shift = Long.numberOfLeadingZeros(range) - 1;
        window <<= shift;
        this.range = range << shift;
        if ((int) window == 0) {
            // Replaces the marker by new data with a new marker behind it
            int marker = Long.numberOfTrailingZeros(window);
            window = (window & (window - 1L)) | ((((long) (int) ByteAccess.BIG_ENDIAN_INTS.get(this.data, Math.min(this.position, this.end)) << 32) | MARKER) >>> (63 - marker));
            this.position += 4;
        }
        this.window = window;
        return bit;
    }

    public boolean flag(int probability) {
        return this.bit(probability) != 0;
    }

    /**
     * Reads a bit without a probability.
     */
    public int bit() {
        return this.bit(128);
    }

    public boolean flag() {
        return this.bit(128) != 0;
    }

    /**
     * Reads an unsigned number, the highest bit first.
     */
    public int literal(int bits) {
        int value = 0;
        for (int i = 0; i < bits; i++) {
            value = (value << 1) | this.bit(128);
        }
        return value;
    }

    /**
     * If more bits got read than the data has. Then the data is broken or cut off, because encoders always write a few bits more than necessary.
     */
    public boolean isOverrun() {
        // The bits of the window below BoolValue and above the marker bit didn't get used yet
        long unusedBits = VALUE_SHIFT - 1 - Long.numberOfTrailingZeros(this.window);
        return ((this.position * 8L) - unusedBits) > (this.end * 8L);
    }

    /**
     * Reads a symbol of a binary tree.
     *
     * @param tree Pairs of numbers for the bits 0 and 1: the index of the next pair if it's above 0, otherwise the negative symbol.
     * @param probabilities The probability of the pair at index i is at {@code offset + i / 2}.
     */
    public int tree(byte @NotNull [] tree, byte @NotNull [] probabilities, int offset) {
        int i = 0;
        do {
            i = tree[i + this.bit(probabilities[offset + (i >> 1)] & 0xFF)];
        } while (i > 0);
        return -i;
    }

}
