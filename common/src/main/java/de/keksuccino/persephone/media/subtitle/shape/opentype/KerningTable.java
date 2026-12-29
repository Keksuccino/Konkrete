package de.keksuccino.persephone.media.subtitle.shape.opentype;

import de.keksuccino.persephone.media.subtitle.font.FontTable;
import org.jetbrains.annotations.NotNull;

/**
 * The <code>kern</code> table, which older fonts have instead of <code>GPOS</code>: distances between pairs of glyphs. There is a version of Microsoft with 16-bit numbers in its headers, and one of Apple
 * with 32-bit ones.
 */
public final class KerningTable {

    /** Flags of a subtable, which are called coverage in the specification. The ones without Apple in their name are for the version of Microsoft. This one: it's for horizontal text. */
    private static final int HORIZONTAL = 0x01;
    /** Moves glyphs up and down instead of along the line. */
    private static final int CROSS_STREAM = 0x04;
    /** It's only for vertical text. */
    private static final int APPLE_VERTICAL = 0x8000;
    /** Moves glyphs up and down instead of along the line. */
    private static final int APPLE_CROSS_STREAM = 0x4000;
    /** Only for variable fonts. */
    private static final int APPLE_VARIATION = 0x2000;

    private static final int MAX_SUBTABLES = 256;

    private final FontTable table;
    /** For every usable subtable: where it starts, where its data starts, and its format. */
    private final int[] starts;
    private final int[] data;
    private final int[] formats;
    private final int count;

    public KerningTable(@NotNull FontTable table) {
        this.table = table;
        boolean apple = table.u16(0) == 1;
        int subtableCount = Math.min(apple ? table.i32(4) : table.u16(2), MAX_SUBTABLES);
        int[] starts = new int[Math.max(0, subtableCount)];
        int[] data = new int[starts.length];
        int[] formats = new int[starts.length];
        int position = apple ? 8 : 4;
        int found = 0;
        for (int i = 0; i < starts.length && position < table.length(); i++) {
            int length = apple ? table.i32(position) : table.u16(position + 2);
            int coverage = table.u16(position + 4);
            // Distances across the line and vertical ones don't matter for horizontal text
            boolean usable = apple ? (coverage & (APPLE_VERTICAL | APPLE_CROSS_STREAM | APPLE_VARIATION)) == 0 : (coverage & (HORIZONTAL | CROSS_STREAM)) == HORIZONTAL;
            if (usable) {
                starts[found] = position;
                data[found] = position + (apple ? 8 : 6);
                formats[found++] = apple ? coverage & 0xFF : coverage >> 8;
            }
            if (length <= 0) {
                break;
            }
            position += length;
        }
        this.starts = starts;
        this.data = data;
        this.formats = formats;
        this.count = found;
    }

    /**
     * Changes the distances between all neighbors. The glyphs need their normal advances before, and {@link LookupEngine#startRun} must have been called for the text.
     *
     * @param mask See {@link LookupEngine#applyKerning}.
     * @param backwards If the glyphs in the buffer go from right to left.
     */
    public void apply(@NotNull LookupEngine engine, int mask, boolean backwards) {
        for (int i = 0; i < this.count; i++) {
            int subtable = i;
            engine.applyKerning((left, right) -> this.getKerning(subtable, left, right), mask, backwards);
        }
    }

    private int getKerning(int subtable, int left, int right) {
        int data = this.data[subtable];
        return switch (this.formats[subtable]) {
            case 0 -> this.findPair(data, left, right);
            case 2 -> this.findClasses(this.starts[subtable], data, left, right);
            case 3 -> this.findIndex(data, left, right);
            default -> 0;
        };
    }

    /**
     * Format 0: sorted pairs. Large tables have a wrong length, because it only has 16 bits, so it doesn't get checked.
     */
    private int findPair(int data, int left, int right) {
        int key = left << 16 | right;
        int low = 0;
        int high = this.table.u16(data) - 1;
        while (low <= high) {
            int middle = (low + high) >>> 1;
            int pair = data + 8 + middle * 6;
            int order = Integer.compareUnsigned(this.table.i32(pair), key);
            if (order == 0) {
                return this.table.s16(pair + 4);
            }
            if (order < 0) {
                low = middle + 1;
            } else {
                high = middle - 1;
            }
        }
        return 0;
    }

    /**
     * Format 2: a matrix with classes of glyphs. The classes are offsets already: the one of the row from the start of the subtable, and the one of the column inside of the row.
     */
    private int findClasses(int start, int data, int left, int right) {
        int array = this.table.u16(data + 6);
        int offset = this.getClassOffset(start + this.table.u16(data + 2), left) + this.getClassOffset(start + this.table.u16(data + 4), right);
        return (offset < array) ? 0 : this.table.s16(start + offset);
    }

    private int getClassOffset(int classes, int glyph) {
        int index = glyph - this.table.u16(classes);
        return (index >= 0 && index < this.table.u16(classes + 2)) ? this.table.u16(classes + 4 + index * 2) : 0;
    }

    /**
     * Format 3: like format 2, but with small numbers and a list of all distances.
     */
    private int findIndex(int data, int left, int right) {
        int glyphCount = this.table.u16(data);
        int valueCount = this.table.u8(data + 2);
        int leftCount = this.table.u8(data + 3);
        int rightCount = this.table.u8(data + 4);
        if (left >= glyphCount || right >= glyphCount) {
            return 0;
        }
        int values = data + 6;
        int leftClasses = values + valueCount * 2;
        int rightClasses = leftClasses + glyphCount;
        int leftClass = this.table.u8(leftClasses + left);
        int rightClass = this.table.u8(rightClasses + right);
        if (leftClass >= leftCount || rightClass >= rightCount) {
            return 0;
        }
        int index = this.table.u8(rightClasses + glyphCount + leftClass * rightCount + rightClass);
        return (index < valueCount) ? this.table.s16(values + index * 2) : 0;
    }

}
