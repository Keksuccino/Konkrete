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
     * @return Where the point is in the table, or -1 if the glyph doesn't have it. That counts as a point at 0, 0.
     */
    int find(int glyph, int point) {
        int offset = this.glyphs.get(glyph, -1);
        int points = this.table.i32(8) + offset;
        return (offset < 0 || point >= this.table.i32(points)) ? -1 : points + 4 + point * 4;
    }

    int getX(int point) {
        return this.table.s16(point);
    }

    int getY(int point) {
        return this.table.s16(point + 2);
    }

}
