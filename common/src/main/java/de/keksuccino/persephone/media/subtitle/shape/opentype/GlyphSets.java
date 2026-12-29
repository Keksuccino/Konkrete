package de.keksuccino.persephone.media.subtitle.shape.opentype;

import de.keksuccino.persephone.media.subtitle.font.FontTable;

/**
 * The two ways in which layout tables describe sets of glyphs:
 * <ul>
 *     <li>A coverage table is a sorted list of the glyphs that a subtable is for. The place of a glyph in it, starting with 0, is the coverage index. Subtables have their data for the single glyphs
 *     in the same order, so the index tells where it is.</li>
 *     <li>A class definition gives every glyph a number, so that a rule can be for a whole group of glyphs. All glyphs that aren't in it have the class 0.</li>
 * </ul>
 *
 * Offset 0 stands for a missing table everywhere, because every table starts with a header.
 */
final class GlyphSets {

    /**
     * Reads an offset that starts at another table.
     *
     * @return Where the target starts, or 0 if there is none.
     */
    static int resolve(FontTable table, int base, int position) {
        int offset = table.u16(position);
        return (offset == 0) ? 0 : base + offset;
    }

    /**
     * Finds a glyph in a coverage table.
     *
     * @param coverage Where the table starts, or 0 if it's missing.
     * @return The place of the glyph in the list, which is the index of its data in the subtable. -1 if it isn't in there.
     */
    static int getCoverageIndex(FontTable table, int coverage, int glyph) {
        if (coverage == 0) {
            return -1;
        }
        int low = 0;
        int high = table.u16(coverage + 2) - 1;
        switch (table.u16(coverage)) {
            case 1 -> {
                while (low <= high) {
                    int middle = (low + high) >>> 1;
                    int candidate = table.u16(coverage + 4 + middle * 2);
                    if (candidate == glyph) {
                        return middle;
                    }
                    if (candidate < glyph) {
                        low = middle + 1;
                    } else {
                        high = middle - 1;
                    }
                }
            }
            case 2 -> {
                int range = findRange(table, coverage + 4, high, glyph);
                if (range >= 0) {
                    return table.u16(range + 4) + glyph - table.u16(range);
                }
            }
            default -> {
            }
        }
        return -1;
    }

    /**
     * Finds the class of a glyph. All glyphs that aren't in the table have the class 0.
     *
     * @param definition Where the class definition starts, or 0 if it's missing.
     */
    static int getClass(FontTable table, int definition, int glyph) {
        if (definition == 0) {
            return 0;
        }
        switch (table.u16(definition)) {
            case 1 -> {
                int index = glyph - table.u16(definition + 2);
                return (index >= 0 && index < table.u16(definition + 4)) ? table.u16(definition + 6 + index * 2) : 0;
            }
            case 2 -> {
                int range = findRange(table, definition + 4, table.u16(definition + 2) - 1, glyph);
                return (range >= 0) ? table.u16(range + 4) : 0;
            }
            default -> {
                return 0;
            }
        }
    }

    /**
     * Searches in sorted records with the first glyph, the last glyph and a value.
     *
     * @return The position of the record, or -1.
     */
    private static int findRange(FontTable table, int records, int high, int glyph) {
        int low = 0;
        while (low <= high) {
            int middle = (low + high) >>> 1;
            int record = records + middle * 6;
            if (glyph < table.u16(record)) {
                high = middle - 1;
            } else if (glyph > table.u16(record + 2)) {
                low = middle + 1;
            } else {
                return record;
            }
        }
        return -1;
    }

    private GlyphSets() {
    }

}
