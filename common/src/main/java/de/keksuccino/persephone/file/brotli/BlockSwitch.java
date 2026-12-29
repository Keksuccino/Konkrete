package de.keksuccino.persephone.file.brotli;

import org.jetbrains.annotations.NotNull;
import java.io.IOException;

/**
 * Counts down until one kind of symbols (commands, literals or distances) uses other prefix codes. All symbols up to there are a block, and blocks with the same type use the same codes.
 */
final class BlockSwitch {

    /** Nearly every part of a stream has less symbols than that. Only commands that write nothing can be more, see {@link #next}. */
    private static final int ENDLESS = 1 << 24;
    private static final int[] COUNT_BASES = {1, 5, 9, 13, 17, 25, 33, 41, 49, 65, 81, 97, 113, 145, 177, 209, 241, 305, 369, 497, 753, 1265, 2289, 4337, 8433, 16625};
    private static final byte[] COUNT_EXTRA_BITS = {2, 2, 2, 2, 3, 3, 3, 3, 4, 4, 4, 4, 5, 5, 5, 5, 6, 6, 7, 8, 9, 10, 11, 12, 13, 24};

    int typeCount;
    /** The type of the current block. */
    int type;
    /** How many symbols are left in the current block. */
    int remaining;
    private int previousType;
    private final PrefixCodes typeCode = new PrefixCodes();
    private final PrefixCodes countCode = new PrefixCodes();

    /**
     * Reads the number of types, and starts with the first block.
     */
    void begin(@NotNull BitInput in) throws IOException {
        this.type = 0;
        this.previousType = 1;
        this.remaining = ENDLESS;
        this.typeCount = readTypeCount(in);
        if (this.typeCount == 1) return;
        this.typeCode.read(in, 1, this.typeCount + 2);
        this.countCode.read(in, 1, COUNT_BASES.length);
        this.remaining = this.readCount(in);
    }

    /**
     * Numbers from 1 to 256, where small ones are shorter. Also used for the number of prefix codes.
     */
    static int readTypeCount(@NotNull BitInput in) throws IOException {
        if (!in.readFlag()) return 1;
        int extraBits = in.read(3);
        return (1 << extraBits) + in.read(extraBits) + 1;
    }

    /**
     * Starts the next block.
     */
    void next(@NotNull BitInput in) throws IOException {
        // Nothing tells the length of a block that is the only one, so it just goes on
        if (this.typeCount == 1) {
            this.remaining = ENDLESS;
            return;
        }
        int symbol = this.typeCode.decode(in, 0);
        int next = (symbol == 0) ? this.previousType : ((symbol == 1) ? (this.type + 1) : (symbol - 2));
        if (next >= this.typeCount) next -= this.typeCount;
        this.previousType = this.type;
        this.type = next;
        this.remaining = this.readCount(in);
    }

    private int readCount(@NotNull BitInput in) throws IOException {
        int symbol = this.countCode.decode(in, 0);
        return COUNT_BASES[symbol] + in.read(COUNT_EXTRA_BITS[symbol]);
    }

}
