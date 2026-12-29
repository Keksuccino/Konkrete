package de.keksuccino.persephone.media.video.vp9.parse;

import de.keksuccino.persephone.media.video.decoder.job.RowCommands;
import de.keksuccino.persephone.media.video.vp9.Vp9Constants;
import de.keksuccino.persephone.media.video.vp9.entropy.CoefficientReader;
import de.keksuccino.persephone.media.video.vp9.entropy.SymbolCounts;
import de.keksuccino.persephone.media.video.vp9.frame.DecodingFrame;
import de.keksuccino.persephone.media.video.vpx.BoolDecoder;
import org.jetbrains.annotations.NotNull;

/**
 * Reads the transform blocks of a block (the residual syntax in section 6.4 of the specification) into the command stream, see {@link BlockCommands}.<br><br>
 *
 * The contexts need to know which 4x4 blocks of every plane above and on the left have coefficients. There is one int with a bit per 4x4 block for the bottom row of a superblock, and one for the
 * right column: bits 0 to 15 are luma, 16 to 23 are U and 24 to 31 are V.
 */
final class ResidualParser {

    private static final int[] PLANE_SHIFTS = {0, 16, 24};
    /** mode2txfm_map: the transform type of luma for every intra mode. */
    private static final int[] TX_TYPES = {
            Vp9Constants.DCT_DCT, Vp9Constants.ADST_DCT, Vp9Constants.DCT_ADST, Vp9Constants.DCT_DCT, Vp9Constants.ADST_ADST,
            Vp9Constants.ADST_DCT, Vp9Constants.DCT_ADST, Vp9Constants.DCT_ADST, Vp9Constants.ADST_DCT, Vp9Constants.ADST_ADST
    };

    private final BoolDecoder decoder;
    private final BlockContexts contexts;
    private final CoefficientReader coefficients = new CoefficientReader();
    private final SymbolCounts counts;

    private int[] quantizers;
    private boolean lossless;
    // Of the current block
    private int above;
    private int left;
    private boolean hasTokens;

    ResidualParser(@NotNull BoolDecoder decoder, @NotNull BlockContexts contexts, @NotNull SymbolCounts counts) {
        this.decoder = decoder;
        this.contexts = contexts;
        this.counts = counts;
    }

    void startTile(@NotNull DecodingFrame frame) {
        this.quantizers = frame.quantizers;
        this.lossless = frame.header.lossless;
        this.coefficients.startTile(frame.probabilities, this.counts);
    }

    /**
     * Remembers for the next blocks that this one has no coefficients (reset_block_context). It doesn't read anything, but every block needs either this or {@link #parse}. Otherwise, the contexts of
     * the blocks after it are wrong, and the rest of the tile gets garbage.
     */
    void skip(@NotNull Block block) {
        this.contexts.aboveNonzero[block.miCol >> 3] &= ~createMask(block.miCol & 7, block.width8);
        this.contexts.leftNonzero &= ~createMask(block.miRow & 7, block.height8);
    }

    /**
     * The bits of all planes for some columns or rows of 8 luma pixels.
     */
    private static int createMask(int start, int count) {
        int mask = ((1 << count) - 1) << start;
        int lumaMask = ((1 << (count * 2)) - 1) << (start * 2);
        return lumaMask | (mask << 16) | (mask << 24);
    }

    /**
     * Reads all transform blocks and adds them to the stream.
     *
     * @return False if there isn't a single token, so the block is the same as one with skip.
     */
    boolean parse(@NotNull Block block, @NotNull RowCommands output) {
        int superblock = block.miCol >> 3;
        this.above = this.contexts.aboveNonzero[superblock];
        this.left = this.contexts.leftNonzero;
        this.hasTokens = false;
        int countPosition = output.size;
        output.ensure(1);
        output.size++;
        int count = this.parsePlane(block, output, 0, block.txSize, 1);
        count += this.parsePlane(block, output, 1, block.chromaTxSize, 0);
        count += this.parsePlane(block, output, 2, block.chromaTxSize, 0);
        output.data[countPosition] = count;
        // Transform blocks can reach over the edge of the frame, but only the part inside of it counts for the contexts
        this.contexts.aboveNonzero[superblock] = this.above & ~createMask((block.miCol & 7) + block.visibleWidth8, block.width8 - block.visibleWidth8);
        this.contexts.leftNonzero = this.left & ~createMask((block.miRow & 7) + block.visibleHeight8, block.height8 - block.visibleHeight8);
        return this.hasTokens;
    }

    /**
     * Reads the transform blocks of one plane.
     *
     * @param unitShift Base 2 logarithm of the number of 4x4 blocks per 8 luma pixels.
     * @return The number of transform blocks that it added.
     */
    private int parsePlane(Block block, RowCommands output, int plane, int txSize, int unitShift) {
        int width = block.visibleWidth8 << unitShift;
        int height = block.visibleHeight8 << unitShift;
        int step = 1 << txSize;
        int mask = (1 << step) - 1;
        int aboveShift = PLANE_SHIFTS[plane] + ((block.miCol & 7) << unitShift);
        int leftShift = PLANE_SHIFTS[plane] + ((block.miRow & 7) << unitShift);
        int planeType = (plane == 0) ? 0 : 1;
        int refType = block.isInter ? 1 : 0;
        int quantizer = (block.segmentId * 4) + (planeType * 2);
        int dcQuantizer = this.quantizers[quantizer];
        int acQuantizer = this.quantizers[quantizer + 1];
        boolean hasTypes = (plane == 0) && !block.isInter && !this.lossless && (txSize != Vp9Constants.TX_32X32);
        int txType = hasTypes ? TX_TYPES[block.intraModes & 15] : Vp9Constants.DCT_DCT;
        boolean differentTypes = hasTypes && block.isSmall();
        int above = this.above;
        int left = this.left;
        int maxInts = 1 + (16 << (txSize * 2));
        int[] data = output.data;
        int position = output.size;
        int count = 0;
        for (int y = 0; y < height; y += step) {
            int leftMask = mask << (leftShift + y);
            for (int x = 0; x < width; x += step) {
                if (differentTypes) txType = TX_TYPES[(block.intraModes >> (((y * 2) + x) * 4)) & 15];
                int aboveMask = mask << (aboveShift + x);
                if ((data.length - position) < maxInts) {
                    output.size = position;
                    data = output.ensure(maxInts);
                }
                int context = (((above & aboveMask) != 0) ? 1 : 0) + (((left & leftMask) != 0) ? 1 : 0);
                int coefficients = this.coefficients.read(this.decoder, txSize, txType, planeType, refType, context, dcQuantizer, acQuantizer, data, position + 1);
                if (this.coefficients.getEndOfBlock() != 0) {
                    above |= aboveMask;
                    left |= leftMask;
                    this.hasTokens = true;
                } else {
                    above &= ~aboveMask;
                    left &= ~leftMask;
                    // Inter blocks only have the transform blocks that change something
                    if (block.isInter) continue;
                }
                data[position] = coefficients | (txType << BlockCommands.TX_TYPE_SHIFT) | (txSize << BlockCommands.TX_SIZE_SHIFT) | (x << BlockCommands.TX_X_SHIFT) | (y << BlockCommands.TX_Y_SHIFT) | (plane << BlockCommands.TX_PLANE_SHIFT);
                position += 1 + coefficients;
                count++;
            }
        }
        output.size = position;
        this.above = above;
        this.left = left;
        return count;
    }

}
