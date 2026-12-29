package de.keksuccino.persephone.media.video.vp8.parse;

/**
 * The format of the int stream between the parser and the reconstruction ({@link de.keksuccino.persephone.media.video.decoder.job.RowCommands}). The parser resolves everything that depends on
 * other macroblocks (contexts, motion vector prediction, segments), so the reconstruction only needs the stream and pixels.
 * <p>
 * A superblock is a group of neighbor macroblocks, from the left to the right. The position of a macroblock isn't in the stream. Every macroblock has these ints:
 * <pre>
 * [header]           see the HEADER constants
 * </pre>
 * Intra macroblocks with B_PRED continue with the modes of their subblocks, 4 bits per mode, starting with the lowest ones:
 * <pre>
 * [modes 0 to 7]
 * [modes 8 to 15]
 * </pre>
 * Inter macroblocks continue with their motion vectors, see {@link #packMv(int, int)}: one for the whole macroblock, one per quarter or one per subblock, in raster order.
 * <p>
 * Macroblocks with HEADER_COEFFICIENTS end with their coefficients:
 * <pre>
 * [blocks]           one bit for every block that has coefficients. Bit 0 to 15 are the luma blocks, 16 to 19 U, 20 to 23 V and 24 the Y2 block
 * per block, Y2 first, all others from the lowest to the highest bit:
 *   [coefficients]   for every coefficient that isn't 0: position &lt;&lt; 16 | (value &amp; 0xFFFF), and COEFFICIENT_LAST for the last one. The value is dequantized. The position is row * 4 + column.
 *                    They are in the zigzag order.
 * </pre>
 * Without a Y2 block, luma blocks have their own DC coefficient, which only happens with B_PRED and MV_PER_QUARTER or MV_PER_SUBBLOCK. In all other macroblocks, it's 0 if bit 24 isn't set.
 */
public final class MacroblockCommands {

    // Header
    /**
     * 3 bits: the luma mode of intra macroblocks (DC_PRED = 0 to B_PRED = 4), or how many motion vectors an inter macroblock has: {@link #MV_PER_MACROBLOCK}, {@link #MV_PER_QUARTER} or
     * {@link #MV_PER_SUBBLOCK}.
     */
    public static final int HEADER_MODE_MASK = 7;
    /** 2 bits: the chroma mode of intra macroblocks. */
    public static final int HEADER_CHROMA_MODE_SHIFT = 3;
    /** 2 bits: the reference frame, INTRA_FRAME = 0 to ALTREF_FRAME = 3. */
    public static final int HEADER_REFERENCE_SHIFT = 5;
    /** If the macroblock has coefficients that aren't 0. */
    public static final int HEADER_COEFFICIENTS = 1 << 7;

    public static final int MV_PER_MACROBLOCK = 5;
    public static final int MV_PER_QUARTER = 6;
    public static final int MV_PER_SUBBLOCK = 7;

    // Blocks with coefficients
    public static final int LUMA_BLOCKS = 0xFFFF;
    /** Number of the first U block. The V blocks follow. */
    public static final int FIRST_CHROMA_BLOCK = 16;
    public static final int Y2_BLOCK = 24;

    // Coefficients
    public static final int COEFFICIENT_POSITION_SHIFT = 16;
    /** The sign of the int. */
    public static final int COEFFICIENT_LAST = 1 << 31;

    /** The largest number of ints that a macroblock can have. */
    public static final int MAX_INTS = 1 + 16 + 1 + (25 * 16);

    private MacroblockCommands() {
    }

    /**
     * Packs a motion vector into an int, in units of 1/4 luma pixels.
     */
    public static int packMv(int row, int column) {
        return (row << 16) | (column & 0xFFFF);
    }

    public static int mvRow(int mv) {
        return mv >> 16;
    }

    public static int mvColumn(int mv) {
        return (short) mv;
    }

}
