package de.keksuccino.persephone.file.brotli;

import org.jetbrains.annotations.NotNull;
import java.io.IOException;
import java.util.Arrays;

/**
 * Several prefix codes for the same kind of symbols, as lookup tables that are behind one another in the same array.<br><br>
 *
 * The next {@value #ROOT_BITS} bits of the stream are the index in the table of a code. The entry has the symbol in its upper bits and the length of its code in the lowest 6 bits. Symbols with longer
 * codes have a second table, and all entries that lead to it have {@link #LINK} set. Their upper bits are the position of the second table, and the lowest ones how many more bits are its
 * index.<br><br>
 *
 * Lengths only go up to 15, so 2 of their 6 bits are always 0. Never use them for something else, because {@link BrotliDecoder} shifts by the complete entry, and Java takes the distance from its
 * lowest 6 bits.
 */
final class PrefixCodes {

    static final int ROOT_BITS = 9;
    static final int ROOT_MASK = (1 << ROOT_BITS) - 1;
    static final int LINK = 0x80;
    static final int VALUE_SHIFT = 8;

    private static final int MAX_LENGTH = 15;
    /** In which order the lengths of the codes for the code lengths are stored. */
    private static final byte[] LENGTH_ORDER = {1, 2, 3, 4, 0, 5, 17, 6, 16, 7, 8, 9, 10, 11, 12, 13, 14, 15};
    private static final int REPEAT_PREVIOUS = 16;
    private static final int DEFAULT_PREVIOUS = 8;
    /** The fixed code for the lengths in {@link #LENGTH_ORDER}, by the next 4 bits: the length in the upper 4 bits, and how many bits it needs in the lower ones. */
    private static final byte[] LENGTH_CODE = {0x02, 0x42, 0x32, 0x23, 0x02, 0x42, 0x32, 0x14, 0x02, 0x42, 0x32, 0x23, 0x02, 0x42, 0x32, 0x54};

    int[] table = new int[0];
    /** Where the table of every code starts. */
    int[] starts = new int[0];
    private int size;
    private byte[] lengths = new byte[0];
    private int[] sortedSymbols = new int[0];
    private final int[] lengthCounts = new int[MAX_LENGTH + 1];
    private final int[] offsets = new int[MAX_LENGTH + 2];
    private final int[] codeLengthTable = new int[32];

    /**
     * Replaces all codes with new ones from the stream.
     *
     * @param alphabetSize how many symbols there are
     */
    void read(@NotNull BitInput in, int codeCount, int alphabetSize) throws IOException {
        this.size = 0;
        if (this.starts.length < codeCount) this.starts = new int[codeCount];
        if (this.lengths.length < alphabetSize) {
            this.lengths = new byte[alphabetSize];
            this.sortedSymbols = new int[alphabetSize];
        }
        if (this.table.length < (codeCount << ROOT_BITS)) this.table = new int[(codeCount << ROOT_BITS) * 3 / 2];
        for (int i = 0; i < codeCount; i++) {
            this.starts[i] = this.size;
            this.readCode(in, alphabetSize);
        }
    }

    /**
     * Reads the next symbol of the stream with one of the codes.
     */
    int decode(@NotNull BitInput in, int code) throws IOException {
        if (in.count < MAX_LENGTH) in.load();
        int entry = this.table[this.starts[code] + ((int) in.bits & ROOT_MASK)];
        if ((entry & LINK) != 0) {
            in.skip(ROOT_BITS);
            entry = this.table[(entry >>> VALUE_SHIFT) + ((int) in.bits & ((1 << (entry & 0xF)) - 1))];
        }
        in.skip(entry & 0xF);
        return entry >>> VALUE_SHIFT;
    }

    private void readCode(@NotNull BitInput in, int alphabetSize) throws IOException {
        Arrays.fill(this.lengths, 0, alphabetSize, (byte) 0);
        Arrays.fill(this.lengthCounts, 0);
        int skipped = in.read(2);
        if (skipped == 1) {
            this.readSimpleCode(in, alphabetSize);
        } else {
            this.readCodeLengths(in, skipped, alphabetSize);
        }
    }

