package de.keksuccino.persephone.media.video.opus.silk;

import de.keksuccino.persephone.media.video.opus.RangeDecoder;
import org.jetbrains.annotations.NotNull;

/**
 * The probabilities of the values that a symbol can have, as multiples of 1/256.
 */
final class FrequencyTable {

    private static final int TOTAL_BITS = 8;

    /** The first value that isn't impossible. The range decoder can't handle impossible ones before the first possible one. */
    private final int firstValue;
    /** In the format of {@link RangeDecoder#readSymbol(short[], int, int)}. */
    private final short[] table;

    private FrequencyTable(int firstValue, short @NotNull [] table) {
        this.firstValue = firstValue;
        this.table = table;
    }

    /**
     * @param frequencies A PDF of the specification. The sum is 256.
     */
    @NotNull
    static FrequencyTable of(int @NotNull ... frequencies) {
        int firstValue = 0;
        while (frequencies[firstValue] == 0) firstValue++;
        short[] table = new short[frequencies.length - firstValue];
        int rest = 1 << TOTAL_BITS;
        for (int i = 0; i < table.length; i++) {
            rest -= frequencies[firstValue + i];
            table[i] = (short) rest;
        }
        return new FrequencyTable(firstValue, table);
    }

    @NotNull
    static FrequencyTable @NotNull [] arrayOf(int @NotNull [] @NotNull [] frequencies) {
        FrequencyTable[] tables = new FrequencyTable[frequencies.length];
        for (int i = 0; i < tables.length; i++) tables[i] = of(frequencies[i]);
        return tables;
    }

    int read(@NotNull RangeDecoder range) {
        return this.firstValue + range.readSymbol(this.table, 0, TOTAL_BITS);
    }

}
