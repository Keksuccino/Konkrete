package de.keksuccino.persephone.media.subtitle.font;

import de.keksuccino.persephone.file.woff2.Woff2Reader;
import de.keksuccino.persephone.media.subtitle.raster.Outline;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * One font of a TrueType or OpenType file. It comes from a {@link FontSelection}, or from {@link #readAll(FontSource)}. Doesn't change after reading it, apart from its caches, and can get used by
 * several threads at the same time.<br><br>
 *
 * A glyph is a shape with a number. {@link #getGlyph(int)} finds the one of a character, then {@link #getAdvance(int)} tells how much space it needs, and {@link #getOutline(int, Outline)} gives its
 * shape. Glyph 0 stands for characters that the font doesn't have, and normally is a box.<br><br>
 *
 * All sizes and positions are units of the font, if nothing else is written there. Every font decides on its own how large a unit is: {@link #getUnitsPerEm()} tells how many of them the em square
 * has, which is the square that its letters get designed in. For text in ASS files, multiply everything with <code>size / getLineHeight()</code> to get pixels.<br><br>
 *
 * Broken or missing parts never cause exceptions: glyphs without readable data are empty, and tables that aren't there have default values.
 */
@ApiStatus.Internal
public final class OpenTypeFont {

    private static final Logger LOGGER = LogManager.getLogger();

    private static final int CFF = FontDirectory.tag("CFF ");
    private static final int CFF2 = FontDirectory.tag("CFF2");
    private static final int CMAP = FontDirectory.tag("cmap");
    static final int CVT = FontDirectory.tag("cvt ");
    static final int FPGM = FontDirectory.tag("fpgm");
    private static final int GLYF = FontDirectory.tag("glyf");
    private static final int HEAD = FontDirectory.tag("head");
    private static final int HHEA = FontDirectory.tag("hhea");
    private static final int HMTX = FontDirectory.tag("hmtx");
    private static final int LOCA = FontDirectory.tag("loca");
    static final int MAXP = FontDirectory.tag("maxp");
    private static final int NAME = FontDirectory.tag("name");
    private static final int OS2 = FontDirectory.tag("OS/2");
    private static final int POST = FontDirectory.tag("post");
    static final int PREP = FontDirectory.tag("prep");
    private static final int VHEA = FontDirectory.tag("vhea");
    private static final int VMTX = FontDirectory.tag("vmtx");
    private static final int NORMAL_WEIGHT = 400;
    private static final int BOLD_WEIGHT = 700;
    /** What the numbers from 0 to 9 of old fonts stand for. */
    private static final int[] SMALL_WEIGHTS = {0, 100, 200, 300, 350, 400, 600, 700, 800, 900};
    /** Programs up to this size only turn hinting off. Tools that remove the instructions leave them behind. */
    private static final int MAX_EMPTY_PROGRAM_SIZE = 7;

    private final FontDirectory directory;
    /** The same tables, but in the memory if the file is small. NULL before something else than the names gets used. */
    @Nullable
    private FontDirectory openDirectory;
    private final FontNames names;
    private final int weight;
    private final boolean bold;
    private final boolean italic;
    /** <code>fsSelection</code> of the <code>OS/2</code> table. */
    private final int selectionFlags;
    /** The blocks of Unicode that the font is made for, one bit for each. */
    private final int[] unicodeRanges = new int[4];
    @Nullable
    private volatile FontMetrics metrics;
    @Nullable
    private volatile CharacterMap characters;
    @Nullable
    private volatile AdvanceTable advances;
    @Nullable
    private volatile AdvanceTable verticalAdvances;
    /** For every glyph, the glyph that has its advance, plus 1. 0 as long as nobody asked. Threads that don't see the newest values only have to ask again. */
    private char @Nullable [] advanceGlyphs;
    @Nullable
    private GlyphShapes shapes;
    /** If {@link StrokeFonts} looked at the font. */
    private boolean instructionsChecked;
    private boolean failureReported;

    private OpenTypeFont(@NotNull FontDirectory directory, @NotNull FontNames names, @NotNull FontTable head, @NotNull FontTable os2) {
        this.directory = directory;
        this.names = names;
        if (FontMetrics.isUsableOs2(os2)) {
            this.selectionFlags = os2.u16(62);
            for (int i = 0; i < 4; i++) this.unicodeRanges[i] = os2.i32(42 + i * 4);
            this.italic = (this.selectionFlags & 1) != 0;
            this.bold = (this.selectionFlags & 1 << 5) != 0;
            int weight = os2.u16(4);
            if (weight == 0) this.weight = this.bold ? BOLD_WEIGHT : NORMAL_WEIGHT;
            else this.weight = (weight < SMALL_WEIGHTS.length) ? SMALL_WEIGHTS[weight] : weight;
        } else {
            this.selectionFlags = 0;
            this.bold = (head.u16(44) & 1) != 0;
            this.italic = (head.u16(44) & 2) != 0;
            this.weight = this.bold ? BOLD_WEIGHT : NORMAL_WEIGHT;
        }
    }

    /**
     * Another object for the same font of the same file, with caches of its own. That's for the fonts of {@link SystemFonts}: their own objects stay in the memory until the game exits, so only copies
     * of them are allowed to load anything. Doesn't read the file.
     */
    OpenTypeFont(@NotNull OpenTypeFont font) {
        this.directory = font.directory;
        this.names = font.names;
        this.weight = font.weight;
        this.bold = font.bold;
        this.italic = font.italic;
        this.selectionFlags = font.selectionFlags;
        System.arraycopy(font.unicodeRanges, 0, this.unicodeRanges, 0, 4);
    }

    /**
     * A font without any glyphs.
     */
    @NotNull
    static OpenTypeFont createEmpty(@NotNull String name) {
        return new OpenTypeFont(FontDirectory.createEmpty(FontSource.of(name, new byte[0])), new FontNames(List.of(), List.of(), List.of(), null), FontTable.EMPTY, FontTable.EMPTY);
    }

    /**
     * Reads all fonts of a file. Collections have several of them. Only the names and a few settings get loaded, everything else when it's needed for the first time.
     *
     * @return Empty if the file can't get read or has no usable font.
     */
    @NotNull
    public static List<OpenTypeFont> readAll(@NotNull FontSource source) {
        try {
            LazyTable headers = FontDirectory.openHeaders(source);
            Woff2FontSource unpacked = Woff2Reader.isWoff2(headers.read(0, 4).getData()) ? new Woff2FontSource(source) : null;
            if (unpacked != null) {
                source = unpacked;
                headers = FontDirectory.openHeaders(source);
            }
            List<OpenTypeFont> fonts = new ArrayList<>(1);
            for (FontDirectory directory : FontDirectory.readAll(source, headers)) {
                if (!isUsable(directory)) continue;
                FontNames names = NameTable.read(directory.read(NAME, headers));
                fonts.add(new OpenTypeFont(directory, names, directory.read(HEAD, headers), directory.read(OS2, headers)));
            }
            if (unpacked != null) unpacked.release();
            return fonts;
        } catch (IOException ex) {
            LOGGER.warn("[PERSEPHONE] Failed to read the font {}: {}", source.getName(), ex.toString());
            return List.of();
        }
    }

    /**
     * Fonts with images instead of outlines have no use here.
     */
    private static boolean isUsable(@NotNull FontDirectory directory) {
        boolean outlines = directory.has(GLYF) && directory.has(LOCA) || directory.has(CFF) || directory.has(CFF2);
        return outlines && directory.has(HEAD) && directory.has(HHEA) && directory.has(HMTX);
    }

    /**
     * The tables for everything that isn't a name. Has to be called with the lock of this object.
     */
    @NotNull
    private FontDirectory open() throws IOException {
        if (this.openDirectory == null) this.openDirectory = this.directory.loadSmallFile();
        return this.openDirectory;
    }

    private void reportFailure(@NotNull IOException ex) {
        // The same would follow for every glyph
        if (!this.failureReported) LOGGER.warn("[PERSEPHONE] Failed to read a part of the font {}: {}", this.getSource().getName(), ex.toString());
        this.failureReported = true;
    }

    @NotNull
    public FontSource getSource() {
        return this.directory.getSource();
    }

    /**
     * The names of the font in all of its languages.
     */
    @NotNull
    public FontNames getNames() {
        return this.names;
    }

    /**
     * How bold the font is, normally from 100 to 900. 400 is normal and 700 is bold. Broken fonts can have any other positive number.
     */
    public int getWeight() {
        return this.weight;
    }

    /**
     * If the font calls itself bold. That's independent of {@link #getWeight()}.
     */
    public boolean isBold() {
        return this.bold;
    }

    public boolean isItalic() {
        return this.italic;
    }

    /**
     * If the font says that it's made for a block of Unicode. Most fonts do that right, but only {@link #getGlyph(int)} knows if they really have a character.
     *
     * @param bit A bit from {@link UnicodeRanges}.
     */
    boolean isMadeFor(int bit) {
        return (this.unicodeRanges[bit >> 5] >>> (bit & 31) & 1) != 0;
    }

    /**
     * If the outlines are the original PostScript ones (<code>CFF</code> with cubic curves). Neither the ones of TrueType nor the ones of variable fonts (<code>CFF2</code>) count. That matters for the angle of fake
     * italic text, and for finding fonts by their names.
     */
    public boolean isPostScript() {
        return !this.isTrueType() && this.directory.has(CFF);
    }

    private boolean isTrueType() {
        return this.directory.has(GLYF);
    }

    @NotNull
    private FontMetrics getMetrics() {
        FontMetrics metrics = this.metrics;
        return (metrics == null) ? this.loadMetrics() : metrics;
    }

    @NotNull
    private synchronized FontMetrics loadMetrics() {
        FontMetrics metrics = this.metrics;
        if (metrics != null) return metrics;
        try {
            FontDirectory directory = this.open();
            LazyTable headers = FontDirectory.openHeaders(directory.getSource());
            FontTable maxp = directory.read(MAXP, headers);
            metrics = FontMetrics.read(directory.read(HEAD, headers), directory.read(HHEA, headers), directory.read(OS2, headers), directory.read(POST, headers), maxp, this.hasInstructions(maxp));
        } catch (IOException ex) {
            this.reportFailure(ex);
            metrics = FontMetrics.read(FontTable.EMPTY, FontTable.EMPTY, FontTable.EMPTY, FontTable.EMPTY, FontTable.EMPTY, false);
        }
        this.metrics = metrics;
        return metrics;
    }

    /**
     * If the font has instructions for hinting.
     */
    private boolean hasInstructions(@NotNull FontTable maxp) {
        return this.isTrueType() && (maxp.u16(26) != 0 || this.directory.getLength(FPGM) != 0 || this.directory.getLength(PREP) > MAX_EMPTY_PROGRAM_SIZE);
    }

    /**
     * How many units of the font the em square has, which is the square that its letters get designed in. Often 1000 or 2048, and never 0. The size of text in ASS files doesn't depend on it, only on
     * {@link #getAscent()} and {@link #getDescent()}.
     */
    public int getUnitsPerEm() {
        return this.getMetrics().unitsPerEm();
    }

    /**
     * Height above the baseline. A font size of ASS is the height of ascent plus descent, so the scale for the outlines and advances is <code>size / getLineHeight()</code>.
     */
    public int getAscent() {
        return this.getMetrics().ascent();
    }

    /**
     * Depth below the baseline, normally positive.
     */
    public int getDescent() {
        return this.getMetrics().descent();
    }

    /**
     * Ascent plus descent, but never 0 or negative.
     */
    public int getLineHeight() {
        return this.getMetrics().lineHeight();
    }

    /**
     * Height above the baseline in WebVTT subtitles. Web browsers take it from other tables than programs for ASS, so many fonts have two different ones. There, the size of the text is the one of the em square, so multiply it with
     * <code>size / getUnitsPerEm()</code>.
     */
    public int getWebAscent() {
        return this.getMetrics().webAscent();
    }

    /**
     * Depth below the baseline in WebVTT subtitles, normally positive.
     */
    public int getWebDescent() {
        return this.getMetrics().webDescent();
    }

    /**
     * Additional space between two lines in WebVTT subtitles, often 0.
     */
    public int getWebLineGap() {
        return this.getMetrics().webLineGap();
    }

    /**
     * The lower edge of the square that the characters get designed in. It's relative to the baseline and below it, so this is normally negative. 0 if the font doesn't tell it. It comes from
     * <code>sTypoDescender</code> of the <code>OS/2</code> table.<br><br>
     *
     * Only vertical text needs this: glyphs that lie on their side end here at the bottom, and not at the baseline. Don't mix it up with {@link #getDescent()}, which is normally positive and decides
     * about the size of the text.
     */
    public int getTypoDescender() {
        return this.getMetrics().typoDescender();
    }

    /**
     * Middle of the underline below the baseline, normally negative. {@link #getUnderlineThickness()} is 0 if the font has none.
     */
    public int getUnderlinePosition() {
        return this.getMetrics().underlinePosition();
    }

    public int getUnderlineThickness() {
        return this.getMetrics().underlineThickness();
    }

    /**
     * Middle of the strikeout line above the baseline. {@link #getStrikeoutThickness()} is 0 if the font has none.
     */
    public int getStrikeoutPosition() {
        return this.getMetrics().strikeoutPosition();
    }

    public int getStrikeoutThickness() {
        return this.getMetrics().strikeoutThickness();
    }

    public synchronized int getGlyphCount() {
        try {
            return this.getShapes().getGlyphCount();
        } catch (IOException ex) {
            this.reportFailure(ex);
            return 0;
        }
    }

    /**
     * The glyph for a Unicode character, or 0 if the font doesn't have it. Handles symbol fonts and fonts with old encodings.
     */
    public int getGlyph(int codepoint) {
        return this.getCharacters().find(codepoint);
    }

    /**
     * The glyph for a character together with the variation selector behind it. That's an invisible character that asks for a special shape, for example for the colorful version of an emoji, or for
     * an old form of a Chinese character. The result can also be the normal glyph, if it already has the right shape.
     *
     * @return 0 if the font doesn't know the combination. Then the character has its normal glyph, see {@link #getGlyph(int)}.
     */
    public int getGlyph(int codepoint, int variationSelector) {
        return this.getCharacters().find(codepoint, variationSelector);
    }

    @NotNull
    private CharacterMap getCharacters() {
        CharacterMap characters = this.characters;
        return (characters == null) ? this.loadCharacters() : characters;
    }

    @NotNull
    private synchronized CharacterMap loadCharacters() {
        if (this.characters == null) this.characters = new CharacterMap(this.readTable(CMAP), this.selectionFlags >> 8, this.getGlyphCount());
        return this.characters;
    }

    /**
     * Reads the characters without keeping anything of them, for looking through many fonts that nobody uses. Doesn't check if the glyphs exist, like {@link #getGlyph(int)} does.
     */
    @NotNull
    CharacterMap readCharacters() throws IOException {
        return new CharacterMap(this.directory.read(CMAP), this.selectionFlags >> 8, Integer.MAX_VALUE);
    }

    @NotNull
    private FontTable readTable(int tag) {
        try {
            return this.open().read(tag);
        } catch (IOException ex) {
            this.reportFailure(ex);
            return FontTable.EMPTY;
        }
    }

    /**
     * How far the start of the next glyph is away in horizontal text, in units of the font. The layout of text needs {@link #getScaledAdvance(int)} instead.
     */
    public int getAdvance(int glyph) {
        return this.getAdvances().getAdvance(this.getAdvanceGlyph(glyph));
    }

    /**
     * Finds out which glyph has the advance for a glyph. In TrueType fonts, a glyph made of other ones can take the advance of one of them.
     */
    private int getAdvanceGlyph(int glyph) {
        if (!this.isTrueType()) return glyph;
        char[] known = this.advanceGlyphs;
        if (known != null && glyph >= 0 && glyph < known.length && known[glyph] != 0) return known[glyph] - 1;
        return this.findAdvanceGlyph(glyph);
    }

    private synchronized int findAdvanceGlyph(int glyph) {
        if (glyph < 0 || glyph >= this.getGlyphCount()) return glyph;
        if (this.advanceGlyphs == null) this.advanceGlyphs = new char[this.getGlyphCount()];
        int advanceGlyph = glyph;
        try {
            advanceGlyph = this.getShapes().getAdvanceGlyph(glyph);
        } catch (IOException ex) {
            this.reportFailure(ex);
        }
        this.advanceGlyphs[glyph] = (char) (advanceGlyph + 1);
        return advanceGlyph;
    }

    @NotNull
    private AdvanceTable getAdvances() {
        AdvanceTable advances = this.advances;
        return (advances == null) ? this.loadAdvances() : advances;
    }

    @NotNull
    private synchronized AdvanceTable loadAdvances() {
        if (this.advances == null) this.advances = new AdvanceTable(this.readTable(HMTX), this.getMetrics().advanceCount());
        return this.advances;
    }

    /**
     * How far the next glyph is away in vertical text, in units of the font. The number is positive, although the text goes down. If the font has no sizes for vertical text, it's the same for all
     * glyphs. The layout of text needs {@link #getScaledVerticalAdvance(int)} instead.
     */
    public int getVerticalAdvance(int glyph) {
        AdvanceTable advances = this.verticalAdvances;
        if (advances == null) advances = this.loadVerticalAdvances();
        return (advances.count() == 0) ? this.getMetrics().verticalAdvance() : advances.getAdvance(this.getAdvanceGlyph(glyph));
    }

    @NotNull
    private synchronized AdvanceTable loadVerticalAdvances() {
        if (this.verticalAdvances == null) {
            int count = this.directory.has(VMTX) ? this.readTable(VHEA).u16(34) : 0;
            this.verticalAdvances = new AdvanceTable((count == 0) ? FontTable.EMPTY : this.readTable(VMTX), count);
        }
        return this.verticalAdvances;
    }

    /**
     * Converts a length from units of the font to 1/64 pixels at the fixed size at which text gets laid out: ascent plus descent are 256 pixels.
     */
    public int scale(int units) {
        return this.getMetrics().scale(units);
    }

    /**
     * How far the start of the next glyph is away in horizontal text, in 1/64 pixels at the fixed size for the layout, see {@link #scale(int)}. It's rounded to whole pixels, which decides about the
     * exact width of lines.
     */
    public int getScaledAdvance(int glyph) {
        return this.getMetrics().scaleAdvance(this.getAdvance(glyph));
    }

    /**
     * How far the next glyph is away in vertical text, in 1/64 pixels at the fixed size for the layout, see {@link #scale(int)}. It's positive, and rounded to whole pixels.
     */
    public int getScaledVerticalAdvance(int glyph) {
        return this.getMetrics().scaleAdvance(this.getVerticalAdvance(glyph));
    }

    /**
     * Adds the shape of a glyph to an outline, in units of the font with Y going down and the baseline at 0. What is in the outline already stays there. The caller has to apply the fake bold and
     * italic of a {@link SelectedFont}, because they aren't part of the shape.<br><br>
     *
     * Hinting instructions get ignored, except for the few fonts whose characters are broken without them, see {@link StrokeFonts}.
     *
     * @return False if there is nothing to draw, for example for a space or a broken glyph.
     */
    public synchronized boolean getOutline(int glyph, @NotNull Outline target) {
        try {
            GlyphShapes shapes = this.getShapes();
            if (!this.instructionsChecked) {
                this.instructionsChecked = true;
                if (shapes instanceof TrueTypeGlyphs glyphs) StrokeFonts.prepare(glyphs, this.getCharacters(), this.open(), this.getMetrics());
            }
            return shapes.getOutline(glyph, target);
        } catch (IOException ex) {
            this.reportFailure(ex);
            return false;
        }
    }

    /**
     * The box around a glyph, in units of the font with Y going up.
     *
     * @param target Gets the smallest X and Y, then the largest X and Y.
     * @return False if there is nothing to draw.
     */
    public synchronized boolean getBounds(int glyph, int @NotNull [] target) {
        try {
            return this.getShapes().getBounds(glyph, target);
        } catch (IOException ex) {
            this.reportFailure(ex);
            return false;
        }
    }

    @NotNull
    private GlyphShapes getShapes() throws IOException {
        if (this.shapes == null) {
            if (this.isTrueType()) this.shapes = this.loadTrueTypeGlyphs();
            else if (this.directory.has(CFF)) this.shapes = new CffGlyphs(this.open().open(CFF), false, this.getUnitsPerEm());
            else this.shapes = new CffGlyphs(this.open().open(CFF2), true, this.getUnitsPerEm());
        }
        return this.shapes;
    }

    @NotNull
    private GlyphShapes loadTrueTypeGlyphs() throws IOException {
        FontDirectory directory = this.open();
        FontMetrics metrics = this.getMetrics();
        // Some fonts only have a wrong length in their directory, the rest of the offsets is there
        int neededLength = (metrics.glyphCount() + 1) * (metrics.longOffsets() ? 4 : 2);
        FontTable loca = directory.read(LOCA, (neededLength <= directory.getMaxLength(LOCA)) ? neededLength : 0);
        return new TrueTypeGlyphs(directory.open(GLYF), loca, metrics.longOffsets(), this.getAdvances(), metrics.glyphCount());
    }

    /**
     * Reads a complete table, for example <code>GSUB</code>. It doesn't get cached here, so keep it.
     *
     * @param tag 4 characters.
     * @return NULL if the font doesn't have it, or if it can't get read.
     */
    @Nullable
    public synchronized FontTable getTable(@NotNull String tag) {
        try {
            return this.open().find(tag);
        } catch (IOException ex) {
            this.reportFailure(ex);
            return null;
        }
    }

}