    // ---------------------------------------- Lengths ----------------------------------------

    /**
     * A code with up to 4 symbols, which are simply in the stream.
     */
    private void readSimpleCode(@NotNull BitInput in, int alphabetSize) throws IOException {
        int symbolBits = 32 - Integer.numberOfLeadingZeros(alphabetSize - 1);
        int count = in.read(2) + 1;
        int[] symbols = new int[count];
        for (int i = 0; i < count; i++) {
            symbols[i] = in.read(symbolBits);
            if (symbols[i] >= alphabetSize) throw createException();
            for (int j = 0; j < i; j++) {
                if (symbols[i] == symbols[j]) throw createException();
            }
        }
        if (count == 1) {
            this.addSingleSymbol(symbols[0]);
            return;
        }
        boolean uneven = (count == 3) || ((count == 4) && in.readFlag());
        for (int i = 0; i < count; i++) {
            int length = uneven ? Math.min(i + 1, count - 1) : (count / 2);
            this.lengths[symbols[i]] = (byte) length;
            this.lengthCounts[length]++;
        }
        this.addTable(alphabetSize);
    }

    /**
     * A code where the stream contains the length for every symbol, which are compressed with another prefix code.
     */
    private void readCodeLengths(@NotNull BitInput in, int skipped, int alphabetSize) throws IOException {
        this.readCodeLengthTable(in, skipped);
        // Counts down to 0 when the code is complete
        int space = 1 << MAX_LENGTH;
        int symbol = 0;
        int previous = DEFAULT_PREVIOUS;
        int repeatSymbol = 0;
        int repeats = 0;
        while ((symbol < alphabetSize) && (space > 0)) {
            if (in.count < 8) in.load();
            int entry = this.codeLengthTable[(int) in.bits & 31];
            in.skip(entry & 0xF);
            int length = entry >>> VALUE_SHIFT;
            if (length < REPEAT_PREVIOUS) {
                repeats = 0;
                this.lengths[symbol++] = (byte) length;
                if (length == 0) continue;
                this.lengthCounts[length]++;
                previous = length;
                space -= (1 << MAX_LENGTH) >> length;
                continue;
            }
            if (length != repeatSymbol) repeats = 0;
            repeatSymbol = length;
            // Several repetitions behind one another are the digits of a single, larger number
            int extraBits = length - 14;
            int before = repeats;
            if (repeats > 0) repeats = (repeats - 2) << extraBits;
            repeats += in.read(extraBits) + 3;
            int added = repeats - before;
            if (added > (alphabetSize - symbol)) throw createException();
            if (length == REPEAT_PREVIOUS) {
                Arrays.fill(this.lengths, symbol, symbol + added, (byte) previous);
                this.lengthCounts[previous] += added;
                space -= added * ((1 << MAX_LENGTH) >> previous);
            }
            symbol += added;
        }
        if (space != 0) throw createException();
        this.addTable(alphabetSize);
    }

    /**
     * Reads the code for the lengths, which has up to 18 symbols and up to 5 bits.
     */
    private void readCodeLengthTable(@NotNull BitInput in, int skipped) throws IOException {
        byte[] codeLengths = new byte[LENGTH_ORDER.length];
        int space = 32;
        int count = 0;
        for (int i = skipped; (i < LENGTH_ORDER.length) && (space > 0); i++) {
            if (in.count < 4) in.load();
            int entry = LENGTH_CODE[(int) in.bits & 15];
            in.skip(entry & 0xF);
            int length = entry >>> 4;
            if (length == 0) continue;
            codeLengths[LENGTH_ORDER[i]] = (byte) length;
            space -= 32 >> length;
            count++;
        }
        if ((space != 0) && (count != 1)) throw createException();
        int code = 0;
        for (int length = 1; length <= 5; length++) {
            for (int symbol = 0; symbol < codeLengths.length; symbol++) {
                if (codeLengths[symbol] != length) continue;
                // A single symbol needs no bits
                if (count == 1) {
                    Arrays.fill(this.codeLengthTable, symbol << VALUE_SHIFT);
                    return;
                }
                fill(this.codeLengthTable, 0, 32, reverse(code++, length), 1 << length, (symbol << VALUE_SHIFT) | length);
            }
            code <<= 1;
        }
    }

