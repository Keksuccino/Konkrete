package de.keksuccino.persephone.file.woff2;

import de.keksuccino.persephone.media.subtitle.font.FontBuilder;
import org.junit.jupiter.api.Test;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;

import static de.keksuccino.persephone.media.subtitle.font.FontBuilder.bytes;
import static de.keksuccino.persephone.media.subtitle.font.FontBuilder.concat;
import static de.keksuccino.persephone.media.subtitle.font.FontBuilder.ints;
import static de.keksuccino.persephone.media.subtitle.font.FontBuilder.shorts;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class Woff2ReaderTest {

    /** Special format of the outlines of 4 glyphs: glyph 1 is a square from (100, 0) to (400, 300), and all others are empty. The distances between its points have 16 bits. */
    private static final byte[] PACKED_GLYPHS = concat(shorts(0, 0, 4, 0), ints(8, 1, 4, 17, 0, 4, 0), shorts(0, 1, 0, 0), bytes(4), bytes(127, 127, 127, 125), bytes(0, 100, 0, 0, 0, 0, 1, 44, 1, 44, 0, 0, 0, 0, 1, 44, 0), ints(0));
    /** The widths of these glyphs. The left edges are missing, because they are the same as in the outlines. */
    private static final byte[] PACKED_WIDTHS = concat(bytes(3), shorts(500, 600, 700, 800));

    private static byte[] read(String file) throws IOException {
        try (InputStream in = Woff2ReaderTest.class.getResourceAsStream("/fonts/" + file)) {
            return in.readAllBytes();
        }
    }

    private static byte[] unpack(byte[] file) throws IOException {
        return Woff2Reader.unpack(new ByteArrayInputStream(file), 1 << 20);
    }

    // ---------------------------------------- Reading Fonts ----------------------------------------

    /**
     * Returns all tables of a font, and checks if everything in its header is right.
     */
    private static Map<String, ByteBuffer> readTables(byte[] font, int start) {
        ByteBuffer data = ByteBuffer.wrap(font);
        Map<String, ByteBuffer> tables = new TreeMap<>();
        int count = data.getShort(start + 4);
        assertEquals(Integer.highestOneBit(count) * 16, data.getShort(start + 6));
        assertEquals(count * 16, data.getShort(start + 6) + data.getShort(start + 10));
        String previous = "";
        for (int i = 0; i < count; i++) {
            int entry = start + 12 + (i * 16);
            String tag = new String(font, entry, 4, StandardCharsets.US_ASCII);
            assertTrue(tag.compareTo(previous) > 0, "has to be sorted");
            previous = tag;
            int offset = data.getInt(entry + 8);
            int length = data.getInt(entry + 12);
            assertEquals(0, offset % 4);
            byte[] table = Arrays.copyOfRange(font, offset, offset + length);
            if (tag.equals("head")) Arrays.fill(table, 8, 12, (byte) 0);
            assertEquals(data.getInt(entry + 4), sum(table), tag);
            tables.put(tag, ByteBuffer.wrap(table));
        }
        return tables;
    }

    private static int sum(byte[] data) {
        ByteBuffer buffer = ByteBuffer.wrap(Arrays.copyOf(data, (data.length + 3) & ~3));
        int sum = 0;
        while (buffer.hasRemaining()) sum += buffer.getInt();
        return sum;
    }

    private static byte[] getGlyph(Map<String, ByteBuffer> tables, int glyph) {
        ByteBuffer offsets = tables.get("loca");
        return Arrays.copyOfRange(tables.get("glyf").array(), (offsets.getShort(glyph * 2) & 0xFFFF) * 2, (offsets.getShort((glyph * 2) + 2) & 0xFFFF) * 2);
    }

    /**
     * The same outline can have different bytes, because there are several ways to store the points. This turns every glyph into the same one.
     */
    private static List<Object> describe(byte[] glyph) {
        if (glyph.length == 0) return List.of();
        ByteBuffer data = ByteBuffer.wrap(glyph);
        List<Object> result = new ArrayList<>();
        for (int i = 0; i < 5; i++) result.add(data.getShort());
        int contours = data.getShort(0);
        if (contours < 0) {
            // Only the empty bytes at the end can be different
            result.add(new String(glyph, StandardCharsets.ISO_8859_1).stripTrailing().replaceAll("\0+$", ""));
            return result;
        }
        int points = 0;
        for (int i = 0; i < contours; i++) result.add(points = data.getShort() + 1);
        byte[] instructions = new byte[data.getShort() & 0xFFFF];
        data.get(instructions);
        result.add(ByteBuffer.wrap(instructions));
        byte[] flags = new byte[points];
        for (int i = 0; i < points;) {
            byte flag = data.get();
            for (int repeats = ((flag & 8) != 0) ? data.get() & 0xFF : 0; repeats >= 0; repeats--) flags[i++] = flag;
        }
        // The first bit is for points on the curve, and the one in the first point is for glyphs whose lines overlap
        for (byte flag : flags) result.add(flag & 1);
        result.add(flags[0] & 64);
        for (int axis = 0; axis < 2; axis++) {
            for (byte flag : flags) {
                boolean small = (flag & (2 << axis)) != 0;
                boolean same = (flag & (16 << axis)) != 0;
                result.add(small ? ((data.get() & 0xFF) * (same ? 1 : -1)) : (same ? 0 : data.getShort()));
            }
        }
        return result;
    }

    // ---------------------------------------- Making Fonts ----------------------------------------

    /**
     * A table in the directory. All names get written out, which is allowed for the common ones too.
     */
    private static byte[] entry(String tag, int length, int packedLength) {
        boolean outlines = tag.equals("glyf") || tag.equals("loca");
        boolean transformed = packedLength >= 0;
        int version = outlines ? (transformed ? 0 : 3) : (transformed ? 1 : 0);
        return concat(bytes((version << 6) | 63), tag.getBytes(StandardCharsets.US_ASCII), number(length), transformed ? number(packedLength) : new byte[0]);
    }

    private static byte[] number(int value) {
        return (value < 128) ? bytes(value) : bytes((value >> 7) | 0x80, value & 0x7F);
    }

    private static byte[] build(String flavor, int tableCount, byte[] directory, byte[] data) {
        return concat("wOF2".getBytes(StandardCharsets.US_ASCII), flavor.getBytes(StandardCharsets.ISO_8859_1), ints(0), shorts(tableCount), new byte[34], directory, store(data));
    }

    /**
     * A Brotli stream that isn't compressed.
     */
    private static byte[] store(byte[] data) {
        int header = ((data.length - 1) << 4) | (1 << 20);
        return concat(bytes(header, header >> 8, header >> 16), data, bytes(3));
    }

    /**
     * @param names every font gets one of them, and shares everything else with the others
     */
    private static byte[] buildCollection(byte[]... names) {
        Map<String, byte[]> tables = new FontBuilder().table("glyf", null).table("loca", null).table("hmtx", null).getTables();
        ByteArrayOutputStream directory = new ByteArrayOutputStream();
        ByteArrayOutputStream data = new ByteArrayOutputStream();
        ByteArrayOutputStream shared = new ByteArrayOutputStream();
        int count = 0;
        for (Map.Entry<String, byte[]> table : tables.entrySet()) {
            directory.writeBytes(entry(table.getKey(), table.getValue().length, -1));
            data.writeBytes(table.getValue());
            shared.write(count++);
        }
        directory.writeBytes(concat(entry("glyf", 0, PACKED_GLYPHS.length), entry("loca", 10, 0), entry("hmtx", 16, PACKED_WIDTHS.length)));
        data.writeBytes(concat(PACKED_GLYPHS, PACKED_WIDTHS));
        for (int i = 0; i < 3; i++) shared.write(count++);
        ByteArrayOutputStream fonts = new ByteArrayOutputStream();
        fonts.writeBytes(concat(ints(0x10000), bytes(names.length)));
        for (byte[] name : names) {
            directory.writeBytes(entry("name", name.length, -1));
            data.writeBytes(name);
            fonts.writeBytes(concat(bytes(shared.size() + 1), ints(0x10000), shared.toByteArray(), bytes(count++)));
        }
        return build("ttcf", count, concat(directory.toByteArray(), fonts.toByteArray()), data.toByteArray());
    }

    // ---------------------------------------- Tests ----------------------------------------

    /**
     * Both files come from fontTools. The font has all kinds of outlines: distances of every size, instructions, glyphs that consist of others, empty ones and overlapping ones.
     */
    @Test
    void restoresTheOriginalFont() throws IOException {
        byte[] font = unpack(read("small.woff2"));
        assertEquals(0xB1B0AFBA, sum(font));
        Map<String, ByteBuffer> tables = readTables(font, 0);
        Map<String, ByteBuffer> expected = readTables(read("small.ttf"), 0);
        assertEquals(expected.keySet(), tables.keySet());
        expected.forEach((tag, table) -> {
            if (!tag.equals("glyf") && !tag.equals("loca")) assertEquals(table, tables.get(tag), tag);
        });
        int glyphs = expected.get("maxp").getShort(4);
        for (int glyph = 0; glyph < glyphs; glyph++) assertEquals(describe(getGlyph(expected, glyph)), describe(getGlyph(tables, glyph)), "glyph " + glyph);
    }

    @Test
    void readsCollections() throws IOException {
        byte[] file = unpack(buildCollection(bytes(1, 2, 3), bytes(4)));
        ByteBuffer data = ByteBuffer.wrap(file);
        assertArrayEquals(ints(0x74746366, 0x10000, 2), Arrays.copyOf(file, 12));
        Map<String, ByteBuffer> first = readTables(file, data.getInt(12));
        Map<String, ByteBuffer> second = readTables(file, data.getInt(16));
        assertArrayEquals(bytes(1, 2, 3), first.remove("name").array());
        assertArrayEquals(bytes(4), second.remove("name").array());
        assertEquals(first, second);
        FontBuilder original = new FontBuilder();
        assertArrayEquals(original.getTables().get("hmtx"), first.get("hmtx").array());
        assertArrayEquals(original.getTables().get("cmap"), first.get("cmap").array());
        assertEquals(describe(FontBuilder.SQUARE), describe(getGlyph(first, 1)));
        assertEquals(0, getGlyph(first, 0).length + getGlyph(first, 2).length + getGlyph(first, 3).length);
    }

    @Test
    void fontsCanOnlyShareOutlinesTogetherWithTheirOffsets() throws IOException {
        for (int[] second : new int[][] {{0, 1}, {2, 3}, {2, 1}, {0, 3}}) {
            byte[] directory = concat(entry("glyf", 0, PACKED_GLYPHS.length), entry("loca", 10, 0), entry("glyf", 0, PACKED_GLYPHS.length), entry("loca", 10, 0));
            byte[] fonts = concat(ints(0x10000), bytes(2), bytes(2), ints(0x10000), bytes(0, 1), bytes(2), ints(0x10000), bytes(second));
            byte[] file = build("ttcf", 4, concat(directory, fonts), concat(PACKED_GLYPHS, PACKED_GLYPHS));
            if ((second[1] - second[0]) != 1) {
                assertThrows(IOException.class, () -> unpack(file));
                continue;
            }
            byte[] font = unpack(file);
            for (int i = 0; i < 2; i++) assertEquals(describe(FontBuilder.SQUARE), describe(getGlyph(readTables(font, ByteBuffer.wrap(font).getInt(12 + (i * 4))), 1)));
        }
    }

    /**
     * The special formats of the widths and the outlines don't depend on each other.
     */
    @Test
    void restoresWidthsWithNormalOutlines() throws IOException {
        Map<String, byte[]> tables = new FontBuilder().getTables();
        ByteArrayOutputStream directory = new ByteArrayOutputStream();
        ByteArrayOutputStream data = new ByteArrayOutputStream();
        tables.forEach((tag, table) -> {
            boolean widths = tag.equals("hmtx");
            directory.writeBytes(entry(tag, table.length, widths ? PACKED_WIDTHS.length : -1));
            data.writeBytes(widths ? PACKED_WIDTHS : table);
        });
        Map<String, ByteBuffer> result = readTables(unpack(build("\0\1\0\0", tables.size(), directory.toByteArray(), data.toByteArray())), 0);
        assertArrayEquals(tables.get("hmtx"), result.get("hmtx").array());
    }

    @Test
    void keepsOtherFiles() throws IOException {
        byte[] large = new byte[100_000];
        new Random(1L).nextBytes(large);
        for (byte[] file : new byte[][] {new byte[0], new byte[3], read("small.ttf"), large}) {
            assertFalse(Woff2Reader.isWoff2(file));
            assertArrayEquals(file, Woff2Reader.readFont(new ByteArrayInputStream(file)));
            // Not all streams know how long they are
            assertArrayEquals(file, Woff2Reader.readFont(new ByteArrayInputStream(file) {

                @Override
                public synchronized int available() {
                    return 0;
                }

            }));
            assertThrows(IOException.class, () -> unpack(file));
        }
    }

    /**
     * Mistakes can lead to a strange font, but never to other exceptions.
     */
    @Test
    void survivesBrokenFiles() throws IOException {
        for (byte[] file : new byte[][] {read("small.woff2"), buildCollection(bytes(1), bytes(2))}) {
            // The last bytes can be empty
            for (int length = 0; length < file.length - 4; length++) {
                byte[] part = Arrays.copyOf(file, length);
                assertThrows(IOException.class, () -> unpack(part));
            }
            for (int i = 4; i < file.length; i++) {
                for (int change : new int[] {1, 0x80, 0xFF}) {
                    byte[] broken = file.clone();
                    broken[i] ^= (byte) change;
                    try {
                        assertTrue(unpack(broken).length > 0);
                    } catch (IOException ex) {
                        // That is what everybody expects
                    }
                }
            }
        }
    }

    @Test
    void neverUnpacksMoreThanAllowed() throws IOException {
        byte[] file = read("small.woff2");
        int size = unpack(file).length;
        assertEquals(size, Woff2Reader.unpack(new ByteArrayInputStream(file), size).length);
        for (int maxSize : new int[] {0, 1000, size - 1}) assertThrows(IOException.class, () -> Woff2Reader.unpack(new ByteArrayInputStream(file), maxSize));
        // The directory of a font needs 16 bytes for every table, but the file only one
        byte[] indices = new byte[250];
        byte[][] fonts = new byte[4000][];
        Arrays.fill(fonts, concat(bytes(indices.length), ints(0x10000), indices));
        byte[] collection = build("ttcf", 1, concat(entry("test", 4, -1), ints(0x10000), bytes(253), shorts(fonts.length), concat(fonts)), new byte[4]);
        assertThrows(IOException.class, () -> unpack(collection));
    }

    /**
     * Making space for data that fits exactly must not copy everything, because fonts are large.
     */
    @Test
    void neverCopiesFontsWithTheExpectedSize() throws IOException {
        FontWriter writer = new FontWriter(8, 100);
        byte[] data = writer.data;
        for (int i = 0; i < 2; i++) {
            writer.reserve(3);
            writer.writeBytes(bytes(1, 2, 3), 0, 3);
            writer.align();
        }
        assertSame(data, writer.finish());
        assertArrayEquals(bytes(1, 2, 3, 0, 1, 2, 3, 0), data);
    }

}
