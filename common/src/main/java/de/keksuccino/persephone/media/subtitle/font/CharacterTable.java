package de.keksuccino.persephone.media.subtitle.font;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.BitSet;

/**
 * One encoding of a <code>cmap</code> table: turns character codes into glyphs. What the codes mean depends on the platform and encoding, see {@link CharacterMap}. Broken tables only cause missing characters.
 */
final class CharacterTable {

    private final FontTable table;
    /** Where the subtable starts in the <code>cmap</code> table. */
    private final int start;
    private final int format;
    /** Number of segments (format 4), groups (8, 12, 13), or codes (6, 10). */
    private final int count;
    /** If the segments are in order, so a binary search finds the right one. */
    private final boolean sorted;

    private CharacterTable(@NotNull FontTable table, int start, int format) {
        this.table = table;
        this.start = start;
        this.format = format;
        this.count = switch (format) {
            case 4 -> Math.min(table.u16(start + 6) / 2, (table.length() - start - 16) / 8);
            case 6 -> table.u16(start + 8);
            case 8 -> limitGroups(table, start + 8204, 12);
            case 10 -> Math.max(0, table.i32(start + 16));
            case 12, 13 -> limitGroups(table, start + 12, 12);
            default -> 0;
        };
        this.sorted = this.isSorted();
    }

    private static int limitGroups(@NotNull FontTable table, int position, int size) {
        return Math.max(0, Math.min(table.i32(position), (table.length() - position - 4) / size));
    }

    /**
     * @return NULL if the format isn't one for normal characters.
     */
    @Nullable
    static CharacterTable open(@NotNull FontTable table, int start) {
        if (start <= 0 || start >= table.length() - 6) return null;
        int format = table.u16(start);
        return switch (format) {
            case 0, 2, 4, 6, 8, 10, 12, 13 -> new CharacterTable(table, start, format);
            default -> null;
        };
    }

    private boolean isSorted() {
        if (this.format == 4) {
            for (int i = 1; i < this.count; i++) {
                if (this.segmentStart(i) <= this.segmentEnd(i - 1)) return false;
            }
        } else if (this.format >= 8 && this.format != 10) {
            for (int i = 1; i < this.count; i++) {
                if (Integer.compareUnsigned(this.table.i32(this.group(i)), this.table.i32(this.group(i - 1) + 4)) <= 0) return false;
            }
        }
        return true;
    }

    /**
     * @return 0 if there is no glyph for the code. The result can be larger than the number of glyphs in a broken font.
     */
    int find(int code) {
        if (code < 0) return 0;
        return switch (this.format) {
            case 0 -> (code < 256) ? this.table.u8(this.start + 6 + code) : 0;
            case 2 -> this.findMixed(code);
            case 4 -> (code <= 0xFFFF) ? this.findInSegments(code) : 0;
            case 6 -> this.findInArray(code - this.table.u16(this.start + 6), this.start + 10);
            case 10 -> this.findInArray(code - this.table.i32(this.start + 12), this.start + 20);
            default -> this.findInGroups(code);
        };
    }

    /**
     * Adds every area with 256 codes that contains a part of the table.
     */
    void addPages(@NotNull BitSet pages) {
        switch (this.format) {
            case 0 -> pages.set(0);
            case 4 -> {
                for (int i = 0; i < this.count; i++) addPages(pages, this.segmentStart(i), this.segmentEnd(i));
            }
            case 6, 10 -> {
                int first = (this.format == 6) ? this.table.u16(this.start + 6) : this.table.i32(this.start + 12);
                addPages(pages, first, (int) Math.min(first + this.count - 1L, Character.MAX_CODE_POINT));
            }
            case 8, 12, 13 -> {
                for (int i = 0; i < this.count; i++) addPages(pages, this.table.i32(this.group(i)), this.table.i32(this.group(i) + 4));
            }
            default -> {
                // Format 2 only exists for old encodings
            }
        }
    }

    private static void addPages(@NotNull BitSet pages, int first, int last) {
        // Broken tables can start or end anywhere
        last = Math.min(last, Character.MAX_CODE_POINT);
        if (first >= 0 && first <= last) pages.set(first >> 8, (last >> 8) + 1);
    }

