package de.keksuccino.persephone.file.brotli;

import de.keksuccino.persephone.media.util.ByteAccess;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.io.InputStream;

/**
 * Decompresses the Brotli format (RFC 7932). The caller has to know the size of the result, so it can get written to its final place right away.<br><br>
 *
 * A stream consists of parts with their own prefix codes. The data of a part is a list of commands: each one inserts some new bytes (literals), and then copies bytes that already came before. If the distance of a copy
 * leads to a place in front of the start, it means a word of the {@link BrotliDictionary}.
 */
@ApiStatus.Internal
public final class BrotliDecoder {

    private static final int COMMAND_COUNT = 704;
    private static final int MIN_COPY = 2;
    /** For every group of 64 commands, the first codes for the lengths of the literals and of the copy. */
    private static final byte[] INSERT_CODES = {0, 0, 0, 0, 8, 8, 0, 16, 8, 16, 16};
    private static final byte[] COPY_CODES = {0, 8, 0, 8, 0, 8, 16, 0, 16, 8, 16};
    private static final byte[] INSERT_EXTRA_BITS = {0, 0, 0, 0, 0, 0, 1, 1, 2, 2, 3, 3, 4, 4, 5, 5, 6, 7, 8, 9, 10, 12, 14, 24};
    private static final byte[] COPY_EXTRA_BITS = {0, 0, 0, 0, 0, 0, 0, 0, 1, 1, 2, 2, 3, 3, 4, 4, 5, 5, 6, 7, 8, 9, 10, 24};
    /** What every command does, see {@link #createCommands()}. */
    private static final long[] COMMANDS = createCommands();
    private static final int INSERT_BITS_SHIFT = 16;
    private static final int COPY_SHIFT = 24;
    private static final int COPY_BITS_SHIFT = 40;
    private static final int CONTEXT_SHIFT = 48;
    /** Marks commands that use the last distance again. */
    private static final long SAME_DISTANCE = 1L << 56;

    /** The first codes for distances mean one of the last distances, or one that is a bit different. */
    private static final int RECENT_DISTANCES = 16;
    private static final byte[] DISTANCE_CHANGES = {0, 0, 0, 0, -1, 1, -2, 2, -3, 3, -1, 1, -2, 2, -3, 3};
    /** Longer copies are faster with {@link System#arraycopy}. */
    private static final int MAX_SHORT_COPY = 64;

    private final BitInput in;
    private final byte[] out;
    /** How many bytes are finished. */
    private int position;
    /** The largest distance that isn't a word of the dictionary. */
    private int windowSize;
    /** The last four distances, the newest one first. */
    private int distance1 = 4;
    private int distance2 = 11;
    private int distance3 = 15;
    private int distance4 = 16;

    private final BlockSwitch literalBlocks = new BlockSwitch();
    private final BlockSwitch commandBlocks = new BlockSwitch();
    private final BlockSwitch distanceBlocks = new BlockSwitch();
    private final ContextMap literalContexts = new ContextMap();
    private final ContextMap distanceContexts = new ContextMap();
    private final PrefixCodes literalCodes = new PrefixCodes();
    private final PrefixCodes commandCodes = new PrefixCodes();
    private final PrefixCodes distanceCodes = new PrefixCodes();
    private final byte[] literalModes = new byte[256];
    /** Most fonts only need it for a few words, or never. */
    @Nullable
    private BrotliDictionary dictionary;

    private BrotliDecoder(@NotNull InputStream in, int size) {
        this.in = new BitInput(in);
        this.out = new byte[size];
    }

    /**
     * Decompresses a complete stream. Reads ahead, so nothing that comes after the compressed data can be read from the stream anymore. The caller has to close it.
     *
     * @param size how many bytes the result has. They get reserved in the memory right away, so check sizes that come from a file first.
     * @throws IOException if the data is broken or cut off, or if the result has another size
     */
    public static byte @NotNull [] decode(@NotNull InputStream in, int size) throws IOException {
        BrotliDecoder decoder = new BrotliDecoder(in, size);
        decoder.decode();
        return decoder.out;
    }

    /**
     * @return for every command the smallest number of literals (16 bits), how many bits get added to it (8 bits), the same for the length of the copy, and the context for the distance (8 bits)
     */
    private static long @NotNull [] createCommands() {
        int[] insertLengths = createLengths(0, INSERT_EXTRA_BITS);
        int[] copyLengths = createLengths(MIN_COPY, COPY_EXTRA_BITS);
        long[] commands = new long[COMMAND_COUNT];
        for (int i = 0; i < COMMAND_COUNT; i++) {
            int insertCode = INSERT_CODES[i >> 6] + ((i >> 3) & 7);
            int copyCode = COPY_CODES[i >> 6] + (i & 7);
            long context = Math.min(copyLengths[copyCode] - MIN_COPY, ContextMap.DISTANCE_CONTEXTS - 1);
            commands[i] = insertLengths[insertCode] | ((long) INSERT_EXTRA_BITS[insertCode] << INSERT_BITS_SHIFT) | ((long) copyLengths[copyCode] << COPY_SHIFT) | ((long) COPY_EXTRA_BITS[copyCode] << COPY_BITS_SHIFT)
                    | (context << CONTEXT_SHIFT) | ((i < 128) ? SAME_DISTANCE : 0L);
        }
        return commands;
    }