    // ---------------------------------------- Tables ----------------------------------------

    /**
     * Adds a code that always has the same symbol, without reading any bits.
     */
    private void addSingleSymbol(int symbol) {
        this.reserve(1 << ROOT_BITS);
        Arrays.fill(this.table, this.size, this.size + (1 << ROOT_BITS), symbol << VALUE_SHIFT);
        this.size += 1 << ROOT_BITS;
    }

    /**
     * Adds the table for the current lengths. They have to be complete, so every sequence of bits is the code of a symbol.
     */
    private void addTable(int alphabetSize) {
        int symbolCount = this.sortSymbols(alphabetSize);
        int root = this.size;
        this.reserve(1 << ROOT_BITS);
        this.size += 1 << ROOT_BITS;
        int code = 0;
        int length = 1;
        int left = this.lengthCounts[1];
        // The first bits of the codes that share the current second table
        int prefix = -1;
        int start = 0;
        int indexBits = 0;
        for (int i = 0; i < symbolCount; i++) {
            while (left == 0) {
                left = this.lengthCounts[++length];
                code <<= 1;
            }
            int entry = this.sortedSymbols[i] << VALUE_SHIFT;
            int reversed = reverse(code, length);
            if (length <= ROOT_BITS) {
                fill(this.table, root, 1 << ROOT_BITS, reversed, 1 << length, entry | length);
            } else {
                if ((reversed & ROOT_MASK) != prefix) {
                    prefix = reversed & ROOT_MASK;
                    indexBits = this.findIndexBits(length, left);
                    start = this.size;
                    this.reserve(1 << indexBits);
                    this.size += 1 << indexBits;
                    this.table[root + prefix] = (start << VALUE_SHIFT) | LINK | indexBits;
                }
                fill(this.table, start, 1 << indexBits, reversed >>> ROOT_BITS, 1 << (length - ROOT_BITS), entry | (length - ROOT_BITS));
            }
            code++;
            left--;
        }
    }

    /**
     * Sorts the symbols by the length of their code, and symbols with the same length by their number.
     */
    private int sortSymbols(int alphabetSize) {
        this.offsets[1] = 0;
        for (int length = 1; length <= MAX_LENGTH; length++) {
            this.offsets[length + 1] = this.offsets[length] + this.lengthCounts[length];
        }
        int count = this.offsets[MAX_LENGTH + 1];
        for (int symbol = 0; symbol < alphabetSize; symbol++) {
            int length = this.lengths[symbol];
            if (length != 0) this.sortedSymbols[this.offsets[length]++] = symbol;
        }
        return count;
    }

    /**
     * Finds out how many bits the index of a second table needs. The codes in it have the length of the first one or a longer one.
     *
     * @param length the length of the first code
     * @param left how many codes with this length are left, including the first one
     */
    private int findIndexBits(int length, int left) {
        int space = (1 << (length - ROOT_BITS)) - left;
        while (space > 0) {
            space = (space << 1) - this.lengthCounts[++length];
        }
        return length - ROOT_BITS;
    }

    private void reserve(int entries) {
        if ((this.size + entries) > this.table.length) this.table = Arrays.copyOf(this.table, Math.max(this.size + entries, this.table.length * 2));
    }

    /**
     * Writes an entry to every place whose lowest bits are its code.
     */
    private static void fill(int[] table, int start, int size, int first, int step, int entry) {
        for (int i = start + first; i < (start + size); i += step) {
            table[i] = entry;
        }
    }

    /**
     * Codes start with their highest bit, but the stream starts with the lowest one.
     */
    private static int reverse(int code, int length) {
        return Integer.reverse(code) >>> (32 - length);
    }

    @NotNull
    private static IOException createException() {
        return new IOException("The Brotli stream has a broken prefix code");
    }

}
