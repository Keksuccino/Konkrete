package de.keksuccino.persephone.file.woff2;

import org.jetbrains.annotations.Nullable;

/**
 * A table of a font, with its place in the unpacked data of the WOFF2 file and in the normal font file.
 */
final class Woff2Table {

    static final int GLYF = tag("glyf");
    static final int LOCA = tag("loca");
    static final int HMTX = tag("hmtx");
    static final int HHEA = tag("hhea");
    static final int HEAD = tag("head");
    /** Tables that WOFF2 has a number for, so their names don't have to be in the file. */
    private static final String KNOWN_TAGS = "cmapheadhheahmtxmaxpnameOS/2postcvt fpgmglyflocaprepCFF VORGEBDTEBLCgasphdmxkernLTSHPCLTVDMXvheavmtxBASEGDEFGPOSGSUBEBSCJSTFMATHCBDTCBLCCOLRCPALSVG sbixacntavarbdatblocbslncvarfdscfeatfmtxfvargvarhstyjustlcarmortmorxopbdproptrakZapfSilfGlatGlocFeatSill";

    /** Fonts have up to 65535 glyphs, and tables with offsets or widths have up to 4 bytes for each, and 4 more at the end. */
    private static final int MAX_LENGTH_FOR_GLYPHS = 1 << 18;
    /** Outlines only get that much larger if all of them are empty. */
    private static final int MAX_OUTLINE_GROWTH = 4;

    final int tag;
    /** If the table has a special format in WOFF2, which has to be turned back into the normal one. */
    final boolean transformed;
    /** The length of the normal table. If the table is transformed, the file only tells how long it approximately is. */
    final int originalLength;
    final int packedOffset;
    final int packedLength;
    int offset;
    int length;
    int checksum;
    /** For transformed outlines the table with their offsets, and the other way around. NULL as long as they aren't restored. */
    @Nullable
    Woff2Table partner;

    Woff2Table(int tag, boolean transformed, int originalLength, int packedOffset, int packedLength) {
        this.tag = tag;
        this.transformed = transformed;
        this.originalLength = originalLength;
        this.packedOffset = packedOffset;
        this.packedLength = packedLength;
    }

    /**
     * How much space the normal table probably needs. Broken files can promise any length, so it's never more than what's possible with the packed data.
     */
    long getExpectedLength() {
        if (!this.transformed) return this.packedLength;
        return Math.min(this.originalLength, (this.tag == GLYF) ? ((long) this.packedLength * MAX_OUTLINE_GROWTH) : MAX_LENGTH_FOR_GLYPHS);
    }

    private static int tag(String name) {
        return (name.charAt(0) << 24) | (name.charAt(1) << 16) | (name.charAt(2) << 8) | name.charAt(3);
    }

    /**
     * @param number from 0 to 62
     */
    static int getKnownTag(int number) {
        return tag(KNOWN_TAGS.substring(number * 4, (number + 1) * 4));
    }

}