    private static int @NotNull [] createLengths(int first, byte[] extraBits) {
        int[] lengths = new int[extraBits.length];
        for (int i = 0; i < lengths.length; i++) {
            lengths[i] = first;
            first += 1 << extraBits[i];
        }
        return lengths;
    }

    private void decode() throws IOException {
        this.windowSize = (1 << this.readWindowBits()) - 16;
        boolean last;
        do {
            last = this.in.readFlag();
            // The last part can be empty
            if (last && this.in.readFlag()) break;
            this.decodePart(last);
        } while (!last);
        this.in.finish();
        if (this.position != this.out.length) throw new IOException("The Brotli stream has less data than it should");
    }

    private int readWindowBits() throws IOException {
        if (!this.in.readFlag()) return 16;
        int bits = this.in.read(3);
        if (bits != 0) return 17 + bits;
        bits = this.in.read(3);
        // 1 is for windows that are larger than the standard allows
        if (bits == 1) throw new IOException("The Brotli stream has an unknown window size");
        return (bits == 0) ? 17 : (8 + bits);
    }

    private void decodePart(boolean last) throws IOException {
        int sizeDigits = this.in.read(2) + 4;
        if (sizeDigits == 7) {
            this.skipMetadata();
            return;
        }
        int size = 0;
        for (int i = 0; i < sizeDigits; i++) {
            int digit = this.in.read(4);
            if ((digit == 0) && (i == (sizeDigits - 1)) && (i >= 4)) throw createException();
            size |= digit << (i * 4);
        }
        size++;
        if (size > (this.out.length - this.position)) throw createSizeException();
        if (!last && this.in.readFlag()) {
            this.in.alignToByte();
            this.in.readBytes(this.out, this.position, size);
            this.position += size;
            return;
        }
        this.literalBlocks.begin(this.in);
        this.commandBlocks.begin(this.in);
        this.distanceBlocks.begin(this.in);
        int suffixBits = this.in.read(2);
        int directDistances = this.in.read(4) << suffixBits;
        for (int i = 0; i < this.literalBlocks.typeCount; i++) {
            this.literalModes[i] = (byte) this.in.read(2);
        }
        this.literalContexts.read(this.in, this.literalBlocks.typeCount, ContextMap.LITERAL_CONTEXTS);
        this.distanceContexts.read(this.in, this.distanceBlocks.typeCount, ContextMap.DISTANCE_CONTEXTS);
        this.literalCodes.read(this.in, this.literalContexts.codeCount, 256);
        this.commandCodes.read(this.in, this.commandBlocks.typeCount, COMMAND_COUNT);
        this.distanceCodes.read(this.in, this.distanceContexts.codeCount, RECENT_DISTANCES + directDistances + (48 << suffixBits));
        this.literalContexts.link(this.literalCodes);
        this.distanceContexts.link(this.distanceCodes);
        this.decodeCommands(this.position + size, suffixBits, directDistances);
    }

    /**
     * Metadata is for programs that know what it means, and doesn't belong to the result.
     */
    private void skipMetadata() throws IOException {
        if (this.in.readFlag()) throw createException();
        int sizeBytes = this.in.read(2);
        int size = 0;
        for (int i = 0; i < sizeBytes; i++) {
            int part = this.in.read(8);
            if ((part == 0) && (i == (sizeBytes - 1)) && (i > 0)) throw createException();
            size |= part << (i * 8);
        }
        this.in.alignToByte();
        if (sizeBytes > 0) this.in.skipBytes(size + 1);
    }

