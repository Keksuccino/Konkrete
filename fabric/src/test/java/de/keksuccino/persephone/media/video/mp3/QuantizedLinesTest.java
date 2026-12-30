package de.keksuccino.persephone.media.video.mp3;

import de.keksuccino.persephone.media.video.audio.PacketBitReader;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class QuantizedLinesTest {

    private static final int[][] PAIR_CODES = {
            null, HuffmanCodes.TABLE_1, HuffmanCodes.TABLE_2, HuffmanCodes.TABLE_3, null, HuffmanCodes.TABLE_5, HuffmanCodes.TABLE_6, HuffmanCodes.TABLE_7, HuffmanCodes.TABLE_8,
            HuffmanCodes.TABLE_9, HuffmanCodes.TABLE_10, HuffmanCodes.TABLE_11, HuffmanCodes.TABLE_12, HuffmanCodes.TABLE_13, null, HuffmanCodes.TABLE_15
    };

    private final Random random = new Random(1L);
    private final StringBuilder bits = new StringBuilder();
    private final int[] expected = new int[576];
    private final GranuleInfo info = new GranuleInfo();
    private final QuantizedLines lines = new QuantizedLines();

    @BeforeEach
    void startSomewhereInAByte() {
        this.bits.append("10110");
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2, 3, 5, 6, 7, 8, 9, 10, 11, 12, 13, 15, 16, 17, 18, 19, 20, 21, 22, 23, 24, 25, 26, 27, 28, 29, 30, 31})
    void pairsOfAllTables(int table) {
        int[] codes = (table < 16) ? PAIR_CODES[table] : ((table < 24) ? HuffmanCodes.TABLE_16 : HuffmanCodes.TABLE_24);
        // Every codeword is there at least once
        int count = Math.max(2 * codes.length, 60);
        for (int i = 0; i < count; i += 2) this.addPair(codes, (i / 2) % codes.length, HuffmanTable.EXTRA_BITS[table], i);
        this.info.tables[0] = table;
        this.info.regionEnds[0] = count;
        this.info.regionEnds[1] = count;
        this.info.regionEnds[2] = count;
        this.check(count);
    }

    @Test
    void regionsHaveTheirOwnTable() {
        for (int i = 0; i < 10; i += 2) this.addPair(HuffmanCodes.TABLE_1, this.random.nextInt(4), 0, i);
        // The lines from 10 to 19 have table 0, so they need no bits
        for (int i = 20; i < 40; i += 2) this.addPair(HuffmanCodes.TABLE_24, this.random.nextInt(256), 9, i);
        System.arraycopy(new int[] { 1, 0, 29 }, 0, this.info.tables, 0, 3);
        System.arraycopy(new int[] { 10, 20, 40 }, 0, this.info.regionEnds, 0, 3);
        this.check(40);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void groupsOfFourFollowUntilTheEndOfTheData(boolean secondTable) {
        this.info.secondQuadTable = secondTable;
        for (int i = 0; i < 128; i += 4) this.addQuad(secondTable, (i / 4) % 16, i);
        this.check(128);
        // There can be a rest that isn't a whole group. It doesn't count
        int[] before = this.expected.clone();
        this.addQuad(secondTable, 15, 128);
        this.bits.setLength(this.bits.length() - 1);
        System.arraycopy(before, 0, this.expected, 0, before.length);
        this.check(128);
    }

    @Test
    void missingDataIsBroken() {
        for (int i = 0; i < 20; i += 2) this.addPair(HuffmanCodes.TABLE_13, 255, 0, i);
        this.info.tables[0] = 13;
        for (int region = 0; region < 3; region++) this.info.regionEnds[region] = 20;
        this.check(20);
        assertFalse(this.lines.read(this.createReader(), this.info, this.bits.length() - 1));
        this.info.tables[2] = 13;
        this.info.regionEnds[2] = 22;
        assertFalse(this.lines.read(this.createReader(), this.info, this.bits.length()));
    }

    @Test
    void tableWithoutCodewordsIsBroken() {
        this.info.tables[0] = 4;
        assertTrue(this.lines.read(this.createReader(), this.info, 5));
        this.info.regionEnds[0] = 2;
        assertFalse(this.lines.read(this.createReader(), this.info, 5));
    }

    /**
     * Every sequence of bits has to start with a codeword. A hole in a table means that a codeword is wrong.
     */
    @Test
    void tablesAreComplete() {
        for (HuffmanTable table : HuffmanTable.PAIRS) {
            if (table == null) continue;
            for (int entry : table.entries) assertNotEquals(0, entry);
        }
        for (int entry : HuffmanTable.QUADS_A.entries) assertNotEquals(0, entry);
        for (int entry : HuffmanTable.QUADS_B.entries) assertNotEquals(0, entry);
    }

    private void addPair(int[] codes, int index, int extraBits, int line) {
        int width = (int) Math.sqrt(codes.length);
        this.bits.append(Integer.toBinaryString(codes[index]).substring(1));
        this.addValue(index / width, extraBits, line);
        this.addValue(index % width, extraBits, line + 1);
    }

    private void addValue(int value, int extraBits, int line) {
        int extra = 0;
        if ((value == 15) && (extraBits > 0)) {
            extra = this.random.nextInt(1 << extraBits);
            this.bits.append(Integer.toBinaryString((1 << extraBits) | extra).substring(1));
        }
        this.addSign(value + extra, line);
    }

    private void addQuad(boolean secondTable, int values, int line) {
        this.bits.append(Integer.toBinaryString((secondTable ? HuffmanCodes.QUAD_TABLE_B : HuffmanCodes.QUAD_TABLE_A)[values]).substring(1));
        for (int i = 0; i < 4; i++) this.addSign((values >> (3 - i)) & 1, line + i);
    }

    private void addSign(int value, int line) {
        boolean negative = (value != 0) && this.random.nextBoolean();
        if (value != 0) this.bits.append(negative ? '1' : '0');
        this.expected[line] = negative ? -value : value;
    }

    private PacketBitReader createReader() {
        // What follows behind the data must not matter
        String padded = this.bits + "1".repeat(8 - (this.bits.length() % 8));
        byte[] data = new byte[padded.length() / 8];
        for (int i = 0; i < data.length; i++) data[i] = (byte) Integer.parseInt(padded.substring(8 * i, (8 * i) + 8), 2);
        PacketBitReader reader = new PacketBitReader();
        reader.start(data, 0, data.length);
        reader.skip(5);
        return reader;
    }

    private void check(int count) {
        assertTrue(this.lines.read(this.createReader(), this.info, this.bits.length()));
        int end = count;
        while ((end > 0) && (this.expected[end - 1] == 0)) end--;
        assertEquals(end, this.lines.end);
        for (int line = 0; line < 576; line++) {
            double power = (line < end) ? (Math.signum(this.expected[line]) * Math.pow(Math.abs(this.expected[line]), 4.0D / 3.0D)) : 0.0D;
            assertEquals(power, this.lines.values[line], Math.abs(power) * 1.0e-6D, "Line " + line);
        }
    }

}
