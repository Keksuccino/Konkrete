package de.keksuccino.persephone.media.video.audio;

import de.keksuccino.persephone.media.util.ByteAccess;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import java.util.Arrays;

/**
 * The checksum of FLAC, AC-3 and E-AC-3 frames: a CRC with 16 bits and the polynomial P = x^16 + x^15 + x^2 + 1, which starts with 0 and takes the highest bit of every byte first. Not thread-safe,
 * because it owns its scratch memory.<br><br>
 *
 * The normal way needs a table access per byte, and that would be a large part of the time for decoding. So this one first shortens the data without changing its checksum. The data is one huge
 * polynomial with a bit per power of x, and the CRC is what remains after dividing it by P. Squaring a polynomial of bits only doubles its exponents, and doing that six times with P gives
 * P^64 = x^1024 + x^960 + x^128 + 1. This is a multiple of P, so x^1024 can be replaced by x^960 + x^128 + 1 everywhere without changing what remains. All of these exponents are multiples of 64,
 * which means: every group of 8 bytes can be removed when it gets combined by XOR with the groups that come 1, 14 and 16 groups later.
 */
@ApiStatus.Internal
public final class Crc16 {

    private static final int POLYNOMIAL = 0x8005;
    /** The distance of the last group that a removed group changes, and so the number of groups that are left at the end. */
    private static final int WINDOW = 16;
    /** What remains of every byte value after dividing it by P. */
    private static final char[] TABLE = createTable();

    /** What the last removed groups were. The one with the number i is at {@code i % WINDOW}. */
    private final long[] removed = new long[WINDOW];

    private static char @NotNull [] createTable() {
        char[] table = new char[256];
        for (int value = 0; value < 256; value++) {
            int rest = value << 8;
            for (int bit = 0; bit < 8; bit++) rest = (rest << 1) ^ (((rest & 0x8000) != 0) ? POLYNOMIAL : 0);
            table[value] = (char) rest;
        }
        return table;
    }

    /**
     * Calculates the checksum of a part of the array. If the part includes the correct checksum at its end, with the high byte first, the result is 0.
     *
     * @param start Index of the first byte.
     * @param end Index behind the last byte.
     * @return 0 to 65535.
     */
    public int calculate(byte @NotNull [] data, int start, int end) {
        int groups = (end - start) >>> 3;
        // Shorter data doesn't get faster by this
        if (groups < (2 * WINDOW)) return calculateSlowly(0, data, start, end);
        long[] removed = this.removed;
        Arrays.fill(removed, 0L);
        int count = groups - WINDOW;
        int position = start;
        long previous = 0L;
        for (int i = 0; i < count; i++) {
            previous ^= (long) ByteAccess.BIG_ENDIAN_LONGS.get(data, position) ^ removed[(i + 2) & (WINDOW - 1)] ^ removed[i & (WINDOW - 1)];
            removed[i & (WINDOW - 1)] = previous;
            position += 8;
        }
        int crc = 0;
        for (int i = count; i < groups; i++) {
            long group = (long) ByteAccess.BIG_ENDIAN_LONGS.get(data, position) ^ removed[i & (WINDOW - 1)];
            // These groups are still there, so they don't change the ones behind them
            if (i == count) group ^= previous;
            if ((i - 14) < count) group ^= removed[(i + 2) & (WINDOW - 1)];
            for (int shift = 56; shift >= 0; shift -= 8) crc = append(crc, (int) (group >>> shift));
            position += 8;
        }
        return calculateSlowly(crc, data, position, end);
    }

    private static int calculateSlowly(int crc, byte @NotNull [] data, int start, int end) {
        for (int i = start; i < end; i++) crc = append(crc, data[i]);
        return crc;
    }

    /**
     * @param value Only the lowest 8 bits count.
     */
    private static int append(int crc, int value) {
        return ((crc << 8) & 0xFFFF) ^ TABLE[(crc >>> 8) ^ (value & 0xFF)];
    }

}
