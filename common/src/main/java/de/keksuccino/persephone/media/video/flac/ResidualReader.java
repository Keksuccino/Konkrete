package de.keksuccino.persephone.media.video.flac;

import de.keksuccino.persephone.media.util.ByteAccess;
import de.keksuccino.persephone.media.video.audio.PacketBitReader;
import org.jetbrains.annotations.NotNull;
import java.util.Arrays;

/**
 * Reads the residual of a subframe: the difference between the samples and what the predictor makes out of the ones before them (section 9.2.7). That's nearly all of the data of a FLAC track.<br><br>
 *
 * The values are split into partitions, and every partition has its own parameter k. A value v is first turned into an unsigned number ("folded"): 2 * v if it isn't negative, otherwise -2 * v - 1. The
 * upper part of that, without the lowest k bits, is stored as that many zeros followed by a 1. The k bits follow behind it. So small values only need a few bits, and k is chosen to fit to the usual
 * size of the values. Partitions that don't get smaller by this have a special parameter, the escape code, and store their values as normal signed numbers.
 */
final class ResidualReader {

    /** The largest parameters for which four and two values nearly always fit into the 56 or more bits that the fast loops have. */
    private static final int MAX_PARAMETER_FOR_FOUR = 10;
    private static final int MAX_PARAMETER_FOR_TWO = 23;

    private ResidualReader() {
    }

    /**
     * Reads the residual.
     *
     * @param output Gets the values. The first ones, as many as the order, don't change, because these samples aren't predicted.
     * @param order How many samples the predictor needs.
     * @return False if the data is broken.
     */
    static boolean read(@NotNull PacketBitReader reader, int @NotNull [] output, int order, int blockSize) {
        int method = reader.read(2);
        int partitionOrder = reader.read(4);
        int partitionSize = blockSize >> partitionOrder;
        // The two methods only differ in the size of the parameters
        if ((method > 1) || ((partitionSize << partitionOrder) != blockSize) || (partitionSize < order)) return false;
        int parameterBits = 4 + method;
        int escapeCode = (1 << parameterBits) - 1;
        int start = order;
        for (int end = partitionSize; end <= blockSize; end += partitionSize) {
            int parameter = reader.read(parameterBits);
            if (parameter == escapeCode) {
                readEscaped(reader, output, start, end);
            } else {
                readFolded(reader, output, start, end, parameter);
            }
            if (reader.isExhausted()) return false;
            start = end;
        }
        return true;
    }

    /**
     * Section 9.2.7.1.
     */
    private static void readEscaped(@NotNull PacketBitReader reader, int @NotNull [] output, int start, int end) {
        int bits = reader.read(5);
        if (bits == 0) {
            Arrays.fill(output, start, end, 0);
        } else {
            for (int i = start; i < end; i++) output[i] = reader.readSigned(bits);
        }
    }

    /**
     * Reads the values of a partition (section 9.2.7.2). The fast loops need all bits of several values at once. If they aren't there, because a value has a lot of zeros, the next one gets read in the
     * normal way.
     */
    private static void readFolded(@NotNull PacketBitReader reader, int @NotNull [] output, int start, int end, int parameter) {
        int i = start;
        while (i < end) {
            if (parameter <= MAX_PARAMETER_FOR_FOUR) {
                i = readFours(reader, output, i, end, parameter);
            } else if (parameter <= MAX_PARAMETER_FOR_TWO) {
                i = readPairs(reader, output, i, end, parameter);
            }
            if (i == end) return;
            output[i++] = unfold((reader.readUnary() << parameter) | reader.read(parameter));
            // Without this, broken files would need a lot of time for a partition that isn't there
            if (reader.isExhausted()) return;
        }
    }

