package de.keksuccino.persephone.media.subtitle.font;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.zip.Deflater;

/**
 * Makes tiny fonts for tests. A new one has all necessary tables: 4 glyphs with the advances 500, 600, 700 and 800, of which glyph 1 is a square from (100, 0) to (400, 300) for the letter A.
 */
public final class FontBuilder {

    public static final byte[] SQUARE = shorts(1, 100, 0, 400, 300, 3, 0, 0x0101, 0x0101, 100, 0, 300, 0, 0, 300, 0, -300);

    private final Map<String, byte[]> tables = new TreeMap<>();
    private final List<byte[]> names = new ArrayList<>();
    private final ByteArrayOutputStream nameStorage = new ByteArrayOutputStream();

    public FontBuilder() {
        this.table("head", concat(new byte[18], shorts(1000), new byte[16], shorts(-10, -200, 900, 800), new byte[6], shorts(0, 0)));
        this.table("hhea", concat(new byte[4], shorts(800, -200, 0), new byte[24], shorts(4)));
        this.table("maxp", concat(ints(0x10000), shorts(4), new byte[26]));
        this.table("hmtx", shorts(500, 0, 600, 100, 700, 0, 800, 0));
        this.os2(400, 0, 800, 200);
        this.glyphs(new byte[0], SQUARE, new byte[0], new byte[0]);
        this.characters(3, 1, segments('A', 'A', 1 - 'A', 0));
    }

    public static byte[] shorts(int... values) {
        ByteBuffer buffer = ByteBuffer.allocate(values.length * 2);
        for (int value : values) buffer.putShort((short) value);
        return buffer.array();
    }

    public static byte[] ints(int... values) {
        ByteBuffer buffer = ByteBuffer.allocate(values.length * 4);
        for (int value : values) buffer.putInt(value);
        return buffer.array();
    }

    public static byte[] bytes(int... values) {
        byte[] data = new byte[values.length];
        for (int i = 0; i < values.length; i++) data[i] = (byte) values[i];
        return data;
    }

    public static byte[] concat(byte[]... parts) {
        ByteArrayOutputStream stream = new ByteArrayOutputStream();
        for (byte[] part : parts) stream.writeBytes(part);
        return stream.toByteArray();
    }

    /**
     * @param data NULL removes the table.
     */
    public FontBuilder table(String tag, byte[] data) {
        if (data == null) this.tables.remove(tag);
        else this.tables.put(tag, data);
        return this;
    }

    public Map<String, byte[]> getTables() {
        return this.tables;
    }

    FontBuilder os2(int weight, int selection, int windowsAscent, int windowsDescent) {
        return this.table("OS/2", concat(shorts(0, 0, weight), new byte[20], shorts(50, 250), new byte[32], shorts(selection, 0, 0, 700, -300, 0, windowsAscent, windowsDescent)));
    }

    FontBuilder name(int platform, int encoding, int language, int id, String text) {
        byte[] data = text.getBytes((platform == 1) ? StandardCharsets.ISO_8859_1 : StandardCharsets.UTF_16BE);
        this.names.add(shorts(platform, encoding, language, id, data.length, this.nameStorage.size()));
        this.nameStorage.writeBytes(data);
        return this;
    }

    /**
     * Adds the names for Windows.
     */
    public FontBuilder names(String family, String fullName, String postScriptName) {
        return this.name(3, 1, 0x409, 1, family).name(3, 1, 0x409, 4, fullName).name(3, 1, 0x409, 6, postScriptName);
    }

    FontBuilder glyphs(byte[]... glyphs) {
        ByteArrayOutputStream data = new ByteArrayOutputStream();
        int[] offsets = new int[glyphs.length + 1];
        for (int i = 0; i < glyphs.length; i++) {
            data.writeBytes(glyphs[i]);
            // The short offsets only work for even positions
            if (data.size() % 2 != 0) data.write(0);
            offsets[i + 1] = data.size() / 2;
        }
        data.writeBytes(new byte[2]);
        return this.table("glyf", data.toByteArray()).table("loca", shorts(offsets));
    }