    private int findInArray(int index, int array) {
        return (index >= 0 && index < this.count) ? this.table.u16(array + index * 2) : 0;
    }

    /**
     * Format 2, for encodings where some characters have one byte and others have two. The high byte picks a list for the low byte.
     */
    private int findMixed(int code) {
        if (code > 0xFFFF) return 0;
        int high = code >> 8;
        int key = this.table.u16(this.start + 6 + ((high == 0) ? code : high) * 2);
        // A single byte is only a character if it isn't the first half of others
        if ((high == 0) != (key == 0)) return 0;
        int header = this.start + 518 + key;
        int index = (code & 0xFF) - this.table.u16(header);
        if (index < 0 || index >= this.table.u16(header + 2)) return 0;
        int rangeOffset = this.table.u16(header + 6);
        if (rangeOffset == 0) return 0;
        int glyph = this.table.u16(header + 6 + rangeOffset + index * 2);
        return (glyph == 0) ? 0 : (glyph + this.table.u16(header + 4)) & 0xFFFF;
    }

    private int segmentEnd(int segment) {
        return this.table.u16(this.start + 14 + segment * 2);
    }

    private int segmentStart(int segment) {
        return this.table.u16(this.start + 16 + (this.count + segment) * 2);
    }

    /**
     * Format 4, the usual one.
     */
    private int findInSegments(int code) {
        if (!this.sorted) {
            // Some fonts have segments that overlap or aren't in order
            for (int i = 0; i < this.count; i++) {
                if (code < this.segmentStart(i) || code > this.segmentEnd(i)) continue;
                int glyph = this.findInSegment(i, code);
                if (glyph != 0) return glyph;
            }
            return 0;
        }
        int low = 0;
        int high = this.count - 1;
        while (low < high) {
            int middle = (low + high) >>> 1;
            if (this.segmentEnd(middle) < code) low = middle + 1;
            else high = middle;
        }
        return (low < this.count && code >= this.segmentStart(low) && code <= this.segmentEnd(low)) ? this.findInSegment(low, code) : 0;
    }

    private int findInSegment(int segment, int code) {
        int delta = this.table.u16(this.start + 16 + (this.count * 2 + segment) * 2);
        int position = this.start + 16 + (this.count * 3 + segment) * 2;
        int rangeOffset = this.table.u16(position);
        // Broken fonts have this value in their last segment, which only exists for the code 0xFFFF
        if (rangeOffset == 0xFFFF) return 0;
        if (rangeOffset == 0) return (code + delta) & 0xFFFF;
        // The offset counts from its own position
        int glyph = this.table.u16(position + rangeOffset + (code - this.segmentStart(segment)) * 2);
        return (glyph == 0) ? 0 : (glyph + delta) & 0xFFFF;
    }

    private int group(int index) {
        return this.start + ((this.format == 8) ? 8208 : 16) + index * 12;
    }

    /**
     * The formats 8, 12 and 13, for characters outside of the first 65536.
     */
    private int findInGroups(int code) {
        if (!this.sorted) {
            for (int i = 0; i < this.count; i++) {
                int glyph = this.findInGroup(i, code);
                if (glyph != 0) return glyph;
            }
            return 0;
        }
        int low = 0;
        int high = this.count - 1;
        while (low < high) {
            int middle = (low + high) >>> 1;
            if (Integer.compareUnsigned(this.table.i32(this.group(middle) + 4), code) < 0) low = middle + 1;
            else high = middle;
        }
        return (low < this.count) ? this.findInGroup(low, code) : 0;
    }

    private int findInGroup(int index, int code) {
        int group = this.group(index);
        int first = this.table.i32(group);
        if (first < 0 || code < first || Integer.compareUnsigned(code, this.table.i32(group + 4)) > 0) return 0;
        int glyph = this.table.i32(group + 8);
        // In format 13, all characters of a group have the same glyph
        return (this.format == 13) ? glyph : glyph + code - first;
    }

}