    /**
     * Reads four values at a time as long as that works.
     *
     * @return Index of the first value that didn't get read. The reader is in front of it.
     */
    private static int readFours(@NotNull PacketBitReader reader, int @NotNull [] output, int start, int end, int parameter) {
        byte[] data = reader.data;
        int size = reader.size;
        int position = reader.getPosition();
        int next = position >>> 3;
        if (next > size) return start;
        // The next bits of the packet, starting with the highest bit. The bits behind the first "count" ones are correct too or 0
        long bits = (long) ByteAccess.BIG_ENDIAN_LONGS.get(data, next) << (position & 7);
        int count = 56 - (position & 7);
        next += 7;
        int partSize = parameter + 1;
        int partShift = 64 - partSize;
        int i = start;
        for (; (i < (end - 3)) && (next <= size); i += 4) {
            // Fills it up to 56 to 63 bits. The ones that don't fit completely get loaded again the next time, which puts the same bits to the same place
            long rest = bits | ((long) ByteAccess.BIG_ENDIAN_LONGS.get(data, next) >>> count);
            // Every value has some zeros, and then a part with its 1 and the lowest bits. That 1 is above them, so it counts like one more zero
            int zeros0 = Long.numberOfLeadingZeros(rest);
            rest <<= zeros0;
            output[i] = unfold(((zeros0 - 1) << parameter) + (int) (rest >>> partShift));
            rest <<= partSize;
            int zeros1 = Long.numberOfLeadingZeros(rest);
            rest <<= zeros1;
            output[i + 1] = unfold(((zeros1 - 1) << parameter) + (int) (rest >>> partShift));
            rest <<= partSize;
            int zeros2 = Long.numberOfLeadingZeros(rest);
            rest <<= zeros2;
            output[i + 2] = unfold(((zeros2 - 1) << parameter) + (int) (rest >>> partShift));
            rest <<= partSize;
            int zeros3 = Long.numberOfLeadingZeros(rest);
            rest <<= zeros3;
            output[i + 3] = unfold(((zeros3 - 1) << parameter) + (int) (rest >>> partShift));
            rest <<= partSize;
            int restCount = (count | 56) - (zeros0 + zeros1 + zeros2 + zeros3 + (4 * partSize));
            // Not all of the bits were there, so the values are wrong and get read again
            if (restCount < 0) break;
            next += (63 - count) >>> 3;
            bits = rest;
            count = restCount;
        }
        reader.setPosition((next * 8) - count);
        return i;
    }

    /**
     * The same for two values at a time.
     */
    private static int readPairs(@NotNull PacketBitReader reader, int @NotNull [] output, int start, int end, int parameter) {
        byte[] data = reader.data;
        int size = reader.size;
        int position = reader.getPosition();
        int next = position >>> 3;
        if (next > size) return start;
        long bits = (long) ByteAccess.BIG_ENDIAN_LONGS.get(data, next) << (position & 7);
        int count = 56 - (position & 7);
        next += 7;
        int partSize = parameter + 1;
        int partShift = 64 - partSize;
        int i = start;
        for (; (i < (end - 1)) && (next <= size); i += 2) {
            long rest = bits | ((long) ByteAccess.BIG_ENDIAN_LONGS.get(data, next) >>> count);
            int zeros0 = Long.numberOfLeadingZeros(rest);
            rest <<= zeros0;
            output[i] = unfold(((zeros0 - 1) << parameter) + (int) (rest >>> partShift));
            rest <<= partSize;
            int zeros1 = Long.numberOfLeadingZeros(rest);
            rest <<= zeros1;
            output[i + 1] = unfold(((zeros1 - 1) << parameter) + (int) (rest >>> partShift));
            rest <<= partSize;
            int restCount = (count | 56) - (zeros0 + zeros1 + (2 * partSize));
            if (restCount < 0) break;
            next += (63 - count) >>> 3;
            bits = rest;
            count = restCount;
        }
        reader.setPosition((next * 8) - count);
        return i;
    }

    private static int unfold(int value) {
        return (value >>> 1) ^ -(value & 1);
    }

}
