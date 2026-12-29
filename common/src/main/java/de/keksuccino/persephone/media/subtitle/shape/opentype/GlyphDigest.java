package de.keksuccino.persephone.media.subtitle.shape.opentype;

import de.keksuccino.persephone.media.subtitle.font.FontTable;
import org.jetbrains.annotations.NotNull;

/**
 * Remembers roughly which glyphs are in a set, to find out quickly that a lookup has nothing to do. It has three sets of 64 bits, which use different bits of the glyph number. When one of the three
 * doesn't have the glyph, it's certainly not in the set.
 */
public final class GlyphDigest {

    private static final int SHIFT_1 = 4;
    private static final int SHIFT_2 = 9;

    private long bits0;
    private long bits1;
    private long bits2;

    public void clear() {
        this.bits0 = 0L;
        this.bits1 = 0L;
        this.bits2 = 0L;
    }

    public void add(int glyph) {
        // Shifts of long values only use the lowest 6 bits of the distance
        this.bits0 |= 1L << glyph;
        this.bits1 |= 1L << (glyph >> SHIFT_1);
        this.bits2 |= 1L << (glyph >> SHIFT_2);
    }

    void add(GlyphDigest other) {
        this.bits0 |= other.bits0;
        this.bits1 |= other.bits1;
        this.bits2 |= other.bits2;
    }

    public void addRange(int first, int last) {
        this.bits0 |= getBits(first, last);
        this.bits1 |= getBits(first >> SHIFT_1, last >> SHIFT_1);
        this.bits2 |= getBits(first >> SHIFT_2, last >> SHIFT_2);
    }

    private static long getBits(int first, int last) {
        if (last - first >= 63) {
            return -1L;
        }
        // The bits from first to last, which can go over the end and continue at the lowest bit
        return Long.rotateLeft((2L << (last - first)) - 1L, first);
    }

    public void addAll() {
        this.bits0 = -1L;
        this.bits1 = -1L;
        this.bits2 = -1L;
    }

    /**
     * Adds everything in a coverage table.
     *
     * @return The number of entries that the table has.
     */
    int addCoverage(FontTable table, int coverage) {
        if (coverage == 0) {
            return 0;
        }
        int count = table.u16(coverage + 2);
        switch (table.u16(coverage)) {
            case 1 -> {
                for (int i = 0; i < count; i++) {
                    this.add(table.u16(coverage + 4 + i * 2));
                }
            }
            case 2 -> {
                for (int i = 0; i < count; i++) {
                    int first = table.u16(coverage + 4 + i * 6);
                    int last = table.u16(coverage + 6 + i * 6);
                    if (first <= last) {
                        this.addRange(first, last);
                    }
                }
            }
            default -> {
            }
        }
        return count;
    }

    public boolean mayContain(int glyph) {
        return ((this.bits0 >>> glyph) & (this.bits1 >>> (glyph >> SHIFT_1)) & (this.bits2 >>> (glyph >> SHIFT_2)) & 1L) != 0L;
    }

    public boolean mayShare(@NotNull GlyphDigest other) {
        return (this.bits0 & other.bits0) != 0L && (this.bits1 & other.bits1) != 0L && (this.bits2 & other.bits2) != 0L;
    }

}
