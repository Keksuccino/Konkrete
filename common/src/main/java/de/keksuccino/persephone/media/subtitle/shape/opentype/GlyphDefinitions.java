package de.keksuccino.persephone.media.subtitle.shape.opentype;

import de.keksuccino.persephone.media.subtitle.font.FontTable;
import org.jetbrains.annotations.Nullable;
import java.util.Arrays;

/**
 * The <code>GDEF</code> table: tells which glyphs are letters, ligatures and marks. Remembers the last results. Not thread-safe.
 */
public final class GlyphDefinitions {

    private static final int CACHE_SIZE = 256;

    /**
     * Some common fonts have a broken table, for example old versions of Times New Roman Italic, where the quotation mark is a mark without a width, and of Tahoma, Courier New and Padauk. They are known by
     * the sizes of their tables <code>GDEF</code>, <code>GSUB</code> and <code>GPOS</code>, three numbers per font. They work better without the table.
     */
    private static final int[] BROKEN_FONTS = {
            180, 13054, 7254, 188, 248, 3852, 188, 264, 3426, 192, 12638, 7254, 192, 12690, 7254, 430, 2874, 39374, 430, 2874, 40662, 442, 2874, 39116,
            442, 2874, 42038, 478, 3046, 41902, 490, 3046, 41638, 588, 5078, 14238, 588, 5078, 14418, 816, 7868, 17052, 816, 7868, 17138, 832, 7324, 47162,
            844, 7302, 45474, 894, 17154, 34472, 894, 17162, 33960, 898, 12554, 46470, 910, 12566, 47732, 928, 23298, 59332, 940, 23310, 60732, 964, 23836, 60072,
            976, 23832, 61456, 994, 24474, 60336, 1004, 59092, 14836, 1006, 24470, 61740, 1006, 24576, 61346, 1006, 24576, 61352, 1018, 24572, 62828, 1018, 24572, 62834,
            1046, 47030, 12600, 1046, 71788, 17112, 1046, 71790, 17862, 1058, 47032, 11818, 1058, 71794, 17514, 1058, 71796, 16770, 1330, 109904, 57938, 1330, 109904, 58972
    };

    private final FontTable table;
    private final int glyphClasses;
    private final int markClasses;
    private final int markSets;
    /** The glyph in the upper 16 bits, and its properties in the lower ones. */
    private final int[] cache = new int[CACHE_SIZE];

    /**
     * @param table The <code>GDEF</code> table. Null for a font without one.
     * @param substitutions The <code>GSUB</code> table.
     * @param positions The <code>GPOS</code> table.
     */
    public GlyphDefinitions(@Nullable FontTable table, @Nullable FontTable substitutions, @Nullable FontTable positions) {
        this.table = (table == null || isBroken(getLength(table), getLength(substitutions), getLength(positions))) ? new FontTable(new byte[0]) : table;
        boolean valid = this.table.u16(0) == 1;
        this.glyphClasses = valid ? GlyphSets.resolve(this.table, 0, 4) : 0;
        this.markClasses = valid ? GlyphSets.resolve(this.table, 0, 10) : 0;
        this.markSets = (valid && this.table.u16(2) >= 2) ? GlyphSets.resolve(this.table, 0, 12) : 0;
        // Every slot starts with a glyph that belongs to another one
        Arrays.fill(this.cache, 1 << 16);
        this.cache[1] = 0;
    }

    private static int getLength(FontTable table) {
        return (table == null) ? 0 : table.length();
    }

    private static boolean isBroken(int length, int substitutionsLength, int positionsLength) {
        for (int i = 0; i < BROKEN_FONTS.length; i += 3) {
            if (BROKEN_FONTS[i] == length && BROKEN_FONTS[i + 1] == substitutionsLength && BROKEN_FONTS[i + 2] == positionsLength) {
                return true;
            }
        }
        return false;
    }

    /**
     * If the font has classes for its glyphs. Otherwise the shaper has to guess them.
     */
    public boolean hasGlyphClasses() {
        return this.glyphClasses != 0;
    }

    /**
     * @return {@link GlyphBuffer#BASE}, {@link GlyphBuffer#LIGATURE} or {@link GlyphBuffer#MARK} with the class of the mark in the upper bits, or 0.
     */
    int getProperties(int glyph) {
        int slot = glyph & CACHE_SIZE - 1;
        int entry = this.cache[slot];
        if (entry >>> 16 != glyph) {
            entry = glyph << 16 | this.readProperties(glyph);
            this.cache[slot] = entry;
        }
        return entry & 0xFFFF;
    }

    private int readProperties(int glyph) {
        return switch (GlyphSets.getClass(this.table, this.glyphClasses, glyph)) {
            case 1 -> GlyphBuffer.BASE;
            case 2 -> GlyphBuffer.LIGATURE;
            case 3 -> GlyphBuffer.MARK | GlyphSets.getClass(this.table, this.markClasses, glyph) << 8 & GlyphBuffer.MARK_CLASS_MASK;
            default -> 0;
        };
    }

    /**
     * If a glyph is in one of the sets of marks that lookups can ask for, see {@link Lookup#USE_MARK_SET}.
     */
    boolean isInMarkSet(int set, int glyph) {
        if (this.markSets == 0 || this.table.u16(this.markSets) != 1 || set >= this.table.u16(this.markSets + 2)) {
            return false;
        }
        int offset = this.table.i32(this.markSets + 4 + set * 4);
        return offset > 0 && offset < this.table.length() && GlyphSets.getCoverageIndex(this.table, this.markSets + offset, glyph) >= 0;
    }

}
