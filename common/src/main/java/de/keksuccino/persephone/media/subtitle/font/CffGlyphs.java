package de.keksuccino.persephone.media.subtitle.font;

import de.keksuccino.persephone.media.subtitle.raster.Outline;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;

/**
 * Glyphs in the PostScript format, out of the table <code>CFF </code> or its newer version <code>CFF2</code>.<br><br>
 *
 * Every glyph is a small program that draws its lines and curves, and {@link CharstringInterpreter} runs it. Programs share code in subroutines. The global ones are for all glyphs, the others only
 * for a group of them, see {@link FontDict}.<br><br>
 *
 * The table consists of lists ({@link CffIndex}) and settings ({@link CffDict}). A few of them follow directly behind the header: names, the settings of the font (the top DICT), texts, and the global
 * subroutines. <code>CFF2</code> has no names and no texts there. The settings contain the offsets of everything else, like the programs.
 */
final class CffGlyphs implements GlyphShapes {

    static final double[] IDENTITY = {1.0D, 0.0D, 0.0D, 1.0D, 0.0D, 0.0D};
    /**
     * The names of the glyphs in the standard encoding of Adobe, as ranges with three numbers each: the first code, how many codes the range has, and the number of the name that belongs to the first
     * code. The next codes have the next names. Only accented characters that are made of two other glyphs need this, because they contain the codes of these two.
     */
    private static final int[] STANDARD_ENCODING = {32, 95, 1, 161, 15, 96, 177, 4, 111, 182, 8, 115, 191, 1, 123, 193, 8, 124, 202, 2, 132, 205, 4, 134, 225, 1, 138, 227, 1, 139, 232, 4, 140, 241, 1, 144, 245, 1, 145, 248, 4, 146};

    private final CffIndex programs;
    private final CffIndex globalSubroutines;
    /** Most fonts have one. Fonts for East Asian languages have several, and every glyph belongs to one of them. */
    private final FontDict[] fontDicts;
    /** Tells for every glyph which of the {@link #fontDicts} it belongs to. Empty if there is only one. */
    private final FontTable fontDictSelect;
    /** The name of every glyph. Empty for the predefined character sets, which nobody uses in OpenType fonts. */
    private final FontTable charset;
    /** See {@link #readVariationCounts(LazyTable, int)}. */
    private final int[] variationCounts;
    private final CharstringInterpreter interpreter = new CharstringInterpreter();
    private final Outline boundsOutline = new Outline();

    /**
     * @param unitsPerEm Size of the em square of the font, which the matrices of the glyphs relate to.
     */
    CffGlyphs(@NotNull LazyTable table, boolean version2, int unitsPerEm) throws IOException {
        FontTable header = table.read(0, 5);
        CffDict top;
        int position = header.u8(2);
        if (version2) {
            int length = header.u16(3);
            top = new CffDict(table.read(position, length));
            position += length;
        } else {
            CffIndex names = CffIndex.read(table, position, false);
            CffIndex tops = CffIndex.read(table, names.getEnd(), false);
            top = new CffDict(tops.get(0));
            CffIndex strings = CffIndex.read(table, tops.getEnd(), false);
            position = strings.getEnd();
        }
        this.globalSubroutines = CffIndex.read(table, position, version2);
        this.programs = CffIndex.read(table, top.getInt(CffDict.CHAR_STRINGS, 0), version2);
        this.variationCounts = readVariationCounts(table, top.getInt(CffDict.VARIATION_STORE, 0));
        double[] topMatrix = top.getMatrix();
        double topUnits = (topMatrix == null) ? unitsPerEm : 1.0D / topMatrix[3];
        if (version2 || top.has(CffDict.REGISTRY_ORDERING_SUPPLEMENT)) {
            CffIndex dicts = CffIndex.read(table, top.getInt(CffDict.FONT_DICTS, 0), version2);
            // There can't be more than 256, because the glyphs refer to them with one byte
            this.fontDicts = new FontDict[Math.min(dicts.count(), 256)];
            for (int i = 0; i < this.fontDicts.length; i++) {
                CffDict dict = new CffDict(dicts.get(i));
                this.fontDicts[i] = FontDict.read(table, dict, version2, scaleMatrix(topMatrix, dict.getMatrix(), topUnits));
            }
            int select = top.getInt(CffDict.FONT_DICT_SELECT, 0);
            this.fontDictSelect = (select > 0) ? table.read(select, getSelectSize(table.read(select, 5), this.programs.count())) : FontTable.EMPTY;
        } else {
            this.fontDicts = new FontDict[] {FontDict.read(table, top, false, scaleMatrix(topMatrix, null, topUnits))};
            this.fontDictSelect = FontTable.EMPTY;
        }
        int charsetOffset = version2 ? 0 : top.getInt(CffDict.CHARSET, 0);
        // The last format has 4 bytes per range, and the worst case is one range per glyph
        this.charset = (charsetOffset > 2) ? table.read(charsetOffset, 1 + this.programs.count() * 4) : FontTable.EMPTY;
    }

