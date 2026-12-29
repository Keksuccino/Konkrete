package de.keksuccino.persephone.media.subtitle.font;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.zip.DataFormatException;
import java.util.zip.Inflater;

/**
 * Knows where the tables of a font are in its file. Everything in a font is in a table with a name of 4 characters, for example its names in <code>name</code> and the shapes of its glyphs in
 * <code>glyf</code>. At the start of the font, there is a list of all tables with their positions and lengths, the directory.<br><br>
 *
 * Handles single fonts, collections ("ttcf") and compressed fonts for websites (WOFF 1.0). A collection has one directory for each of its fonts, and they can share tables. {@link Woff2FontSource}
 * turns the newer format for websites into one of these.
 */
final class FontDirectory {

    private static final int COLLECTION = tag("ttcf");
    private static final int WOFF = tag("wOFF");
    private static final int[] FONT_VERSIONS = {0x00010000, 0x00020000, tag("OTTO"), tag("true"), tag("typ1")};
    private static final int[] FIXED_LENGTHS = {tag("head"), 54, tag("hhea"), 36, tag("vhea"), 36, tag("maxp"), 6, tag("OS/2"), 78, tag("post"), 32};
    /** Blocks for the headers and names. Small, because most fonts never need more than that. */
    private static final int HEADER_BLOCK_SIZE = 8 * 1024;
    /** Limits against broken files. Real collections have up to a few hundred fonts, and real fonts have about 30 tables. */
    private static final int MAX_FONTS = 1000;
    private static final int MAX_TABLES = 256;
    /** For compressed tables, because a few kilobytes can become gigabytes. */
    private static final int MAX_INFLATED_SIZE = 64 * 1024 * 1024;
    /** Files up to this size get read at once. That's most fonts that come with videos. */
    private static final int MAX_SMALL_SIZE = 1024 * 1024;

    private final FontSource source;
    private final long fileSize;
    private final int[] tags;
    private final int[] offsets;
    /** Size in the file. It's smaller than the real one if the table is compressed. */
    private final int[] storedLengths;
    private final int[] lengths;

    private FontDirectory(@NotNull FontSource source, long fileSize, int count) {
        this(source, fileSize, new int[count], new int[count], new int[count], new int[count]);
    }

    private FontDirectory(@NotNull FontSource source, long fileSize, int @NotNull [] tags, int @NotNull [] offsets, int @NotNull [] storedLengths, int @NotNull [] lengths) {
        this.source = source;
        this.fileSize = fileSize;
        this.tags = tags;
        this.offsets = offsets;
        this.storedLengths = storedLengths;
        this.lengths = lengths;
    }

    /**
     * A font without any tables.
     */
    @NotNull
    static FontDirectory createEmpty(@NotNull FontSource source) {
        return new FontDirectory(source, 0L, 0);
    }

    /**
     * Turns the name of a table into the number that stands for it in the file.
     *
     * @param name Always 4 characters. Shorter names have spaces at the end, like {@code "cvt "}.
     */
    static int tag(@NotNull String name) {
        return name.charAt(0) << 24 | name.charAt(1) << 16 | name.charAt(2) << 8 | name.charAt(3);
    }

    /**
     * Opens the complete file for {@link #readAll} and {@link #read(int, LazyTable)}, in small blocks. Everything that is close together needs only one read by that, and most fonts never need more
     * than their directory and a few small tables.
     */
    @NotNull
    static LazyTable openHeaders(@NotNull FontSource source) throws IOException {
        return new LazyTable(source, 0L, (int) Math.min(source.getSize(), Integer.MAX_VALUE), HEADER_BLOCK_SIZE);
    }

    /**
     * Reads the directories of all fonts of a file.
     *
     * @return Empty if it's no font file.
     */
    @NotNull
    static List<FontDirectory> readAll(@NotNull FontSource source, @NotNull LazyTable file) throws IOException {
        List<FontDirectory> fonts = new ArrayList<>(1);
        FontTable header = file.read(0, 12);
        if (header.i32(0) != COLLECTION) {
            addFont(source, file, 0, fonts);
            return fonts;
        }
        int count = Math.max(0, Math.min(header.i32(8), MAX_FONTS));
        FontTable offsets = file.read(12, count * 4);
        for (int i = 0; i < offsets.length() / 4; i++) addFont(source, file, offsets.i32(i * 4), fonts);
        return fonts;
    }

    private static void addFont(@NotNull FontSource source, @NotNull LazyTable file, int offset, @NotNull List<FontDirectory> fonts) throws IOException {
        FontTable header = file.read(offset, 44);
        int version = header.i32(0);
        // Only complete files are compressed, never the fonts of a collection
        boolean compressed = version == WOFF && offset == 0;
        if (!compressed && Arrays.stream(FONT_VERSIONS).noneMatch(known -> known == version)) return;
        // WOFF has a longer header and also stores the compressed size of every table
        int start = offset + (compressed ? 44 : 12);
        int entrySize = compressed ? 20 : 16;
        FontTable entries = file.read(start, Math.min(header.u16(compressed ? 12 : 4), MAX_TABLES) * entrySize);
        FontDirectory font = new FontDirectory(source, file.length(), entries.length() / entrySize);
        for (int i = 0; i < font.tags.length; i++) {
            int entry = i * entrySize;
            int tableOffset = entries.i32(entry + (compressed ? 4 : 8));
            int storedLength = entries.i32(entry + (compressed ? 8 : 12));
            int length = compressed ? entries.i32(entry + 12) : storedLength;
            font.offsets[i] = tableOffset;
            if (tableOffset < 0 || tableOffset >= file.length() || length < 0) continue;
            font.tags[i] = entries.i32(entry);
            font.storedLengths[i] = (storedLength < 0) ? file.length() - tableOffset : Math.min(storedLength, file.length() - tableOffset);
            font.lengths[i] = compressed ? length : font.storedLengths[i];
        }
        fonts.add(font);
    }