    /**
     * Nearly all the time gets spent here. That's why the current bits are in local variables, which makes it much faster than using the fields of {@link BitInput}. The code for loading bits and for reading a symbol is the same as in
     * {@link BitInput#load()} and {@link PrefixCodes#decode}. It's here several times, because Java can't change local variables in another method.
     *
     * @param end where the part ends in the result
     */
    private void decodeCommands(int end, int suffixBits, int directDistances) throws IOException {
        BitInput in = this.in;
        byte[] data = in.data;
        byte[] out = this.out;
        int[] literalTable = this.literalCodes.table;
        int[] commandTable = this.commandCodes.table;
        int[] distanceTable = this.distanceCodes.table;
        int[] literalStarts = this.literalContexts.tables;
        int[] distanceStarts = this.distanceContexts.tables;
        int commandStart = this.commandCodes.starts[0];
        int literalContext = 0;
        int literalMode = this.literalModes[0] * ContextMap.MODE_SIZE;
        boolean uniformLiterals = this.literalContexts.isUniform(0, ContextMap.LITERAL_CONTEXTS);
        int commandsLeft = this.commandBlocks.remaining;
        int literalsLeft = this.literalBlocks.remaining;
        int distancesLeft = this.distanceBlocks.remaining;
        int position = this.position;
        long bits = in.bits;
        int count = in.count;
        int next = in.position;
        while (position < end) {
            if (commandsLeft == 0) {
                in.bits = bits;
                in.count = count;
                in.position = next;
                this.commandBlocks.next(in);
                bits = in.bits;
                count = in.count;
                next = in.position;
                commandsLeft = this.commandBlocks.remaining;
                commandStart = this.commandCodes.starts[this.commandBlocks.type];
            }
            commandsLeft--;
            if (next > in.limit) {
                in.position = next;
                in.fill();
                next = in.position;
            }
            bits |= (long) ByteAccess.LONGS.get(data, next) << count;
            next += (63 - count) >> 3;
            count |= 56;
            int entry = commandTable[commandStart + ((int) bits & PrefixCodes.ROOT_MASK)];
            if ((entry & PrefixCodes.LINK) != 0) {
                bits >>>= PrefixCodes.ROOT_BITS;
                count -= PrefixCodes.ROOT_BITS;
                entry = commandTable[(entry >>> PrefixCodes.VALUE_SHIFT) + ((int) bits & ((1 << (entry & 0xF)) - 1))];
            }
            bits >>>= entry;
            count -= entry & 0xF;
            long command = COMMANDS[entry >>> PrefixCodes.VALUE_SHIFT];
            int insertBits = (int) (command >>> INSERT_BITS_SHIFT) & 0xFF;
            int insertLength = ((int) command & 0xFFFF) + ((int) bits & ((1 << insertBits) - 1));
            bits >>>= insertBits;
            count -= insertBits;
            if (count < 24) {
                bits |= (long) ByteAccess.LONGS.get(data, next) << count;
                next += (63 - count) >> 3;
                count |= 56;
            }
            int copyBits = (int) (command >>> COPY_BITS_SHIFT) & 0xFF;
            int copyLength = ((int) (command >>> COPY_SHIFT) & 0xFFFF) + ((int) bits & ((1 << copyBits) - 1));
            bits >>>= copyBits;
            count -= copyBits;

            if (insertLength > (end - position)) throw createSizeException();
            while (insertLength > 0) {
                if (literalsLeft == 0) {
                    in.bits = bits;
                    in.count = count;
                    in.position = next;
                    this.literalBlocks.next(in);
                    bits = in.bits;
                    count = in.count;
                    next = in.position;
                    literalsLeft = this.literalBlocks.remaining;
                    literalContext = this.literalBlocks.type * ContextMap.LITERAL_CONTEXTS;
                    literalMode = this.literalModes[this.literalBlocks.type] * ContextMap.MODE_SIZE;
                    uniformLiterals = this.literalContexts.isUniform(this.literalBlocks.type, ContextMap.LITERAL_CONTEXTS);
                }
                int run = Math.min(insertLength, literalsLeft);
                insertLength -= run;
                literalsLeft -= run;
                int runEnd = position + run;
                int start = literalStarts[literalContext];
                int last = (position > 0) ? (out[position - 1] & 0xFF) : 0;
                int beforeLast = (position > 1) ? (out[position - 2] & 0xFF) : 0;
                while (position < runEnd) {
                    // Loading for every literal is faster than checking if it's necessary
                    if (next > in.limit) {
                        in.position = next;
                        in.fill();
                        next = in.position;
                    }
                    bits |= (long) ByteAccess.LONGS.get(data, next) << count;
                    next += (63 - count) >> 3;
                    count |= 56;
                    if (!uniformLiterals) start = literalStarts[literalContext + (ContextMap.LITERAL_CONTEXT_TABLE[literalMode + last] | ContextMap.LITERAL_CONTEXT_TABLE[literalMode + 256 + beforeLast])];
                    entry = literalTable[start + ((int) bits & PrefixCodes.ROOT_MASK)];
                    if ((entry & PrefixCodes.LINK) != 0) {
                        bits >>>= PrefixCodes.ROOT_BITS;
                        count -= PrefixCodes.ROOT_BITS;
                        entry = literalTable[(entry >>> PrefixCodes.VALUE_SHIFT) + ((int) bits & ((1 << (entry & 0xF)) - 1))];
                    }
                    bits >>>= entry;
                    count -= entry & 0xF;
                    beforeLast = last;
                    last = entry >>> PrefixCodes.VALUE_SHIFT;
                    out[position++] = (byte) last;
                }
            }
            // The last command doesn't have to copy anything
            if (position == end) break;

            int distance = this.distance1;
            boolean newDistance = false;
            if ((command & SAME_DISTANCE) == 0L) {
                if (distancesLeft == 0) {
                    in.bits = bits;
                    in.count = count;
                    in.position = next;
                    this.distanceBlocks.next(in);
                    bits = in.bits;
                    count = in.count;
                    next = in.position;
                    distancesLeft = this.distanceBlocks.remaining;
                }
                distancesLeft--;
                if (count < 39) {
                    if (next > in.limit) {
                        in.position = next;
                        in.fill();
                        next = in.position;
                    }
                    bits |= (long) ByteAccess.LONGS.get(data, next) << count;
                    next += (63 - count) >> 3;
                    count |= 56;
                }
                entry = distanceTable[distanceStarts[(this.distanceBlocks.type * ContextMap.DISTANCE_CONTEXTS) + (int) ((command >>> CONTEXT_SHIFT) & 3L)] + ((int) bits & PrefixCodes.ROOT_MASK)];
                if ((entry & PrefixCodes.LINK) != 0) {
                    bits >>>= PrefixCodes.ROOT_BITS;
                    count -= PrefixCodes.ROOT_BITS;
                    entry = distanceTable[(entry >>> PrefixCodes.VALUE_SHIFT) + ((int) bits & ((1 << (entry & 0xF)) - 1))];
                }
                bits >>>= entry;
                count -= entry & 0xF;
                int symbol = entry >>> PrefixCodes.VALUE_SHIFT;
                newDistance = symbol != 0;
                if (symbol < RECENT_DISTANCES) {
                    distance = this.getRecentDistance(symbol);
                } else {
                    symbol -= RECENT_DISTANCES;
                    if (symbol < directDistances) {
                        distance = symbol + 1;
                    } else {
                        symbol -= directDistances;
                        int extraBits = 1 + (symbol >> (suffixBits + 1));
                        int prefix = symbol >> suffixBits;
                        int offset = ((2 + (prefix & 1)) << extraBits) - 4 + ((int) bits & ((1 << extraBits) - 1));
                        bits >>>= extraBits;
                        count -= extraBits;
                        distance = (offset << suffixBits) + (symbol & ((1 << suffixBits) - 1)) + directDistances + 1;
                    }
                }
            }
            int maxDistance = Math.min(position, this.windowSize);
            if (distance > maxDistance) {
                position += this.writeWord(copyLength, distance - maxDistance - 1, position, end);
                continue;
            }
            if (newDistance) {
                this.distance4 = this.distance3;
                this.distance3 = this.distance2;
                this.distance2 = this.distance1;
                this.distance1 = distance;
            }
            if (copyLength > (end - position)) throw createSizeException();
            copy(out, position, distance, copyLength);
            position += copyLength;
        }
        in.bits = bits;
        in.count = count;
        in.position = next;
        this.position = position;
    }

