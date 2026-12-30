package de.keksuccino.persephone.media.subtitle.font;

import org.jetbrains.annotations.NotNull;

/**
 * The sizes that belong to the complete font, out of the tables <code>head</code>, <code>hhea</code>, <code>OS/2</code>, <code>post</code> and <code>maxp</code>. All of them are units of the font.
 *
 * @param descent Depth below the baseline, normally positive.
 * @param webAscent Like the ascent, but how web browsers find it. See {@link OpenTypeFont#getWebAscent()}.
 * @param webLineGap Additional space between two lines, never negative.
 * @param typoDescender Lower edge of the square that the characters get designed in, normally negative. See {@link OpenTypeFont#getTypoDescender()}.
 * @param underlinePosition Middle of the line, normally negative.
 * @param verticalAdvance For all glyphs if the font has no metrics for vertical text.
 * @param roundedScale If the instructions of the font for hinting only want sizes with whole pixels per em.
 * @param advanceCount How many glyphs have an own advance.
 * @param longOffsets If the offsets of the glyphs have 4 bytes instead of 2.
 * @param glyphCount 0 if the font doesn't tell it, and wrong in some fonts.
 */
record FontMetrics(int unitsPerEm, int ascent, int descent, int webAscent, int webDescent, int webLineGap, int typoDescender, int underlinePosition, int underlineThickness, int strikeoutPosition, int strikeoutThickness, int verticalAdvance, boolean roundedScale, int advanceCount, boolean longOffsets, int glyphCount) {

    /** Text gets laid out at a size of 256 pixels. This is the size in 1/64 pixels. */
    private static final int LAYOUT_SIZE = 256 * 64;
    private static final int USE_TYPO_METRICS = 1 << 7;
    private static final int INTEGER_SCALING = 1 << 3;

    /**
     * @param os2 Empty if the font has none.
     * @param hinted If the font has instructions for hinting. They get ignored, but the settings for them matter for the advances.
     */
    @NotNull
    static FontMetrics read(@NotNull FontTable head, @NotNull FontTable hhea, @NotNull FontTable os2, @NotNull FontTable post, @NotNull FontTable maxp, boolean hinted) {
        boolean hasOs2 = isUsableOs2(os2);
        int typoAscender = hasOs2 ? os2.s16(68) : 0;
        int typoDescender = hasOs2 ? os2.s16(70) : 0;
        int ascent = hhea.s16(4);
        int descent = -hhea.s16(6);
        int lineGap = hhea.s16(8);
        int verticalAdvance = hasOs2 ? typoAscender - typoDescender : ascent + descent;
        if (hasOs2) {
            // The size of text is defined by the values for Windows. They are unsigned in the specification, but some fonts have negative ones. Everything else is only for fonts without them
            int windowsAscent = os2.s16(74);
            int windowsDescent = os2.s16(76);
            if (windowsAscent + windowsDescent != 0) {
                ascent = windowsAscent;
                descent = windowsDescent;
                lineGap = 0;
            } else if ((os2.u16(62) & USE_TYPO_METRICS) != 0 || ascent == 0 && descent == 0) {
                ascent = typoAscender;
                descent = -typoDescender;
                lineGap = os2.s16(72);
            }
        }
        if (ascent + descent == 0 || ascent + descent + lineGap == 0) {
            if (typoAscender != typoDescender) {
                ascent = typoAscender;
                descent = -typoDescender;
            } else {
                // The box around all glyphs
                ascent = head.s16(42);
                descent = -head.s16(38);
            }
        }
        boolean usesTypo = hasOs2 && ((os2.u16(62) & USE_TYPO_METRICS) != 0 || hhea.s16(4) == 0 && hhea.s16(6) == 0);
        int webAscent = usesTypo ? typoAscender : hhea.s16(4);
        int webDescent = usesTypo ? -typoDescender : -hhea.s16(6);
        int webLineGap = Math.max(0, usesTypo ? os2.s16(72) : hhea.s16(8));
        if (webAscent + webDescent <= 0) {
            webAscent = ascent;
            webDescent = descent;
        }
        // Lines above the baseline are no underline, and the other way around. Fonts with such values get none
        boolean underline = post.s16(8) <= 0 && post.s16(10) > 0;
        boolean strikeout = hasOs2 && os2.s16(28) >= 0 && os2.s16(26) > 0;
        int unitsPerEm = head.u16(18);
        return new FontMetrics((unitsPerEm == 0) ? 1000 : unitsPerEm, ascent, descent, webAscent, webDescent, webLineGap, typoDescender, underline ? post.s16(8) : 0, underline ? post.s16(10) : 0, strikeout ? os2.s16(28) : 0, strikeout ? os2.s16(26) : 0, verticalAdvance, hinted && (head.u16(16) & INTEGER_SCALING) != 0, hhea.u16(34), head.u16(50) != 0, maxp.u16(4));
    }

    static boolean isUsableOs2(@NotNull FontTable os2) {
        return os2.length() > 0 && os2.u16(0) != 0xFFFF;
    }

    /**
     * Never 0 or negative.
     */
    int lineHeight() {
        int height = Math.abs(this.ascent + this.descent);
        return (height == 0) ? this.unitsPerEm : height;
    }

    /**
     * 1/64 pixels per unit of the font, with 16 bits behind the point.
     */
    long getScale() {
        int height = this.lineHeight();
        return (((long) LAYOUT_SIZE << 16) + height / 2) / height;
    }

    /**
     * Converts a length to 1/64 pixels at the size for the layout. The way of rounding decides about the exact position of everything, so all of these steps are necessary.
     */
    int scale(int units) {
        long emSize = this.getScale() * this.unitsPerEm >> 16;
        long scale = (emSize << 16) / this.unitsPerEm;
        return (int) (units * scale + 0x8000L >> 16);
    }

    /**
     * Converts an advance to 1/64 pixels at the size for the layout, rounded to whole pixels.
     */
    int scaleAdvance(int units) {
        return (int) (units * this.getHintedScale() + 0x8000L >> 16) + 32 & -64;
    }

    /**
     * The scale for instructions and advances: 1/64 pixels per unit of the font, with 16 bits behind the point.
     */
    long getHintedScale() {
        return this.roundedScale ? (((long) this.getPixelsPerEm() << 22) + this.unitsPerEm / 2) / this.unitsPerEm : this.getScale();
    }

    /**
     * Size of the em square in whole pixels at the size for the layout.
     */
    int getPixelsPerEm() {
        return (int) ((this.getScale() * this.unitsPerEm + 0x8000L >> 16) + 32 >> 6);
    }

}
