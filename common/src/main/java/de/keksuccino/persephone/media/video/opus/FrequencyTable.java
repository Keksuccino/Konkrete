package de.keksuccino.persephone.media.video.opus;

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;

/**
 * The probabilities of the values that a symbol can have, called PDF in the specification.
 */
@ApiStatus.Internal
public final class FrequencyTable {

    /** The first value that isn't impossible. The range decoder can't handle impossible ones before the first possible one. */
    private final int firstValue;
    /** In the format of {@link RangeDecoder#readSymbol(short[], int)}. */
    private final short[] table;
    /** The sum of all frequencies is 2 to the power of this. */
    private final int totalBits;

    private FrequencyTable(int firstValue, short @NotNull [] table, int totalBits) {
        this.firstValue = firstValue;
        this.table = table;
        this.totalBits = totalBits;
    }

    /**
     * @param frequencies The frequency of every value, like in the specification. The sum has to be a power of 2.
     */
    @NotNull
    public static FrequencyTable of(int @NotNull ... frequencies) {
        int total = 0;
        for (int frequency : frequencies) total += frequency;
        int firstValue = 0;
        while (frequencies[firstValue] == 0) firstValue++;
        short[] table = new short[frequencies.length - firstValue];
        int rest = total;
        for (int i = 0; i < table.length; i++) {
            rest -= frequencies[firstValue + i];
            table[i] = (short) rest;
        }
        return new FrequencyTable(firstValue, table, Integer.numberOfTrailingZeros(total));
    }

    @NotNull
    public static FrequencyTable @NotNull [] arrayOf(int @NotNull [] @NotNull [] frequencies) {
        FrequencyTable[] tables = new FrequencyTable[frequencies.length];
        for (int i = 0; i < tables.length; i++) tables[i] = of(frequencies[i]);
        return tables;
    }

    public int read(@NotNull RangeDecoder range) {
        return this.firstValue + range.readSymbol(this.table, this.totalBits);
    }

}
