package de.keksuccino.persephone.media.video.vp9.parse;

/**
 * The format of the int stream between the parser and the reconstruction ({@link de.keksuccino.persephone.media.video.decoder.job.RowCommands}). The parser resolves everything that depends on
 * other blocks (contexts, motion vector prediction, segments), so the reconstruction only needs the stream and pixels, and superblocks can get reconstructed while others still get parsed.
 * <p>
 * A superblock is a sequence of blocks in decoding order. "Units" are 4 pixels of the plane they belong to. Every block has these ints:
 * <pre>
 * [header]           see the HEADER constants
 * [position]         miRow &lt;&lt; 16 | miCol, in units of 8 luma pixels
 * </pre>
 * Intra blocks (HEADER_INTER not set) continue with:
 * <pre>
 * [intra]            see the INTRA constants
 * </pre>
 * Inter blocks (HEADER_INTER set) continue with their motion vectors, see {@link #packMv(int, int)}. They are the ones of the bitstream, not clamped (section 8.5.2.2 of the specification):
 * <pre>
 * [mv 0]             for the first reference frame
 * [mv 1]             only if there is a second reference frame
 * </pre>
 * Blocks smaller than 8x8 have that for all of their 4 parts (BlockMvs with 0 to 3 as index), so 4 or 8 ints: first [mv 0] of part 0, then [mv 1] of part 0 if there is one, then part 1 and
 * so on.
 * <p>
 * Blocks without HEADER_SKIP end with their transform blocks, in the order of the residual syntax of the specification (plane by plane, row by row), without the ones that start outside of the
 * frame. For intra blocks, that's all of them, because every one gets predicted on its own. For inter blocks, it's only the ones with coefficients:
 * <pre>
 * [count]            number of transform blocks
 * per transform block:
 *   [transform]      see the TX constants
 *   [coefficients]   for every coefficient that isn't 0: position &lt;&lt; COEFFICIENT_POSITION_SHIFT | (value &amp; COEFFICIENT_VALUE_MASK). The value is dequantized (including the
 *                    division by 2 for 32x32). The position is row * size + column. They are in the scan order.
 * </pre>
 * Intra blocks with HEADER_SKIP have no transform blocks in the stream, but still get predicted transform block by transform block.
 */
public final class BlockCommands {

    // Header
    /** 4 bits: block size. */
    public static final int HEADER_SIZE_MASK = 15;
    public static final int HEADER_INTER = 1 << 4;
    /**
     * If the block has no transform blocks in the stream. That's the case if skip is 1, and for inter blocks from 8x8 on also if skip is 0 but all of their transform blocks are empty. Inter blocks
     * without this flag still get their transform edges filtered, so smaller ones keep it unset even if they are empty.
     */
    public static final int HEADER_SKIP = 1 << 5;
    /** 2 bits: tx_size. */
    public static final int HEADER_TX_SIZE_SHIFT = 6;
    /** 2 bits: the transform size of the chroma planes (get_uv_tx_size). */
    public static final int HEADER_CHROMA_TX_SIZE_SHIFT = 8;
    /** 6 bits: the level of the loop filter, 0 for blocks that don't get filtered. */
    public static final int HEADER_FILTER_LEVEL_SHIFT = 10;
    /** 2 bits, only for inter blocks: ref_frame[ 0 ]. */
    public static final int HEADER_REF0_SHIFT = 16;
    /** 2 bits, only for inter blocks: ref_frame[ 1 ], 0 if there is no second reference frame. */
    public static final int HEADER_REF1_SHIFT = 18;
    /** 2 bits, only for inter blocks: interp_filter, see {@link de.keksuccino.persephone.media.video.vpx.SubpelFilters}. */
    public static final int HEADER_FILTER_SHIFT = 20;

    // Intra
    /** 4 times 4 bits: sub_modes[ 0 ] to sub_modes[ 3 ]. Blocks from 8x8 on have the same mode in all of them. */
    public static final int INTRA_MODE_BITS = 4;
    public static final int INTRA_MODE_MASK = 15;
    /** 4 bits: uv_mode. */
    public static final int INTRA_CHROMA_MODE_SHIFT = 16;

    // Transform blocks
    /** 11 bits: number of coefficients that aren't 0, 0 to 1024. */
    public static final int TX_COUNT_MASK = 2047;
    /** 2 bits: transform type. Lossless frames always use the Walsh-Hadamard transform instead. */
    public static final int TX_TYPE_SHIFT = 11;
    /** 2 bits: transform size. */
    public static final int TX_SIZE_SHIFT = 13;
    /** 4 bits: horizontal position in units from the left edge of the block in its plane. */
    public static final int TX_X_SHIFT = 15;
    /** 4 bits: vertical position in units from the top edge of the block in its plane. */
    public static final int TX_Y_SHIFT = 19;
    /** 2 bits: plane. */
    public static final int TX_PLANE_SHIFT = 23;

    // Coefficients
    /** 10 bits: position. These are the highest bits, so getting them needs {@code >>>} but no mask. */
    public static final int COEFFICIENT_POSITION_SHIFT = 22;
    /**
     * 22 bits: value, with its sign. It normally fits into 8 bits more than the pixels have, so 16 to 20, but some videos with 12 bits have slightly larger ones. The transforms for 8-bit video only
     * use the lowest 16 bits, no matter what's in the other ones, so a cast to short is enough there.
     */
    public static final int COEFFICIENT_VALUE_MASK = (1 << COEFFICIENT_POSITION_SHIFT) - 1;

    private BlockCommands() {
    }

    /**
     * The value of a coefficient with all of its 22 bits.
     *
     * @param command The int of the coefficient.
     */
    public static int coefficient(int command) {
        int positionBits = Integer.SIZE - COEFFICIENT_POSITION_SHIFT;
        return (command << positionBits) >> positionBits;
    }

    /**
     * Packs a motion vector into an int, in units of 1/8 luma pixels.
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
