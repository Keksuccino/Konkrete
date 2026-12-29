package de.keksuccino.persephone.media.subtitle.font;

import org.jetbrains.annotations.NotNull;

/**
 * Format 14 of the <code>cmap</code> table: other shapes of the same characters, chosen by a variation selector behind the character. Mostly for old forms of Chinese characters, and for emojis.
 */
final class VariationTable {

    private static final int RECORD_SIZE = 11;

    private final FontTable table;
    private final int start;
    private final int count;

    VariationTable(@NotNull FontTable table, int start) {
        this.table = table;
        this.start = start;
        this.count = Math.max(0, Math.min(table.i32(start + 6), (table.length() - start - 10) / RECORD_SIZE));
    }

    /**
     * @param normalGlyph The glyph of the character without the selector.
     * @return 0 if the font doesn't know the combination.
     */
    int find(int codepoint, int selector, int normalGlyph) {
        int record = this.search(this.start + 10, this.count, RECORD_SIZE, selector);
        if (record < 0) return 0;
        int defaults = this.table.i32(record + 3);
        // Ranges of characters whose normal glyph is the right one: 3 bytes for the first character, 1 byte for how many follow it
        if (defaults > 0) {
            int range = this.searchLast(this.start + defaults + 4, this.table.i32(this.start + defaults), 4, codepoint);
            if (range >= 0 && codepoint <= this.table.u24(range) + this.table.u8(range + 3)) return normalGlyph;
        }
        int others = this.table.i32(record + 7);
        if (others <= 0) return 0;
        int mapping = this.search(this.start + others + 4, this.table.i32(this.start + others), 5, codepoint);
        return (mapping < 0) ? 0 : this.table.u16(mapping + 3);
    }

    /**
     * Position of the entry that starts with exactly this value, or -1.
     */
    private int search(int position, int count, int size, int value) {
        int entry = this.searchLast(position, count, size, value);
        return (entry >= 0 && this.table.u24(entry) == value) ? entry : -1;
    }

    /**
     * Position of the last entry that starts with this value or a smaller one, or -1.
     */
    private int searchLast(int position, int count, int size, int value) {
        int low = 0;
        int high = Math.max(0, Math.min(count, (this.table.length() - position) / size)) - 1;
        while (low <= high) {
            int middle = (low + high) >>> 1;
            if (this.table.u24(position + middle * size) <= value) low = middle + 1;
            else high = middle - 1;
        }
        return (high < 0) ? -1 : position + high * size;
    }

}
