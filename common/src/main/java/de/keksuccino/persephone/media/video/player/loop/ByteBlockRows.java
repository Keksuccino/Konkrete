package de.keksuccino.persephone.media.video.player.loop;

import org.jetbrains.annotations.NotNull;

import static de.keksuccino.persephone.media.util.ByteAccess.INTS;
import static de.keksuccino.persephone.media.util.ByteAccess.LONGS;

/**
 * {@link BlockRows} for pixels with 8 bits. A long has a complete row of a block, with 8 lanes. The base has one byte. Blocks where the differences would need as much space as the pixels, or even more, contain the pixels
 * themselves. They have {@link #RAW} bits and nothing else in their header.
 */
final class ByteBlockRows extends BlockRows {

    private static final int RAW = 8;
    private static final long LANES = 0x0101010101010101L;

    ByteBlockRows() {
        super(0);
    }

    @Override
    int getMaxBlockBytes() {
        return 1 + (BLOCK_SIZE * RAW);
    }

    @Override
    int getMaxBits() {
        return RAW - 1;
    }

    @Override
    int getBaseBytes() {
        return 1;
    }

    @Override
    boolean isValidBase(int base) {
        return base == (byte) base;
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
            int first = (a & 0xFF) - (b & 0xFF);
            int second = ((a & 0xFF00) - (b & 0xFF00)) >> 8;
            int third = ((a & 0xFF0000) - (b & 0xFF0000)) >> 16;
            int fourth = (a >>> 24) - (b >>> 24);
            lowest[column + i] = Math.min(lowest[column + i], Math.min(Math.min(first, second), Math.min(third, fourth)));
            highest[column + i] = Math.max(highest[column + i], Math.max(Math.max(first, second), Math.max(third, fourth)));
        }
    }

    @Override
    int findChangedRows(byte @NotNull [] before, int beforeStart, int beforeStride, byte @NotNull [] after, int afterStart, int afterStride, int rows) {
        int mask = 0;
        for (int row = 0; row < rows; row++) {
            if ((long) LONGS.get(before, beforeStart + (row * beforeStride)) != (long) LONGS.get(after, afterStart + (row * afterStride))) mask |= 1 << row;
        }
        return mask;
    }

    @Override
    int writeBase(int base, byte @NotNull [] target, int position) {
        target[position] = (byte) base;
        return position + 1;
    }

    /** Every step moves the upper one of two neighbors down to the lower one. Both need their own mask, because with more than 4 bits, the moved values overlap the old ones. */
    @Override
    void writeRows(byte @NotNull [] references, int referenceStart, int referenceStride, byte @NotNull [] pixels, int start, int stride, int mask, int bits, int base, byte @NotNull [] target, int position) {
        long baseLanes = LANES * base;
        long half = getHalf(bits);
        long pairs = getPairs(bits);
        long singles = getSingles(bits);
        for (; mask != 0; mask &= mask - 1, position += bits) {
            int row = Integer.numberOfTrailingZeros(mask);
            long values = (long) LONGS.get(pixels, start + (row * stride)) - (long) LONGS.get(references, referenceStart + (row * referenceStride)) - baseLanes;
            values = (values & singles) | ((values >>> (8 - bits)) & (singles << bits));
            values = (values & pairs) | ((values >>> (16 - (2 * bits))) & (pairs << (2 * bits)));
            LONGS.set(target, position, (values & half) | ((values >>> (32 - (4 * bits))) & (half << (4 * bits))));
        }
    }

    /** The values in every second lane. */
    private static long getSingles(int bits) {
        return LANES_16 * ((1L << bits) - 1L);
    }

    /** 2 neighbor values in both halves of a long. */
    private static long getPairs(int bits) {
        return 0x0000000100000001L * ((1L << (2 * bits)) - 1L);
    }

    /** 4 neighbor values. */
    private static long getHalf(int bits) {
        return (1L << (4 * bits)) - 1L;
    }

    @Override
    int readBlock(byte @NotNull [] source, int position, byte @NotNull [] pixels, int start, int stride, int rows, boolean first) {
        int header = source[position++];
        int bits = header & BITS_MASK;
        if (bits == RAW) {
            for (int row = 0; row < rows; row++) {
                LONGS.set(pixels, start + (row * stride), (long) LONGS.get(source, position + (row * RAW)));
            }
            return position + (rows * RAW);
        }
        int mask = ((header & PARTIAL) != 0) ? (source[position++] & 0xFF) : ((1 << rows) - 1);
        long base = LANES * (((header & HAS_BASE) != 0) ? source[position++] : -((1 << bits) >> 1));
        long half = getHalf(bits);
        long pairs = getPairs(bits);
        long singles = getSingles(bits);
        if ((header & FROM_ABOVE) == 0) {
            for (; mask != 0; mask &= mask - 1, position += bits) {
                int index = start + (Integer.numberOfTrailingZeros(mask) * stride);
                LONGS.set(pixels, index, (long) LONGS.get(pixels, index) + base + unpack((long) LONGS.get(source, position), bits, half, pairs, singles));
            }
            return position;
        }
        long above = first ? 0L : (long) LONGS.get(pixels, start - stride);
        for (int row = 0; row < rows; row++, position += bits) {
            above += base + unpack((long) LONGS.get(source, position), bits, half, pairs, singles);
            LONGS.set(pixels, start + (row * stride), above);
        }
        return position;
    }

    /** The opposite of {@link #writeRows}. Everything above the 8 values gets ignored. */
    private static long unpack(long values, int bits, long half, long pairs, long singles) {
        values = (values & half) | ((values << (32 - (4 * bits))) & (half << 32));
        values = (values & pairs) | ((values << (16 - (2 * bits))) & (pairs << 16));
        return (values & singles) | ((values << (8 - bits)) & (singles << 8));
    }

}
