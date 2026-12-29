package de.keksuccino.persephone.rendering.font;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/**
 * Reads the parts of a TrueType or OpenType file that AWT doesn't tell: where its tables are, and the size of glyphs that only consist of images. Files with multiple fonts ({@code ttcf}) get read as if they only had the first one.
 */
final class OpenTypeTables {

    private static final int TAG_COLLECTION = tag("ttcf");

    private final ByteBuffer data;
    /** The start and the length of every table. */
    private final Map<Integer, TableRange> tables = new HashMap<>();
    private final int unitsPerEm;
    private final int ascender;
    private final int descender;
    private final int numberOfHMetrics;
    private final int hmtxOffset;

    private OpenTypeTables(@NotNull ByteBuffer data) {
        this.data = data.duplicate().order(ByteOrder.BIG_ENDIAN);
        int directory = 0;
        if (this.data.getInt(0) == TAG_COLLECTION) directory = this.data.getInt(12);
        int numTables = this.data.getShort(directory + 4) & 0xFFFF;
        for (int i = 0; i < numTables; i++) {
            int record = directory + 12 + (i * 16);
            int tag = this.data.getInt(record);
            int offset = this.data.getInt(record + 8);
            int length = this.data.getInt(record + 12);
            if ((offset >= 0) && (length >= 0) && (((long)offset + length) <= this.data.capacity())) this.tables.put(tag, new TableRange(offset, length));
        }
        int head = this.offsetOf("head");
        this.unitsPerEm = (head >= 0) ? Math.max(1, this.data.getShort(head + 18) & 0xFFFF) : 1000;
        int hhea = this.offsetOf("hhea");
        if (hhea >= 0) {
            this.ascender = this.data.getShort(hhea + 4);
            this.descender = this.data.getShort(hhea + 6);
            this.numberOfHMetrics = this.data.getShort(hhea + 34) & 0xFFFF;
        } else {
            this.ascender = this.unitsPerEm;
            this.descender = 0;
            this.numberOfHMetrics = 0;
        }
        this.hmtxOffset = this.offsetOf("hmtx");
    }

    private OpenTypeTables(@NotNull OpenTypeTables source, @NotNull Set<String> tags) {
        this.unitsPerEm = source.unitsPerEm;
        this.ascender = source.ascender;
        this.descender = source.descender;
        this.numberOfHMetrics = source.numberOfHMetrics;
        ByteArrayOutputStream kept = new ByteArrayOutputStream();
        for (String name : tags) {
            TableRange range = source.tables.get(tag(name));
            if (range == null) continue;
            this.tables.put(tag(name), new TableRange(kept.size(), range.length()));
            kept.write(source.data.array(), range.start(), range.length());
        }
        this.data = ByteBuffer.wrap(kept.toByteArray());
        this.hmtxOffset = this.offsetOf("hmtx");
    }

    /**
     * Returns NULL if the data is no font.
     */
    @Nullable
    static OpenTypeTables parse(@NotNull byte[] fontData) {
        if (fontData.length < 12) return null;
        try {
            return new OpenTypeTables(ByteBuffer.wrap(fontData));
        } catch (IndexOutOfBoundsException ex) {
            return null;
        }
    }

    /**
     * A copy that only has some of the tables, so it doesn't need the memory for the whole file. The metrics of the font stay the same.
     */
    @NotNull
    OpenTypeTables copyOnly(@NotNull Set<String> tags) {
        return new OpenTypeTables(this, tags);
    }

    static int tag(@NotNull String tag) {
        return (tag.charAt(0) << 24) | (tag.charAt(1) << 16) | (tag.charAt(2) << 8) | tag.charAt(3);
    }

    boolean has(@NotNull String tag) {
        return this.tables.containsKey(tag(tag));
    }

    /**
     * Where a table starts in {@link #data()}, or -1 if the font doesn't have it.
     */
    int offsetOf(@NotNull String tag) {
        TableRange range = this.tables.get(tag(tag));
        return (range != null) ? range.start() : -1;
    }

    /**
     * The whole file or the copied tables, as big-endian.
     */
    @NotNull
    ByteBuffer data() {
        return this.data;
    }

    /** How many units of the font are as long as the text size, mostly 1000 or 2048. The real size of something is {@code units / unitsPerEm * textSize}. */
    int unitsPerEm() {
        return this.unitsPerEm;
    }

    /** The top of a line above the baseline, in the units of the font. */
    int ascender() {
        return this.ascender;
    }

    /** The bottom of a line, in the units of the font. It's negative, because it's below the baseline. */
    int descender() {
        return this.descender;
    }

    /**
     * How wide a glyph is, in the units of the font.
     */
    int advanceWidth(int glyphId) {
        if ((this.hmtxOffset < 0) || (this.numberOfHMetrics <= 0) || (glyphId < 0)) return this.unitsPerEm;
        int metric = Math.min(glyphId, this.numberOfHMetrics - 1);
        return this.data.getShort(this.hmtxOffset + (metric * 4)) & 0xFFFF;
    }

    int numGlyphs() {
        int maxp = this.offsetOf("maxp");
        return (maxp >= 0) ? (this.data.getShort(maxp + 4) & 0xFFFF) : 0;
    }

    private record TableRange(int start, int length) {
    }

}