    /**
     * Calculates the matrix that turns the coordinates in the programs of the glyphs into units of the font. That's {@link #IDENTITY} for nearly all fonts, because their programs already use these
     * units.
     *
     * @param top The matrix of the font, see {@link CffDict#getMatrix()}. It gets applied after the one of the group.
     * @param part The matrix of a group of glyphs.
     * @param units The units per em. The matrices of a font divide by them, and this undoes it.
     */
    private static double @NotNull [] scaleMatrix(double @Nullable [] top, double @Nullable [] part, double units) {
        double[] a = (part == null) ? top : part;
        double[] b = (part == null || top == null) ? IDENTITY : top;
        if (a == null) return IDENTITY;
        double[] result = new double[6];
        for (int i = 0; i < 6; i += 2) {
            result[i] = (a[i] * b[0] + a[i + 1] * b[2]) * units;
            result[i + 1] = (a[i] * b[1] + a[i + 1] * b[3]) * units;
        }
        // The offset of a matrix is in units of the font already
        result[4] = a[4] * b[0] + a[5] * b[2] + b[4];
        result[5] = a[4] * b[1] + a[5] * b[3] + b[5];
        // Tiny differences come from the few digits in the font, for example 0.000488281 for 1 / 2048
        for (int i = 0; i < 6; i++) {
            if (Math.abs(result[i] - IDENTITY[i]) < 1.0E-4D) result[i] = IDENTITY[i];
        }
        return result;
    }

    private static int getSelectSize(@NotNull FontTable start, int glyphCount) {
        return switch (start.u8(0)) {
            case 0 -> 1 + glyphCount;
            case 3 -> 5 + start.u16(1) * 3;
            case 4 -> 9 + Math.min(start.i32(1), glyphCount) * 6;
            default -> 0;
        };
    }

    /**
     * Reads how many extra numbers belong to every number of a glyph in a variable font. They tell how much it changes when the font gets bolder, wider and so on. These fonts always have their
     * default look here, so the counts are only needed to skip the extra numbers.
     *
     * @return One count for every set of variations. The glyphs choose their set by its index. Empty for all other fonts.
     */
    private static int @NotNull [] readVariationCounts(@NotNull LazyTable table, int start) throws IOException {
        if (start <= 0) return new int[0];
        // The length of the store comes before the store itself
        start += 2;
        FontTable header = table.read(start, 8);
        int[] counts = new int[header.u16(6)];
        FontTable offsets = table.read(start + 8, counts.length * 4);
        for (int i = 0; i < counts.length; i++) counts[i] = table.read(start + offsets.i32(i * 4), 6).u16(4);
        return counts;
    }

    @Override
    public int getGlyphCount() {
        return this.programs.count();
    }

    /**
     * Index of the font dictionary that a glyph belongs to.
     */
    private int selectDict(int glyph) {
        FontTable select = this.fontDictSelect;
        int format = select.u8(0);
        if (format == 0) return select.u8(1 + glyph);
        // Ranges with their first glyph and their dictionary: 2 and 1 bytes in format 3, 4 and 2 bytes in format 4
        boolean large = format == 4;
        int start = large ? 5 : 3;
        int size = large ? 6 : 3;
        int low = 0;
        int high = (select.length() - start) / size - 1;
        while (low < high) {
            int middle = (low + high + 1) >>> 1;
            int first = large ? select.i32(start + middle * size) : select.u16(start + middle * size);
            if (first <= glyph) low = middle;
            else high = middle - 1;
        }
        return large ? select.u16(start + low * size + 4) : select.u8(start + low * size + 2);
    }

