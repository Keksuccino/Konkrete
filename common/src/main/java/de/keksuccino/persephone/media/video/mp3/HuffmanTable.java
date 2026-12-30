package de.keksuccino.persephone.media.video.mp3;

import org.jetbrains.annotations.NotNull;

/**
 * Finds out which values a codeword stands for. The next {@link #ROOT_BITS} bits of the data are the index in {@link #entries}. An entry that isn't negative has the values of the codeword that these bits
 * start with. Longer codewords have a negative entry there, and need a second lookup with the bits behind the first ones.<br><br>
 *
 * The loops of {@link QuantizedLines} read the entries directly. Everybody else shouldn't have to.
 */
final class HuffmanTable {

    /** Longer codewords are rare. With more bits, the tables would only need more memory. */
    static final int ROOT_BITS = 8;
    /** The lowest bits of an entry are the length of the codeword, for the second lookup without the first 8 bits. */
    static final int LENGTH_MASK = 31;
    /** The first value of a pair starts at this bit of the entry and has 4 bits. For groups of four, all values are here and have one bit each, the first one is the highest. */
    static final int FIRST_SHIFT = 5;
    /** The second value of a pair. */
    static final int SECOND_SHIFT = 9;
    /** In a negative entry, inverted: the number of bits for the second lookup is in the lowest 4 bits, and the start of its entries is above them. */
    static final int LINK_SHIFT = 4;

    private static final HuffmanTable TABLE_16 = createPairs(HuffmanCodes.TABLE_16);
    private static final HuffmanTable TABLE_24 = createPairs(HuffmanCodes.TABLE_24);
    /** For the numbers in the side info. 0 has no codewords, all of its values are 0. The tables 4 and 14 don't exist. */
    static final HuffmanTable[] PAIRS = {
            null, createPairs(HuffmanCodes.TABLE_1), createPairs(HuffmanCodes.TABLE_2), createPairs(HuffmanCodes.TABLE_3),
            null, createPairs(HuffmanCodes.TABLE_5), createPairs(HuffmanCodes.TABLE_6), createPairs(HuffmanCodes.TABLE_7),
            createPairs(HuffmanCodes.TABLE_8), createPairs(HuffmanCodes.TABLE_9), createPairs(HuffmanCodes.TABLE_10), createPairs(HuffmanCodes.TABLE_11),
            createPairs(HuffmanCodes.TABLE_12), createPairs(HuffmanCodes.TABLE_13), null, createPairs(HuffmanCodes.TABLE_15),
            TABLE_16, TABLE_16, TABLE_16, TABLE_16, TABLE_16, TABLE_16, TABLE_16, TABLE_16,
            TABLE_24, TABLE_24, TABLE_24, TABLE_24, TABLE_24, TABLE_24, TABLE_24, TABLE_24
    };
    /** How many bits follow in the data if a value is 15, for the part of it that is above 15 (the linbits of the tables 40 and 41). */
    static final int[] EXTRA_BITS = { 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1, 2, 3, 4, 6, 8, 10, 13, 4, 5, 6, 7, 8, 9, 11, 13 };
    /** For the groups of four values. */
    static final HuffmanTable QUADS_A = createQuads(HuffmanCodes.QUAD_TABLE_A);
    static final HuffmanTable QUADS_B = createQuads(HuffmanCodes.QUAD_TABLE_B);

    final int[] entries;

    @NotNull
    private static HuffmanTable createPairs(int @NotNull [] codewords) {
        int width = (int) Math.sqrt(codewords.length);
        int[] values = new int[codewords.length];
        for (int i = 0; i < values.length; i++) values[i] = ((i / width) << FIRST_SHIFT) | ((i % width) << SECOND_SHIFT);
        return new HuffmanTable(codewords, values);
    }

    @NotNull
    private static HuffmanTable createQuads(int @NotNull [] codewords) {
        int[] values = new int[codewords.length];
        for (int i = 0; i < values.length; i++) values[i] = i << FIRST_SHIFT;
        return new HuffmanTable(codewords, values);
    }

    /**
     * @param codewords See {@link HuffmanCodes}. They have to be complete: every sequence of bits has to start with one of them.
     * @param values The entry of every codeword, still without its length.
     */
    private HuffmanTable(int @NotNull [] codewords, int @NotNull [] values) {
        // How many more bits the longest codeword has for every start with 8 bits
        int[] moreBits = new int[1 << ROOT_BITS];
        for (int codeword : codewords) {
            int more = getLength(codeword) - ROOT_BITS;
            if (more > 0) moreBits[getRoot(codeword, more)] = Math.max(moreBits[getRoot(codeword, more)], more);
        }
        int size = moreBits.length;
        int[] starts = new int[moreBits.length];
        for (int root = 0; root < moreBits.length; root++) {
            starts[root] = size;
            if (moreBits[root] > 0) size += 1 << moreBits[root];
        }
        this.entries = new int[size];
        for (int root = 0; root < moreBits.length; root++) {
            if (moreBits[root] > 0) this.entries[root] = ~((starts[root] << LINK_SHIFT) | moreBits[root]);
        }
        for (int i = 0; i < codewords.length; i++) {
            int length = getLength(codewords[i]);
            int more = length - ROOT_BITS;
            if (more <= 0) {
                this.fill(0, ROOT_BITS, codewords[i], length, values[i]);
            } else {
                int root = getRoot(codewords[i], more);
                this.fill(starts[root], moreBits[root], codewords[i], more, values[i]);
            }
        }
    }

    private static int getLength(int codeword) {
        return 31 - Integer.numberOfLeadingZeros(codeword);
    }

    /**
     * The first 8 bits of a longer codeword.
     */
    private static int getRoot(int codeword, int more) {
        return (codeword >>> more) & ((1 << ROOT_BITS) - 1);
    }

    /**
     * Sets all entries that start with the last bits of a codeword.
     *
     * @param start Where the entries of the lookup start.
     * @param lookupBits Number of bits of the lookup.
     * @param length How many bits of the codeword belong to this lookup.
     */
    private void fill(int start, int lookupBits, int codeword, int length, int value) {
        int rest = lookupBits - length;
        int first = start + ((codeword & ((1 << length) - 1)) << rest);
        for (int i = first; i < (first + (1 << rest)); i++) this.entries[i] = value | length;
    }

}
