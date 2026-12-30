package de.keksuccino.persephone.media.video.player.loop;

import org.jetbrains.annotations.NotNull;

import static de.keksuccino.persephone.media.util.ByteAccess.INTS;
import static de.keksuccino.persephone.media.util.ByteAccess.LONGS;
import static de.keksuccino.persephone.media.util.ByteAccess.SHORTS;

/**
 * {@link BlockRows} for pixels with 10 or 12 bits, which have two bytes each. A row of a block has two longs with 4 lanes. The base has two bytes.
 */
final class ShortBlockRows extends BlockRows {

    /** Enough for all differences from -4095 to 4095. */
    private static final int MAX_BITS = 13;

    ShortBlockRows() {
        super(1);
    }

    @Override
    int getMaxBlockBytes() {
        return 1 + Short.BYTES + (BLOCK_SIZE * MAX_BITS);
    }

    @Override
    int getMaxBits() {
        return MAX_BITS;
    }

    @Override
    int getBaseBytes() {
        return Short.BYTES;
    }

    @Override
    boolean isValidBase(int base) {
        return true;
    }

    /**
     * <b>Fragile for the speed:</b> the JIT compiler only turns this loop into SIMD code because everything in it has 32 bits (no conversions from bytes or shorts), and because the arrays that get written have another type
     * than the ones that get read. The masks tell it that the positions can't overflow, which makes the loop small enough. Everything else gives the same results, but needs several times longer.
     */
    @Override
    void addToRanges(byte @NotNull [] pixels, int position, byte @NotNull [] references, int referencePosition, int count, int @NotNull [] lowest, int @NotNull [] highest, int column) {
        position &= MAX_POSITION;
        referencePosition &= MAX_POSITION;
        count &= 0xFFFF;
        column &= 0xFFFF;
        for (int i = 0; i < count; i++) {
            int a = (int) INTS.get(pixels, position + (Integer.BYTES * i));
            int b = (int) INTS.get(references, referencePosition + (Integer.BYTES * i));
            int first = (a & 0xFFFF) - (b & 0xFFFF);
            int second = (a >>> 16) - (b >>> 16);
            lowest[column + i] = Math.min(lowest[column + i], Math.min(first, second));
            highest[column + i] = Math.max(highest[column + i], Math.max(first, second));
        }
    }

    @Override
    int findChangedRows(byte @NotNull [] before, int beforeStart, int beforeStride, byte @NotNull [] after, int afterStart, int afterStride, int rows) {
        int mask = 0;
        for (int row = 0; row < rows; row++) {
            int old = beforeStart + (row * beforeStride);
            int current = afterStart + (row * afterStride);
            if ((((long) LONGS.get(before, old) ^ (long) LONGS.get(after, current)) | ((long) LONGS.get(before, old + 8) ^ (long) LONGS.get(after, current + 8))) != 0L) mask |= 1 << row;
        }
        return mask;
    }

    @Override
    int writeBase(int base, byte @NotNull [] target, int position) {
        SHORTS.set(target, position, (short) base);
        return position + Short.BYTES;
    }

    /** Both halves of a row have 4 * bits bits, so with an odd number, the second one starts in the middle of a byte. */
    @Override
    void writeRows(byte @NotNull [] references, int referenceStart, int referenceStride, byte @NotNull [] pixels, int start, int stride, int mask, int bits, int base, byte @NotNull [] target, int position) {
        long baseLanes = LANES_16 * base;
        for (; mask != 0; mask &= mask - 1, position += bits) {
            int row = Integer.numberOfTrailingZeros(mask);
            int index = start + (row * stride);
            int reference = referenceStart + (row * referenceStride);
            long left = pack((long) LONGS.get(pixels, index) - (long) LONGS.get(references, reference) - baseLanes, bits);
            long right = pack((long) LONGS.get(pixels, index + 8) - (long) LONGS.get(references, reference + 8) - baseLanes, bits);
            LONGS.set(target, position, left | (right << (4 * bits)));
            if (bits > 8) LONGS.set(target, position + 8, right >>> (64 - (4 * bits)));
        }
    }

    /**
     * Moves 4 values from their lanes to the lowest {@code 4 * bits} bits. Every step moves the upper one of two neighbors down to the lower one. Both need their own mask, because with more than 8 bits, the moved
     * values overlap the old ones.
     */
    private static long pack(long lanes, int bits) {
        long mask = getSingles(bits);
        lanes = (lanes & mask) | ((lanes >>> (16 - bits)) & (mask << bits));
        mask = getPair(bits);
        return (lanes & mask) | ((lanes >>> (32 - (2 * bits))) & (mask << (2 * bits)));
    }

    /** The values in every second lane. */
    private static long getSingles(int bits) {
        return 0x0000000100000001L * ((1L << bits) - 1L);
    }

    /** 2 neighbor values. */
    private static long getPair(int bits) {
        return (1L << (2 * bits)) - 1L;
    }

    @Override
    int readBlock(byte @NotNull [] source, int position, byte @NotNull [] pixels, int start, int stride, int rows, boolean first) {
        int header = source[position++];
        int bits = header & BITS_MASK;
        int mask = ((header & PARTIAL) != 0) ? (source[position++] & 0xFF) : ((1 << rows) - 1);
        long base = LANES_16 * -((1 << bits) >> 1);
        if ((header & HAS_BASE) != 0) {
            base = LANES_16 * (short) SHORTS.get(source, position);
            position += Short.BYTES;
        }
        // Where the values of the right half start
        int rightByte = bits >> 1;
        int rightShift = (bits & 1) * 4;
        long pair = getPair(bits);
        long singles = getSingles(bits);
        if ((header & FROM_ABOVE) == 0) {
            for (; mask != 0; mask &= mask - 1, position += bits) {
                int index = start + (Integer.numberOfTrailingZeros(mask) * stride);
                LONGS.set(pixels, index, (long) LONGS.get(pixels, index) + base + unpack((long) LONGS.get(source, position), bits, pair, singles));
                LONGS.set(pixels, index + 8, (long) LONGS.get(pixels, index + 8) + base + unpack((long) LONGS.get(source, position + rightByte) >>> rightShift, bits, pair, singles));
            }
            return position;
        }
        long left = first ? 0L : (long) LONGS.get(pixels, start - stride);
        long right = first ? 0L : (long) LONGS.get(pixels, start - stride + 8);
        for (int row = 0; row < rows; row++, position += bits) {
            left += base + unpack((long) LONGS.get(source, position), bits, pair, singles);
            right += base + unpack((long) LONGS.get(source, position + rightByte) >>> rightShift, bits, pair, singles);
            LONGS.set(pixels, start + (row * stride), left);
            LONGS.set(pixels, start + (row * stride) + 8, right);
        }
        return position;
    }

    /** The opposite of {@link #pack}. Everything above the 4 values gets ignored. */
    private static long unpack(long values, int bits, long pair, long singles) {
        values = (values & pair) | ((values << (32 - (2 * bits))) & (pair << 32));
        return (values & singles) | ((values << (16 - bits)) & (singles << 16));
    }

}