    @Override
    public boolean getOutline(int glyph, @NotNull Outline target) throws IOException {
        if (glyph < 0 || glyph >= this.programs.count()) return false;
        int index = (this.fontDictSelect.length() == 0) ? 0 : this.selectDict(glyph);
        if (index >= this.fontDicts.length) return false;
        FontDict dict = this.fontDicts[index];
        this.interpreter.begin(this.globalSubroutines, dict.subroutines, this.variationCounts, dict.variationIndex, dict.matrix, target);
        // What got drawn before a broken part of a program stays
        this.interpreter.run(this.programs.get(glyph), 0.0D, 0.0D);
        double[] accent = this.interpreter.getAccent();
        if (accent != null) {
            this.interpreter.run(this.programs.get(this.findStandardGlyph((int) accent[3])), accent[0], accent[1]);
            this.interpreter.run(this.programs.get(this.findStandardGlyph((int) accent[2])), 0.0D, 0.0D);
        }
        return this.interpreter.hasDrawn();
    }

    /**
     * The glyph for a code of the standard encoding of Adobe.
     *
     * @return -1 if the font doesn't have it.
     */
    private int findStandardGlyph(int code) {
        int name = 0;
        for (int i = 0; i < STANDARD_ENCODING.length; i += 3) {
            int index = code - STANDARD_ENCODING[i];
            if (index >= 0 && index < STANDARD_ENCODING[i + 1]) name = STANDARD_ENCODING[i + 2] + index;
        }
        if (name == 0) return -1;
        // The predefined character set starts with the same names in the same order
        if (this.charset.length() == 0) return name;
        int format = this.charset.u8(0);
        if (format == 0) {
            for (int glyph = 1; glyph < this.programs.count(); glyph++) {
                if (this.charset.u16(glyph * 2 - 1) == name) return glyph;
            }
            return -1;
        }
        // Ranges with the first name and how many follow it, which has 1 byte in format 1 and 2 bytes in format 2
        int glyph = 1;
        for (int position = 1; glyph < this.programs.count() && position < this.charset.length(); position += 2 + format) {
            int first = this.charset.u16(position);
            int following = (format == 1) ? this.charset.u8(position + 2) : this.charset.u16(position + 2);
            if (name >= first && name <= first + following) return glyph + name - first;
            glyph += following + 1;
        }
        return -1;
    }

    @Override
    public boolean getBounds(int glyph, int @NotNull [] target) throws IOException {
        this.boundsOutline.clear();
        if (!this.getOutline(glyph, this.boundsOutline)) return false;
        float[] bounds = new float[4];
        this.boundsOutline.getBounds(bounds);
        target[0] = (int) Math.floor(bounds[0]);
        target[1] = (int) Math.floor(-bounds[3]);
        target[2] = (int) Math.ceil(bounds[2]);
        target[3] = (int) Math.ceil(-bounds[1]);
        return true;
    }

    /**
     * Settings for a group of glyphs.
     */
    private record FontDict(@NotNull CffIndex subroutines, int variationIndex, double @NotNull [] matrix) {

        @NotNull
        private static FontDict read(@NotNull LazyTable table, @NotNull CffDict dict, boolean version2, double @NotNull [] matrix) throws IOException {
            int size = dict.getInt(CffDict.PRIVATE, 0);
            int start = dict.getInt(CffDict.PRIVATE, 1);
            if (size <= 0 || start <= 0) return new FontDict(CffIndex.EMPTY, 0, matrix);
            CffDict settings = new CffDict(table.read(start, Math.min(size, CffDict.MAX_SIZE)));
            int subroutines = settings.getInt(CffDict.SUBROUTINES, 0);
            return new FontDict((subroutines == 0) ? CffIndex.EMPTY : CffIndex.read(table, start + subroutines, version2), settings.getInt(CffDict.VARIATION_INDEX, 0), matrix);
        }

    }

}
