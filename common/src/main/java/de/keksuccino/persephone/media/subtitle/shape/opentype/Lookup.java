package de.keksuccino.persephone.media.subtitle.shape.opentype;

import de.keksuccino.persephone.media.subtitle.font.FontTable;
import java.util.Arrays;

/**
 * One lookup of <code>GSUB</code> or <code>GPOS</code>: a list of subtables with the same type. Only the first one that fits to a glyph gets applied. Extension subtables are already resolved.
 */
final class Lookup {

    /** Flags of the specification. The ones for ignored glyph classes are {@link GlyphBuffer#BASE}, {@link GlyphBuffer#LIGATURE} and {@link GlyphBuffer#MARK}. */
    static final int RIGHT_TO_LEFT = 0x01;
    static final int IGNORED_CLASSES = GlyphBuffer.BASE | GlyphBuffer.LIGATURE | GlyphBuffer.MARK;
    static final int USE_MARK_SET = 0x10;
    static final int MARK_CLASS = 0xFF00;

    private static final int GSUB_CONTEXT = 5;
    private static final int GSUB_CHAINED_CONTEXT = 6;
    private static final int GSUB_EXTENSION = 7;
    private static final int GPOS_CONTEXT = 7;
    private static final int GPOS_CHAINED_CONTEXT = 8;
    private static final int GPOS_EXTENSION = 9;

    /** The type of all subtables, or 0 for a broken lookup. */
    final int type;
    /** The flags, with the number of the mark set in the upper 16 bits. */
    final int flags;
    /** Where the subtables start. */
    final int[] subtables;
    /** The glyphs at which the subtables can start to match. */
    final GlyphDigest[] digests;
    /** All of them together. */
    final GlyphDigest digest = new GlyphDigest();

    /**
     * @param offset Where the lookup table starts, or 0 if it's missing.
     */
    Lookup(LayoutTable layout, int offset) {
        FontTable table = layout.table;
        boolean positioning = layout.positioning;
        int extension = positioning ? GPOS_EXTENSION : GSUB_EXTENSION;
        int declaredType = (offset == 0) ? 0 : table.u16(offset);
        int count = (offset == 0) ? 0 : table.u16(offset + 4);
        int lookupFlags = table.u16(offset + 2);
        this.flags = lookupFlags | (((lookupFlags & USE_MARK_SET) != 0) ? table.u16(offset + 6 + count * 2) << 16 : 0);
        int maxFound = Math.min(count, layout.remainingSubtables);
        int[] offsets = new int[maxFound];
        int found = 0;
        int actualType = (declaredType == extension) ? 0 : declaredType;
        for (int i = 0; i < count && found < maxFound; i++) {
            int subtable = GlyphSets.resolve(table, offset, offset + 6 + i * 2);
            if (subtable == 0) {
                continue;
            }
            if (declaredType == extension) {
                int extensionType = table.u16(subtable + 2);
                int target = table.i32(subtable + 4);
                if (table.u16(subtable) != 1 || extensionType == extension || target <= 0 || actualType != 0 && actualType != extensionType) {
                    continue;
                }
                actualType = extensionType;
                subtable += target;
            }
            if (subtable > 0 && subtable < table.length()) {
                offsets[found++] = subtable;
            }
        }
        this.type = actualType;
        this.subtables = Arrays.copyOf(offsets, found);
        this.digests = new GlyphDigest[found];
        layout.remainingSubtables -= found;
        for (int i = 0; i < found; i++) {
            this.digests[i] = new GlyphDigest();
            if (layout.remainingCoverageEntries > 0) {
                layout.remainingCoverageEntries -= this.digests[i].addCoverage(table, findCoverage(table, this.subtables[i], this.type, positioning));
            } else {
                // A digest only makes things faster, so it can also contain too much
                this.digests[i].addAll();
            }
            this.digest.add(this.digests[i]);
        }
    }

    /**
     * The coverage table for the first glyph. It's the first field of all subtables, except for contexts that have a coverage table per glyph.
     */
    private static int findCoverage(FontTable table, int subtable, int type, boolean positioning) {
        if (table.u16(subtable) == 3) {
            if (type == (positioning ? GPOS_CONTEXT : GSUB_CONTEXT)) {
                return (table.u16(subtable + 2) == 0) ? 0 : GlyphSets.resolve(table, subtable, subtable + 6);
            }
            if (type == (positioning ? GPOS_CHAINED_CONTEXT : GSUB_CHAINED_CONTEXT)) {
                int input = subtable + 4 + table.u16(subtable + 2) * 2;
                return (table.u16(input) == 0) ? 0 : GlyphSets.resolve(table, subtable, input + 2);
            }
        }
        return GlyphSets.resolve(table, subtable, subtable + 2);
    }

}
