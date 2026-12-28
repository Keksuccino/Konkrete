package de.keksuccino.persephone.rendering.font;

import de.keksuccino.persephone.math.MathUtils;
import it.unimi.dsi.fastutil.ints.IntArrayList;

/**
 * Finds free areas for glyphs in a page of the {@link GlyphAtlas}. The page gets filled with rows from top to bottom, and every glyph goes into the row where it wastes the least space.
 */
final class AtlasPacker {

    static final long NO_SPACE = -1L;
    /** Row heights are a multiple of this, so glyphs that are nearly equally high share their rows. */
    private static final int ROW_HEIGHT_STEP = 4;

    private final int width;
    private final int height;
    private final IntArrayList rowY = new IntArrayList();
    private final IntArrayList rowHeights = new IntArrayList();
    private final IntArrayList usedRowWidths = new IntArrayList();
    private int nextRowY;

    AtlasPacker(int width, int height) {
        this.width = width;
        this.height = height;
    }

    /**
     * Reserves an area.
     *
     * @return the position, which {@link #x(long)} and {@link #y(long)} can read, or {@link #NO_SPACE} if the page is full
     */
    long allocate(int width, int height) {
        if ((width <= 0) || (height <= 0) || (width > this.width) || (height > this.height)) return NO_SPACE;
        int row = this.findRow(width, height);
        if (row < 0) {
            int rowHeight = Math.min(this.height, MathUtils.ceilToStep(height, ROW_HEIGHT_STEP));
            if ((this.nextRowY + rowHeight) > this.height) return NO_SPACE;
            row = this.rowY.size();
            this.rowY.add(this.nextRowY);
            this.rowHeights.add(rowHeight);
            this.usedRowWidths.add(0);
            this.nextRowY += rowHeight;
        }
        int x = this.usedRowWidths.getInt(row);
        this.usedRowWidths.set(row, x + width);
        return ((long)x << 32) | this.rowY.getInt(row);
    }

    private int findRow(int width, int height) {
        int best = -1;
        int leastWaste = Integer.MAX_VALUE;
        for (int row = 0; row < this.rowY.size(); row++) {
            int waste = this.rowHeights.getInt(row) - height;
            // High rows are only for high glyphs, because small ones would fill them up quickly
            boolean fits = (waste >= 0) && (waste <= Math.max(ROW_HEIGHT_STEP, height / 2)) && ((this.usedRowWidths.getInt(row) + width) <= this.width);
            if (fits && (waste < leastWaste)) {
                best = row;
                leastWaste = waste;
            }
        }
        return best;
    }

    static int x(long position) {
        return (int)(position >>> 32);
    }

    static int y(long position) {
        return (int)position;
    }

}