    private int getRecentDistance(int symbol) throws IOException {
        int distance = switch (symbol) {
            case 0, 4, 5, 6, 7, 8, 9 -> this.distance1;
            case 2 -> this.distance3;
            case 3 -> this.distance4;
            default -> this.distance2;
        };
        distance += DISTANCE_CHANGES[symbol];
        if (distance <= 0) throw createException();
        return distance;
    }

    private int writeWord(int length, int id, int position, int end) throws IOException {
        if ((length < BrotliDictionary.MIN_LENGTH) || (length > BrotliDictionary.MAX_LENGTH)) throw createException();
        if (this.dictionary == null) this.dictionary = BrotliDictionary.load();
        return this.dictionary.write(length, id, this.out, position, end);
    }

    /**
     * Repeats bytes that came before. With a distance smaller than the length, the new bytes repeat themselves too.
     */
    private static void copy(byte[] data, int position, int distance, int length) {
        int source = position - distance;
        if ((length > MAX_SHORT_COPY) && (distance >= length)) {
            System.arraycopy(data, source, data, position, length);
            return;
        }
        int end = position + length;
        if ((distance >= 8) && (end <= (data.length - 8))) {
            // Also writes up to 7 bytes behind the end, but what comes next replaces them
            do {
                ByteAccess.LONGS.set(data, position, (long) ByteAccess.LONGS.get(data, source));
                position += 8;
                source += 8;
            } while (position < end);
            return;
        }
        while (position < end) {
            data[position++] = data[source++];
        }
    }

    @NotNull
    private static IOException createException() {
        return new IOException("The Brotli stream is broken");
    }

    @NotNull
    private static IOException createSizeException() {
        return new IOException("The Brotli stream has more data than it should");
    }

}
