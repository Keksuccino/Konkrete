package de.keksuccino.persephone.media.subtitle.shape.aat;

import de.keksuccino.persephone.media.subtitle.font.FontTable;

/**
 * The <code>ankr</code> table: places on glyphs where others can get attached.
 */
final class AnchorPoints {

    private final FontTable table;
    private final LookupTable glyphs;

    AnchorPoints(FontTable table) {
        this.table = table;
        this.glyphs = new LookupTable(table, table.i32(4), 2);
    }

    /**
     * Finds a point of a glyph.
     *
     * @param point The number of the point, starting with 0 for every glyph.
     * @return Where the point is in the table, or -1 if the glyph doesn't have it. Both can be used for {@link #getX(int)} and {@link #getY(int)}. -1 counts as a point at 0, 0 there, because it leads
     * to a place in front of the table or in its header, which starts with zeros.
     */
    int find(int glyph, int point) {
        int offset = this.glyphs.get(glyph, -1);
        int points = this.table.i32(8) + offset;
        return (offset < 0 || point >= this.table.i32(points)) ? -1 : points + 4 + point * 4;
    }

    /**
     * The X coordinate of a point in units of the font.
     *
     * @param point The result of {@link #find(int, int)}.
     */
    int getX(int point) {
        return this.table.s16(point);
    }

    /**
     * The Y coordinate of a point in units of the font.
     *
     * @param point The result of {@link #find(int, int)}.
     */
    int getY(int point) {
        return this.table.s16(point + 2);
    }

}