    /**
     * Reads the complete file if it's small. One read is much faster than one for every table, especially from hard drives.
     *
     * @return The same tables, but in the memory. This object if the file is large.
     */
    @NotNull
    FontDirectory loadSmallFile() throws IOException {
        if (this.fileSize > MAX_SMALL_SIZE || this.source instanceof MemoryFontSource) return this;
        FontSource loaded = FontSource.of(this.source.getName(), this.source.read(0L, (int) this.fileSize));
        return new FontDirectory(loaded, this.fileSize, this.tags, this.offsets, this.storedLengths, this.lengths);
    }

    boolean has(int tag) {
        return this.getLength(tag) > 0;
    }

    /**
     * @return 0 if there is no such table.
     */
    int getLength(int tag) {
        int index = this.find(tag);
        return (index < 0) ? 0 : this.lengths[index];
    }

    private int find(int tag) {
        for (int i = 0; i < this.tags.length; i++) {
            if (this.tags[i] == tag) return i;
        }
        return -1;
    }

    /**
     * How many bytes a table can have at most, starting where it starts and going up to the next table or the end of the file.
     */
    int getMaxLength(int tag) {
        int index = this.find(tag);
        if (index < 0) return 0;
        long end = this.fileSize;
        for (int offset : this.offsets) {
            if (offset > this.offsets[index] && offset < end) end = offset;
        }
        return (int) Math.min(end - this.offsets[index], Integer.MAX_VALUE);
    }

    /**
     * Reads a table completely.
     *
     * @return Empty if there is no such table.
     */
    @NotNull
    FontTable read(int tag) throws IOException {
        return this.read(tag, getFixedLength(tag));
    }

    /**
     * Reads a table completely.
     *
     * @param minLength Reads at least that much, even if the table is shorter according to the directory. Then what follows in the file belongs to it.
     * @return Empty if there is no such table.
     */
    @NotNull
    FontTable read(int tag, int minLength) throws IOException {
        int index = this.find(tag);
        if (index < 0 || this.lengths[index] == 0) return FontTable.EMPTY;
        if (this.isCompressed(index)) return this.inflate(index);
        int length = (int) Math.min(Math.max(this.lengths[index], minLength), this.fileSize - this.offsets[index]);
        return new FontTable(this.source.read(this.offsets[index], length));
    }

    /**
     * Does the same as {@link #read(int)}, but takes the data from the blocks of the headers.
     */
    @NotNull
    FontTable read(int tag, @NotNull LazyTable headers) throws IOException {
        int index = this.find(tag);
        if (index < 0 || this.lengths[index] == 0) return FontTable.EMPTY;
        if (this.isCompressed(index)) return this.inflate(index);
        return headers.read(this.offsets[index], Math.max(this.lengths[index], getFixedLength(tag)));
    }

    /**
     * Some tables have fields that are always there. Old tools wrote shorter lengths into the directory for them.
     */
    private static int getFixedLength(int tag) {
        for (int i = 0; i < FIXED_LENGTHS.length; i += 2) {
            if (FIXED_LENGTHS[i] == tag) return FIXED_LENGTHS[i + 1];
        }
        return 0;
    }

    private boolean isCompressed(int index) {
        return this.storedLengths[index] < this.lengths[index];
    }

    /**
     * Opens a table for reading it in parts.
     */
    @NotNull
    LazyTable open(int tag) throws IOException {
        int index = this.find(tag);
        if (index < 0) return new LazyTable(this.source, 0L, 0);
        if (!this.isCompressed(index)) return new LazyTable(this.source, this.offsets[index], this.lengths[index]);
        byte[] data = this.inflate(index).getData();
        return new LazyTable(FontSource.of(this.source.getName(), data), 0L, data.length);
    }

    @NotNull
    private FontTable inflate(int index) throws IOException {
        if (this.lengths[index] > MAX_INFLATED_SIZE) return FontTable.EMPTY;
        byte[] stored = this.source.read(this.offsets[index], this.storedLengths[index]);
        // The size can be wrong, so the array only grows while there is data
        byte[] data = new byte[Math.min(this.lengths[index], Math.max(1024, stored.length * 8))];
        int length = 0;
        Inflater inflater = new Inflater();
        try {
            inflater.setInput(stored);
            while (length < this.lengths[index]) {
                if (length == data.length) data = Arrays.copyOf(data, (int) Math.min(this.lengths[index], data.length * 2L));
                int count = inflater.inflate(data, length, data.length - length);
                if (count == 0) break;
                length += count;
            }
        } catch (DataFormatException ex) {
            // Everything before the broken part is usable
        } finally {
            inflater.end();
        }
        return new FontTable((length == data.length) ? data : Arrays.copyOf(data, length));
    }

    @NotNull
    FontSource getSource() {
        return this.source;
    }

    /**
     * Finds a table by its name with 4 characters, for users of the font.
     */
    @Nullable
    FontTable find(@NotNull String name) throws IOException {
        if (name.length() != 4) return null;
        FontTable table = this.read(tag(name));
        return (table.length() == 0) ? null : table;
    }

}
