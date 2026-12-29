package de.keksuccino.persephone.media.subtitle.shape.aat;

import de.keksuccino.persephone.media.subtitle.font.FontTable;
import de.keksuccino.persephone.media.subtitle.shape.opentype.GlyphBuffer;
import de.keksuccino.persephone.media.subtitle.shape.opentype.GlyphDigest;
import java.util.function.IntPredicate;

/**
 * A lookup table: gives single glyphs a number, for example a class or another glyph. It has nothing to do with the lookups of OpenType.
 */
final class LookupTable {

    /** The formats. All others don't exist in fonts, and count as empty. */
    private static final int ALL_GLYPHS = 0;
    private static final int SEGMENTS = 2;
    private static final int SEGMENTS_WITH_ARRAYS = 4;
    private static final int LIST = 6;
    private static final int TRIMMED_ARRAY = 8;

    private final FontTable table;
    private final int start;
    private final int format;
    private final int valueSize;
    /** Where the values start, or the entries that get searched. */
    private final int data;
    /** Number of values or entries. */
    private final int count;
    /** The size of an entry. */
    private final int entrySize;
    /** The glyph that the first value of an array belongs to. */
    private final int first;

    /**
     * @param valueSize 2 or 4 bytes.
     */
    LookupTable(FontTable table, int start, int valueSize) {
        this.table = table;
        this.start = start;
        this.valueSize = valueSize;
        this.format = table.u16(start);
        boolean trimmed = this.format == TRIMMED_ARRAY;
        this.first = trimmed ? table.u16(start + 2) : 0;
        this.entrySize = table.u16(start + 2);
        this.data = start + (trimmed ? 6 : this.isSearched() ? 12 : 2);
        this.count = trimmed || this.isSearched() ? table.u16(start + 4) : (this.format == ALL_GLYPHS) ? GlyphBuffer.DELETED_GLYPH : 0;
    }

    /**
     * The class table of the old state tables, which is a trimmed array of bytes without a format number.
     */
    LookupTable(FontTable table, int start) {
        this.table = table;
        this.start = start;
        this.valueSize = 1;
        this.format = TRIMMED_ARRAY;
        this.first = table.u16(start);
        this.entrySize = 0;
        this.data = start + 4;
        this.count = table.u16(start + 2);
    }

    private boolean isSearched() {
        return this.format == SEGMENTS || this.format == SEGMENTS_WITH_ARRAYS || this.format == LIST;
    }

    private int read(int offset) {
        return (this.valueSize == 2) ? this.table.u16(offset) : (this.valueSize == 1) ? this.table.u8(offset) : this.table.i32(offset);
    }

    /**
     * @param missing The result for glyphs that aren't in the table. Deleted ones never are.
     */
    int get(int glyph, int missing) {
        if (glyph == GlyphBuffer.DELETED_GLYPH) {
            return missing;
        }
        if (!this.isSearched()) {
            int index = glyph - this.first;
            int offset = this.data + index * this.valueSize;
            return (index >= 0 && index < this.count && offset < this.table.length()) ? this.read(offset) : missing;
        }
        int low = 0;
        int high = this.count - 1;
        while (low <= high) {
            int middle = (low + high) >>> 1;
            int entry = this.data + middle * this.entrySize;
            // All entries start with their last glyph, and are sorted by it
            if (this.table.u16(entry) < glyph) {
                low = middle + 1;
            } else if (this.getFirst(entry) > glyph) {
                high = middle - 1;
            } else {
                return this.getValue(entry, glyph);
            }
        }
        return missing;
    }

    private int getFirst(int entry) {
        return this.table.u16((this.format == LIST) ? entry : entry + 2);
    }

    private int getValue(int entry, int glyph) {
        return switch (this.format) {
            case LIST -> this.read(entry + 2);
            case SEGMENTS -> this.read(entry + 4);
            default -> this.read(this.start + this.table.u16(entry + 4) + (glyph - this.getFirst(entry)) * this.valueSize);
        };
    }

    /**
     * Adds all glyphs of the table that have certain values to a digest.
     *
     * @param end The end of the subtable. Broken fonts can have many of them that use the same lookup table far away, which would take seconds. So then, every glyph counts.
     */
    void collectGlyphs(GlyphDigest digest, int end, IntPredicate values) {
        int size = this.isSearched() ? this.entrySize : this.valueSize;
        // The format for all glyphs doesn't tell where it ends
        int count = (this.format == ALL_GLYPHS) ? Math.min(this.count, (end - this.data) / size) : this.count;
        if (this.data + (long) count * size > end) {
            digest.addAll();
            return;
        }
        for (int i = 0; i < count; i++) {
            int offset = this.data + i * size;
            if (!this.isSearched()) {
                if (values.test(this.read(offset))) {
                    digest.add(this.first + i);
                }
                continue;
            }
            int first = this.getFirst(offset);
            int last = this.table.u16(offset);
            if (first <= last && (this.format == SEGMENTS_WITH_ARRAYS || values.test(this.getValue(offset, first)))) {
                // The glyphs of a segment with an array can have different values, but a digest may contain too much
                digest.addRange(first, last);
            }
        }
    }

}
