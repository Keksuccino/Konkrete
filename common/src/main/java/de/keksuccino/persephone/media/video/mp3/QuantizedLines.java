package de.keksuccino.persephone.media.video.mp3;

import de.keksuccino.persephone.media.util.ByteAccess;
import de.keksuccino.persephone.media.video.audio.PacketBitReader;
import org.jetbrains.annotations.NotNull;

/**
 * Reads the quantized values of all lines of a granule, for one channel (table 6, sections 4.2.4 and 4.3.8). The values come out already raised to the power of 4/3, which is a part of the requantization
 * (section 4.3.9), because a table does that without any additional work.<br><br>
 *
 * The loops don't use the methods of the reader. A pair of values never needs more than 47 bits, so a single load of 8 bytes is enough for all of it, whatever the values are. The signs don't need any
 * branches, which would be mispredicted half of the time: the sign is a part of the index in the table with the powers.
 */
final class QuantizedLines {

    /** The largest value with all 13 extra bits. */
    private static final int MAX_VALUE = 15 + 8191;
    /** Values up to 15 need no extra bits. */
    private static final int LARGE_VALUE = 15;
    /** value ^ (4/3) for all possible values, only used for large ones. */
    private static final float[] POWERS = new float[MAX_VALUE + 1];
    /** The same for the values up to 15, with the negative number behind every positive one. */
    private static final float[] SIGNED_POWERS = new float[2 * (LARGE_VALUE + 1)];

    static {
        for (int value = 0; value < POWERS.length; value++) POWERS[value] = (float) (value * Math.cbrt(value));
        for (int value = 0; value <= LARGE_VALUE; value++) {
            SIGNED_POWERS[2 * value] = POWERS[value];
            // 0 has no sign bit, so the bit behind it belongs to something else and must not change it
            SIGNED_POWERS[(2 * value) + 1] = (value == 0) ? 0.0F : -POWERS[value];
        }
    }

    /** The values in the order of the frame. Only the ones before {@link #end} are valid, everything behind them is 0. */
    final float[] values = new float[FrameDecoder.GRANULE_SAMPLES];
    /** Behind the last line that isn't 0. */
    int end;

    /**
     * Reads all lines.
     *
     * @param reader At the first bit behind the scale factors.
     * @param dataEnd Position in the reader where the data of this channel ends.
     * @return False if the data is broken, so the values are only noise.
     */
    boolean read(@NotNull PacketBitReader reader, @NotNull GranuleInfo info, int dataEnd) {
        int position = reader.getPosition();
        int line = 0;
        for (int region = 0; region < 3; region++) {
            int regionEnd = info.regionEnds[region];
            if (line >= regionEnd) continue;
            int number = info.tables[region];
            HuffmanTable table = HuffmanTable.PAIRS[number];
            if (table != null) {
                position = readPairs(reader.data, position, dataEnd, table.entries, HuffmanTable.EXTRA_BITS[number], this.values, line, regionEnd);
            } else if (number == 0) {
                for (int i = line; i < regionEnd; i++) this.values[i] = 0.0F;
            } else {
                return false;
            }
            line = regionEnd;
        }
        if (position > dataEnd) return false;
        line = readQuads(reader.data, position, dataEnd, (info.secondQuadTable ? HuffmanTable.QUADS_B : HuffmanTable.QUADS_A).entries, this.values, line);
        while ((line > 0) && (this.values[line - 1] == 0.0F)) line--;
        this.end = line;
        return true;
    }

    /**
     * Reads a region with pairs of any size. It ends early when there is no data left.
     *
     * @param extraBits See {@link HuffmanTable#EXTRA_BITS}.
     * @return The position behind the last pair. It's larger than {@code dataEnd} if the data is broken.
     */
    private static int readPairs(byte @NotNull [] data, int position, int dataEnd, int @NotNull [] entries, int extraBits, float @NotNull [] values, int line, int regionEnd) {
        for (int i = line; (i < regionEnd) && (position <= dataEnd); i += 2) {
            long bits = (long) ByteAccess.BIG_ENDIAN_LONGS.get(data, position >>> 3) << (position & 7);
            int entry = entries[(int) (bits >>> (64 - HuffmanTable.ROOT_BITS))];
            if (entry < 0) {
                bits <<= HuffmanTable.ROOT_BITS;
                position += HuffmanTable.ROOT_BITS;
                int link = ~entry;
                entry = entries[(link >>> HuffmanTable.LINK_SHIFT) + (int) (bits >>> (64 - (link & 15)))];
            }
            int length = entry & HuffmanTable.LENGTH_MASK;
            bits <<= length;
            position += length;
            int first = (entry >>> HuffmanTable.FIRST_SHIFT) & 15;
            int second = entry >>> HuffmanTable.SECOND_SHIFT;
            if ((extraBits > 0) && ((first == LARGE_VALUE) || (second == LARGE_VALUE))) {
                position = readLargePair(bits, position, first, second, extraBits, values, i);
                continue;
            }
            values[i] = SIGNED_POWERS[(2 * first) + (int) (bits >>> 63)];
            int signBit = (first + LARGE_VALUE) >>> 4;
            bits <<= signBit;
            position += signBit;
            values[i + 1] = SIGNED_POWERS[(2 * second) + (int) (bits >>> 63)];
            position += (second + LARGE_VALUE) >>> 4;
        }
        return position;
    }

    /**
     * Reads the rest of a pair that has extra bits. For each of both values, they come before the sign.
     */
    private static int readLargePair(long bits, int position, int first, int second, int extraBits, float @NotNull [] values, int line) {
        int value = first;
        for (int i = 0; i < 2; i++) {
            if (value == LARGE_VALUE) {
                value += (int) (bits >>> (64 - extraBits));
                bits <<= extraBits;
                position += extraBits;
            }
            if (value == 0) {
                values[line + i] = 0.0F;
            } else {
                values[line + i] = (bits < 0L) ? -POWERS[value] : POWERS[value];
                bits <<= 1;
                position++;
            }
            value = second;
        }
        return position;
    }

    /**
     * Reads the groups of four values from -1 to 1, which go on until there is no data left. Some encoders end in the middle of a group, that one doesn't count.
     *
     * @return Behind the last line that got read. Everything from there on is 0.
     */
    private static int readQuads(byte @NotNull [] data, int position, int dataEnd, int @NotNull [] entries, float @NotNull [] values, int line) {
        int i = line;
        while ((position < dataEnd) && (i <= (values.length - 4))) {
            long bits = (long) ByteAccess.BIG_ENDIAN_LONGS.get(data, position >>> 3) << (position & 7);
            int entry = entries[(int) (bits >>> (64 - HuffmanTable.ROOT_BITS))];
            int length = entry & HuffmanTable.LENGTH_MASK;
            bits <<= length;
            position += length;
            int nonZero = entry >>> HuffmanTable.FIRST_SHIFT;
            position += Integer.bitCount(nonZero);
            if (position > dataEnd) break;
            for (int shift = 3; shift >= 0; shift--) {
                int value = (nonZero >>> shift) & 1;
                values[i++] = SIGNED_POWERS[(2 * value) + (int) (bits >>> 63)];
                bits <<= value;
            }
        }
        for (int rest = i; rest < values.length; rest++) values[rest] = 0.0F;
        return i;
    }

}
