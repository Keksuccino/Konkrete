package de.keksuccino.persephone.media.subtitle.shape.opentype;

import de.keksuccino.persephone.media.subtitle.font.FontTable;
import java.util.Arrays;

/**
 * One lookup of <code>GSUB</code> or <code>GPOS</code>: a list of subtables with the same type. Only the first one that fits to a glyph gets applied. Large fonts can have extension subtables, which
 * only tell where the real subtable is. This class already replaces them with the real ones.
 */
final class Lookup {

    /**
     * A flag that only matters for letters that are connected like in handwriting. With it, the last letter stays on the line, and each one before it gets attached to the next one. Without it, the
     * first letter stays, and each one behind it gets attached to the one before. It has nothing to do with the direction of the text.
     */
    static final int RIGHT_TO_LEFT = 0x01;
    /** The flags for kinds of glyphs that the lookup ignores: {@link GlyphBuffer#BASE}, {@link GlyphBuffer#LIGATURE} and {@link GlyphBuffer#MARK}. */
    static final int IGNORED_CLASSES = GlyphBuffer.BASE | GlyphBuffer.LIGATURE | GlyphBuffer.MARK;
    /** The lookup ignores all marks that aren't in a certain set of the <code>GDEF</code> table. The number of the set is in the upper 16 bits of {@link #flags}. */
    static final int USE_MARK_SET = 0x10;
    /** If these bits aren't 0, the lookup ignores all marks that have another class than this one, see {@link GlyphBuffer#MARK_CLASS_MASK}. */
    static final int MARK_CLASS = 0xFF00;

    private static final int GSUB_CONTEXT = 5;
    private static final int GSUB_CHAINED_CONTEXT = 6;
    private static final int GSUB_EXTENSION = 7;
    private static final int GPOS_CONTEXT = 7;
    private static final int GPOS_CHAINED_CONTEXT = 8;
    private static final int GPOS_EXTENSION = 9;

    /**
     * The type of all subtables, or 0 for a broken lookup. The same number means something else in both tables, for example 4 is a ligature in <code>GSUB</code>, but a mark on a letter in
     * <code>GPOS</code>. All types are in {@link Substitutions#apply(int, int)} and {@link Positionings#apply(int, int)}, except type 8 of <code>GSUB</code>, which is
     * {@link Substitutions#applyReverse(int, int)}.
     */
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
