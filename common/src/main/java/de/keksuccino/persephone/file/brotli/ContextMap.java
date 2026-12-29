package de.keksuccino.persephone.file.brotli;

import org.jetbrains.annotations.NotNull;
import java.io.IOException;
import java.util.Arrays;

/**
 * Tells which prefix code comes next. That depends on the type of the current block, and on a context: the two bytes in front of a literal, or the length that belongs to a distance.
 */
final class ContextMap {

    /** How many contexts there are for literals, and for distances. */
    static final int LITERAL_CONTEXTS = 64;
    static final int DISTANCE_CONTEXTS = 4;
    /** Size of a mode in {@link #LITERAL_CONTEXT_TABLE}: 256 values for the last byte, and then 256 for the one before. */
    static final int MODE_SIZE = 512;
    /**
     * For the mode for text: the value for every ASCII character as last byte. All values are multiples of 4, so they are stored divided by 4, as one hex digit each. It's the first half of
     * {@code Lut0} in the RFC.
     */
    private static final String TEXT_CONTEXTS = "000000000110010000000000000000002343353467338393BBBBBBBBBB886A733CDDDCDDDCDDDDDCDDDDDCDDDDD637333EFFFEFFFEFFFFFEFFFFFEFFFFF63730";
    /** The four ways to calculate the context of a literal. It's the value for the last byte, combined with the one for the byte before by a binary "or". */
    static final byte[] LITERAL_CONTEXT_TABLE = createLiteralContextTable();

    int codeCount;
    /** The number of the prefix code for every block type and context. */
    private byte[] codes = new byte[0];
    /**
     * Where the table of the prefix code starts in {@link PrefixCodes#table}, for every block type and context. The index is the type multiplied by the number of contexts, plus the context. Only
     * valid after {@link #link}.
     */
    int[] tables = new int[0];
    private int size;
    private final PrefixCodes code = new PrefixCodes();

    void read(@NotNull BitInput in, int typeCount, int contextCount) throws IOException {
        this.size = typeCount * contextCount;
        if (this.codes.length < this.size) {
            this.codes = new byte[this.size];
            this.tables = new int[this.size];
        }
        Arrays.fill(this.codes, 0, this.size, (byte) 0);
        this.codeCount = BlockSwitch.readTypeCount(in);
        if (this.codeCount == 1) return;
        // The first symbols stand for 0, and for several zeros behind one another
        int maxRunBits = in.readFlag() ? (in.read(4) + 1) : 0;
        this.code.read(in, 1, this.codeCount + maxRunBits);
        for (int i = 0; i < this.size;) {
            int symbol = this.code.decode(in, 0);
            if (symbol > maxRunBits) {
                this.codes[i++] = (byte) (symbol - maxRunBits);
            } else {
                i += (1 << symbol) + in.read(symbol);
                if (i > this.size) throw new IOException("The Brotli stream has a broken context map");
            }
        }
        if (in.readFlag()) this.moveToFront();
    }

    /**
     * The numbers don't stand for the codes themselves, but for how many other codes got used since the last time.
     */
    private void moveToFront() {
        byte[] order = new byte[256];
        for (int i = 0; i < order.length; i++) {
            order[i] = (byte) i;
        }
        for (int i = 0; i < this.size; i++) {
            int index = this.codes[i] & 0xFF;
            byte code = order[index];
            System.arraycopy(order, 0, order, 1, index);
            order[0] = code;
            this.codes[i] = code;
        }
    }

    /**
     * Fills {@link #tables}, so the decoder doesn't have to look up the start of a table for every symbol. Has to be called after the prefix codes got read, because only then it's clear where their
     * tables start.
     */
    void link(@NotNull PrefixCodes codes) {
        for (int i = 0; i < this.size; i++) {
            this.tables[i] = codes.starts[this.codes[i] & 0xFF];
        }
    }

    /**
     * If all contexts of a block type use the same code.
     */
    boolean isUniform(int type, int contextCount) {
        int first = type * contextCount;
        for (int i = 1; i < contextCount; i++) {
            if (this.tables[first + i] != this.tables[first]) return false;
        }
        return true;
    }

    private static byte @NotNull [] createLiteralContextTable() {
        byte[] table = new byte[4 * MODE_SIZE];
        for (int value = 0; value < 256; value++) {
            table[value] = (byte) (value & 63);
            table[MODE_SIZE + value] = (byte) (value >> 2);
            table[(2 * MODE_SIZE) + value] = (byte) ((value < 128) ? (Character.digit(TEXT_CONTEXTS.charAt(value), 16) << 2) : ((value & 1) | ((value >= 0xC0) ? 2 : 0)));
            table[(2 * MODE_SIZE) + 256 + value] = (byte) getTextClass(value);
            table[(3 * MODE_SIZE) + value] = (byte) (getMagnitude(value) << 3);
            table[(3 * MODE_SIZE) + 256 + value] = (byte) getMagnitude(value);
        }
        return table;
    }

    private static int getTextClass(int value) {
        if (value >= 0x7F) return (value >= 0xE0) ? 2 : 0;
        if (value <= ' ') return 0;
        if ((value >= 'a') && (value <= 'z')) return 3;
        return (((value >= '0') && (value <= '9')) || ((value >= 'A') && (value <= 'Z'))) ? 2 : 1;
    }

    /**
     * For signed numbers, how far away they are from 0.
     */
    private static int getMagnitude(int value) {
        if (value == 0) return 0;
        if (value < 128) return (value < 16) ? 1 : ((value < 64) ? 2 : 3);
        return (value < 192) ? 4 : ((value < 240) ? 5 : ((value < 255) ? 6 : 7));
    }

}