    public FontBuilder characters(int platform, int encoding, byte[] subtable) {
        return this.table("cmap", concat(shorts(0, 1, platform, encoding), ints(12), subtable));
    }

    /**
     * A character table in format 4.
     *
     * @param values First character, last character, delta and offset of every segment.
     */
    public static byte[] segments(int... values) {
        int count = values.length / 4;
        byte[][] columns = new byte[4][];
        for (int column = 0; column < 4; column++) {
            int[] data = new int[count];
            for (int i = 0; i < count; i++) data[i] = values[i * 4 + column];
            columns[column] = shorts(data);
        }
        return concat(shorts(4, 16 + count * 8, 0, count * 2, 0, 0, 0), columns[1], shorts(0), columns[0], columns[2], columns[3]);
    }

    public byte[] build() {
        return this.build(0);
    }

    /**
     * @param start Where the font will be in its file.
     */
    private byte[] build(int start) {
        if (!this.names.isEmpty()) this.table("name", concat(shorts(0, this.names.size(), 6 + this.names.size() * 12), concat(this.names.toArray(byte[][]::new)), this.nameStorage.toByteArray()));
        ByteArrayOutputStream header = new ByteArrayOutputStream();
        header.writeBytes(ints(this.tables.containsKey("CFF ") ? FontDirectory.tag("OTTO") : 0x10000));
        header.writeBytes(shorts(this.tables.size(), 0, 0, 0));
        ByteArrayOutputStream data = new ByteArrayOutputStream();
        int dataStart = start + 12 + this.tables.size() * 16;
        for (Map.Entry<String, byte[]> table : this.tables.entrySet()) {
            header.writeBytes(ints(FontDirectory.tag(table.getKey()), 0, dataStart + data.size(), table.getValue().length));
            data.writeBytes(table.getValue());
        }
        return concat(header.toByteArray(), data.toByteArray());
    }

    /**
     * A file with several fonts.
     */
    static byte[] buildCollection(FontBuilder... fonts) {
        int[] offsets = new int[fonts.length];
        byte[] data = new byte[0];
        for (int i = 0; i < fonts.length; i++) {
            offsets[i] = 12 + fonts.length * 4 + data.length;
            data = concat(data, fonts[i].build(offsets[i]));
        }
        return concat(ints(FontDirectory.tag("ttcf"), 0x10000, fonts.length), ints(offsets), data);
    }

    /**
     * The same font compressed for websites.
     */
    byte[] buildWoff() {
        this.build(0);
        ByteArrayOutputStream header = new ByteArrayOutputStream();
        header.writeBytes(ints(FontDirectory.tag("wOFF"), 0x10000, 0));
        header.writeBytes(shorts(this.tables.size(), 0));
        header.writeBytes(new byte[28]);
        ByteArrayOutputStream data = new ByteArrayOutputStream();
        int dataStart = 44 + this.tables.size() * 20;
        for (Map.Entry<String, byte[]> table : this.tables.entrySet()) {
            byte[] stored = deflate(table.getValue());
            // Tables that don't get smaller are stored as they are
            if (stored.length >= table.getValue().length) stored = table.getValue();
            header.writeBytes(ints(FontDirectory.tag(table.getKey()), dataStart + data.size(), stored.length, table.getValue().length, 0));
            data.writeBytes(stored);
        }
        return concat(header.toByteArray(), data.toByteArray());
    }

    private static byte[] deflate(byte[] data) {
        Deflater deflater = new Deflater();
        deflater.setInput(data);
        deflater.finish();
        byte[] result = new byte[data.length + 100];
        int length = deflater.deflate(result);
        deflater.end();
        return Arrays.copyOf(result, length);
    }

    FontSource source() {
        return FontSource.of("test", this.build());
    }

    OpenTypeFont font() {
        return OpenTypeFont.readAll(this.source()).get(0);
    }

}
