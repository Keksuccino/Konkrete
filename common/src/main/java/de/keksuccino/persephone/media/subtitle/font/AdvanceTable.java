package de.keksuccino.persephone.media.subtitle.font;

import org.jetbrains.annotations.NotNull;

/**
 * How far the next glyph is away (advance) and where the shape of a glyph starts (bearing), for all glyphs of a font and in units of the font. That's in the table <code>hmtx</code> for horizontal or
 * <code>vmtx</code> for vertical text. Everything is 0 without this table.
 *
 * @param count How many glyphs have an own advance. All others have the one of the last of them.
 */
record AdvanceTable(@NotNull FontTable table, int count) {

    int getAdvance(int glyph) {
        // Every entry has the advance and the bearing, 2 bytes each
        return this.table.u16(Math.min(glyph, this.count - 1) * 4);
    }

    /**
     * Distance from the start of a glyph to its left (or upper) edge.
     */
    int getBearing(int glyph) {
        if (this.count == 0) return 0;
        // The bearings of the glyphs without an own advance follow behind the entries
        return (glyph < this.count) ? this.table.s16(glyph * 4 + 2) : this.table.s16(this.count * 4 + (glyph - this.count) * 2);
    }

}
