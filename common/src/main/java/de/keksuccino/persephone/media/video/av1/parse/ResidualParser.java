package de.keksuccino.persephone.media.video.av1.parse;

import de.keksuccino.persephone.media.video.av1.Av1Constants;
import de.keksuccino.persephone.media.video.av1.Av1Tables;
import de.keksuccino.persephone.media.video.av1.entropy.Cdfs;
import de.keksuccino.persephone.media.video.av1.entropy.CoefficientReader;
import de.keksuccino.persephone.media.video.av1.entropy.RangeDecoder;
import de.keksuccino.persephone.media.video.av1.frame.DecodingFrame;
import de.keksuccino.persephone.media.video.av1.header.FrameHeader;
import de.keksuccino.persephone.media.video.decoder.Quantizers;
import de.keksuccino.persephone.media.video.decoder.job.RowCommands;
import org.jetbrains.annotations.NotNull;
import java.util.Arrays;

import static de.keksuccino.persephone.media.util.ByteAccess.INTS;
import static de.keksuccino.persephone.media.util.ByteAccess.LONGS;
import static de.keksuccino.persephone.media.util.ByteAccess.SHORTS;

/**
 * Reads the residual of blocks, the difference between the prediction and the real pixels (sections 5.11.34 to 5.11.47 of the specification). It's split into transform
 * blocks, which are stored as coefficients. The parser dequantizes them and writes the transform blocks of the command stream.<br>
 * Every block needs either {@link #parse} or {@link #skip}, because both set the contexts for the blocks after it.
 */
final class ResidualParser {

    /** Bits of the contexts, see {@link #above}, in all 8 bytes of a long. */
    private static final long LEVELS = 0x3F3F3F3F3F3F3F3FL;
    private static final long LEVELS_ABOVE_3 = 0x3C3C3C3C3C3C3C3CL;
    private static final int NEGATIVE_DC_SHIFT = 6;
    private static final int POSITIVE_DC_SHIFT = 7;
    /** The lowest bit of all 8 bytes of a long. */
    private static final long ONES = 0x0101010101010101L;

    /** Context of all_zero for luma blocks with several transforms, at {@code above * 3 + left}, with 0 for no levels, 1 for levels up to 3 and 2 for higher ones. */
    private static final byte[] LUMA_ALL_ZERO_CONTEXTS = {1, 2, 3, 2, 4, 5, 3, 5, 6};
    /** The transform size for every width and height, at {@code log2(width / 4) * 5 + log2(height / 4)}. */
    private static final byte[] TX_SIZES = new byte[25];

    static {
        for (int txSize = 0; txSize < Av1Constants.TX_SIZES_ALL; txSize++) {
            TX_SIZES[((Av1Tables.TX_WIDTH_LOG2[txSize] - 2) * 5) + Av1Tables.TX_HEIGHT_LOG2[txSize] - 2] = (byte) txSize;
        }
    }

    /**
     * What transform blocks need to know about the ones above them to calculate their contexts (AboveLevelContext and AboveDcContext): one byte per unit of 4 pixels for every
     * plane, in the format that {@link CoefficientReader#read} returns. Units outside of the frame never get written and stay 0, so the contexts can be calculated without
     * looking at the edges of the frame.
     */
    private final byte[][] above = {new byte[0], new byte[0], new byte[0]};
    /** LeftLevelContext and LeftDcContext, in the same format. The index is the vertical position modulo 32. */
    private final byte[][] left = new byte[3][32];
    private final TransformTypeParser types = new TransformTypeParser();
    private final CoefficientReader coefficients = new CoefficientReader();

    private FrameHeader header;
    private RangeDecoder decoder;
    private Block block;
    private RowCommands output;
    private int transformBlocks;
    /** The subsampling of the chroma planes. */
    private int chromaShiftX;
    private int chromaShiftY;
    /** The quantizer index that the quantizers below are for. */
    private int qIndex;
    /** Quantizers of the current block, per plane. */
    private final int[] dcQuantizers = new int[3];
    private final int[] acQuantizers = new int[3];

    /**
     * Forgets the frame, so a thread without work doesn't keep its memory alive.
     */
    void clearFrame() {
        this.output = null;
    }

    public void startTile(@NotNull DecodingFrame frame, @NotNull RangeDecoder decoder, int miRowStart, int miRowEnd, int miColStart, int miColEnd) {
        this.header = frame.header;
        this.decoder = decoder;
        this.chromaShiftX = this.header.sequence.subsamplingX;
        this.chromaShiftY = this.header.sequence.subsamplingY;
        this.qIndex = -1;
        this.types.startTile(this.header, decoder);
        for (int plane = 0; plane < 3; plane++) {
            // Blocks can reach over the right edge of the frame
            int length = this.header.miCols + 32;
            if (this.above[plane].length < length) this.above[plane] = new byte[length];
            Arrays.fill(this.above[plane], (byte) 0);
        }
        this.coefficients.startTile(this.header.sequence.bitDepth);
    }

    /** Clears the contexts on the left, at the start of every superblock row of a tile. */
    public void startSuperblockRow() {
        for (byte[] contexts : this.left) {
            Arrays.fill(contexts, (byte) 0);
        }
    }

    /**
     * Has to get called instead of {@link #parse} for every block without a residual. Clears the contexts that the block leaves for later ones (reset_block_context),
     * otherwise they would still have the values of an older block, and all symbols after that would be wrong.
     */
    public void skip(@NotNull Block block) {
        int planes = block.hasChroma ? 3 : 1;
        for (int plane = 0; plane < planes; plane++) {
            int shiftX = (plane == 0) ? 0 : this.chromaShiftX;
            int shiftY = (plane == 0) ? 0 : this.chromaShiftY;
            int x4 = block.miCol >> shiftX;
            int y4 = (block.miRow >> shiftY) & 31;
            Runs.fill(this.above[plane], x4, Math.max(1, block.width4 >> shiftX), 0);
            Runs.fill(this.left[plane], y4, Math.max(1, block.height4 >> shiftY), 0);
        }
    }

    /** Reads the residual of a block that isn't skip and writes its transform blocks (see {@link BlockCommands}), starting with their number. */
    public void parse(@NotNull Block block, @NotNull RowCommands output) {
        this.block = block;
        this.output = output;
        this.transformBlocks = 0;
        output.ensure(1);
        int countIndex = output.size++;
        if (block.qIndex != this.qIndex) this.updateQuantizers(block.qIndex);
        // The residual of blocks above 64x64 is split into 64x64 chunks
        int width4 = Math.min(block.width4, 16);
        int height4 = Math.min(block.height4, 16);
        int chromaWidth4 = Math.max(1, width4 >> this.chromaShiftX);
        int chromaHeight4 = Math.max(1, height4 >> this.chromaShiftY);
        for (int y4 = 0; y4 < block.height4; y4 += 16) {
            for (int x4 = 0; x4 < block.width4; x4 += 16) {
                this.parseLuma(block.miCol + x4, block.miRow + y4, width4, height4);
                if (block.hasChroma) {
                    int chromaX4 = (block.miCol + x4) >> this.chromaShiftX;
                    int chromaY4 = (block.miRow + y4) >> this.chromaShiftY;
                    int txSize = block.lossless ? Av1Constants.TX_4X4 : block.chromaTxSize;
                    this.parseUniform(1, chromaX4, chromaY4, chromaWidth4, chromaHeight4, txSize);
                    this.parseUniform(2, chromaX4, chromaY4, chromaWidth4, chromaHeight4, txSize);
                }
            }
        }
        output.data[countIndex] = this.transformBlocks;
    }

    /**
     * Looks up the quantizers of all planes for a quantizer index (get_dc_quant and get_ac_quant).
     */
    private void updateQuantizers(int qIndex) {
        FrameHeader header = this.header;
        int bitDepth = header.sequence.bitDepth;
        this.qIndex = qIndex;
        this.dcQuantizers[0] = Quantizers.dc(qIndex + header.deltaQYDc, bitDepth);
        this.dcQuantizers[1] = Quantizers.dc(qIndex + header.deltaQUDc, bitDepth);
        this.dcQuantizers[2] = Quantizers.dc(qIndex + header.deltaQVDc, bitDepth);
        this.acQuantizers[0] = Quantizers.ac(qIndex, bitDepth);
        this.acQuantizers[1] = Quantizers.ac(qIndex + header.deltaQUAc, bitDepth);
        this.acQuantizers[2] = Quantizers.ac(qIndex + header.deltaQVAc, bitDepth);
    }

    private void parseLuma(int x4, int y4, int width4, int height4) {
        if (this.block.lossless) {
            this.parseUniform(0, x4, y4, width4, height4, Av1Constants.TX_4X4);
        } else if (this.block.isInter) {
            this.parseTree(x4, y4, width4, height4);
        } else {
            this.parseUniform(0, x4, y4, width4, height4, this.block.txSize);
        }
    }

    /**
     * Reads a part of a plane that has transform blocks with the same size.
     */
    private void parseUniform(int plane, int x4, int y4, int width4, int height4, int txSize) {
        int stepX = Av1Tables.TX_WIDTH[txSize] >> 2;
        int stepY = Av1Tables.TX_HEIGHT[txSize] >> 2;
        for (int y = 0; y < height4; y += stepY) {
            for (int x = 0; x < width4; x += stepX) {
                this.parseTransformBlock(plane, x4 + x, y4 + y, txSize);
            }
        }
    }

    /**
     * transform_tree: reads the luma transform blocks of an inter block.
     */
    private void parseTree(int x4, int y4, int width4, int height4) {
        if ((x4 >= this.header.miCols) || (y4 >= this.header.miRows)) return;
        Block block = this.block;
        int txSize = block.hasInterTxSizes ? block.interTxSizes[((y4 - block.miRow) << 5) + (x4 - block.miCol)] : block.txSize;
        if ((width4 <= (Av1Tables.TX_WIDTH[txSize] >> 2)) && (height4 <= (Av1Tables.TX_HEIGHT[txSize] >> 2))) {
            this.parseTransformBlock(0, x4, y4, findTxSize(width4, height4));
            return;
        }
        int stepX = (width4 >= height4) ? (width4 >> 1) : width4;
        int stepY = (height4 >= width4) ? (height4 >> 1) : height4;
        for (int y = 0; y < height4; y += stepY) {
            for (int x = 0; x < width4; x += stepX) {
                this.parseTree(x4 + x, y4 + y, stepX, stepY);
            }
        }
    }

    private static int findTxSize(int width4, int height4) {
        return TX_SIZES[(Integer.numberOfTrailingZeros(width4) * 5) + Integer.numberOfTrailingZeros(height4)];
    }

    /**
     * Reads a transform block and writes it into the command stream (the parsing part of transform_block, and coeffs): if it has any coefficients, then its type, and then the
     * coefficients with the {@link CoefficientReader}. Does nothing for transform blocks that start outside of the frame, because they aren't in the bitstream.
     *
     * @param x4 Horizontal position in the plane, in units of 4 pixels.
     * @param y4 Vertical position in the plane, in units of 4 pixels.
     */
    private void parseTransformBlock(int plane, int x4, int y4, int txSize) {
        Block block = this.block;
        int shiftX = (plane == 0) ? 0 : this.chromaShiftX;
        int shiftY = (plane == 0) ? 0 : this.chromaShiftY;
        int maxX4 = this.header.miCols >> shiftX;
        int maxY4 = this.header.miRows >> shiftY;
        if ((x4 >= maxX4) || (y4 >= maxY4)) return;
        RangeDecoder decoder = this.decoder;
        byte[] above = this.above[plane];
        byte[] left = this.left[plane];
        int leftIndex = y4 & 31;
        int width4 = Av1Tables.TX_WIDTH[txSize] >> 2;
        int height4 = Av1Tables.TX_HEIGHT[txSize] >> 2;
        int sizeContext = (Av1Tables.TX_SIZE_SQR[txSize] + Av1Tables.TX_SIZE_SQR_UP[txSize] + 1) >> 1;
        int relativeX4 = x4 - (block.miCol >> shiftX);
        int relativeY4 = y4 - (block.miRow >> shiftY);

        // Only transform blocks with 64 pixels have edges with 16 units
        long aboveContexts = loadContexts(above, x4, width4);
        long aboveContexts2 = (width4 == 16) ? (long) LONGS.get(above, x4 + 8) : 0L;
        long leftContexts = loadContexts(left, leftIndex, height4);
        long leftContexts2 = (height4 == 16) ? (long) LONGS.get(left, leftIndex + 8) : 0L;
        int allZeroContext = (plane == 0) ? this.lumaAllZeroContext(aboveContexts | aboveContexts2, leftContexts | leftContexts2, width4, height4) : this.chromaAllZeroContext(aboveContexts | aboveContexts2, leftContexts | leftContexts2, width4, height4);
        boolean allZero = decoder.bool(Cdfs.TXB_SKIP + (((sizeContext * 13) + allZeroContext) * Cdfs.TXB_SKIP_SIZE));

        int[] data = this.output.ensure(1);
        int headerIndex = this.output.size++;
        int count = 0;
        int txType = Av1Constants.DCT_DCT;
        int context = 0;
        if (!allZero) txType = (plane == 0) ? this.types.readLuma(block, txSize) : this.types.getChroma(block, txSize, relativeX4, relativeY4);
        if ((plane == 0) && block.isInter && block.hasChroma) this.types.storeLuma(relativeX4, relativeY4, width4, height4, txType);
        if (!allZero) {
            int planeType = (plane == 0) ? 0 : 1;
            int endOfBlock = this.coefficients.readEndOfBlock(decoder, planeType, txSize, sizeContext, txType);
            int signContext = dcSignContext(countBits(aboveContexts, aboveContexts2, leftContexts, leftContexts2, POSITIVE_DC_SHIFT) - countBits(aboveContexts, aboveContexts2, leftContexts, leftContexts2, NEGATIVE_DC_SHIFT));
            byte[] matrices = null;
            int matrix = 0;
            if (this.header.usingQmatrix && (txType < Av1Constants.IDTX) && (this.header.segQmLevel[plane][block.segmentId] < 15)) {
                matrices = QuantizerMatrices.values();
                matrix = QuantizerMatrices.offset(this.header.segQmLevel[plane][block.segmentId], plane > 0, txSize);
            }
            data = this.output.ensure(endOfBlock);
            context = this.coefficients.read(decoder, planeType, txSize, sizeContext, txType, endOfBlock, signContext, this.dcQuantizers[plane], this.acQuantizers[plane], matrices, matrix, data, this.output.size);
            count = this.coefficients.getCount();
            this.output.size += count;
        }
        data[headerIndex] = count | (txType << BlockCommands.TX_TYPE_SHIFT) | (txSize << BlockCommands.TX_SIZE_SHIFT) | (relativeX4 << BlockCommands.TX_X_SHIFT)
                | (relativeY4 << BlockCommands.TX_Y_SHIFT) | (plane << BlockCommands.TX_PLANE_SHIFT);
        this.transformBlocks++;

        // Only inside of the frame, see the comment of the field above
        Runs.fill(above, x4, Math.min(width4, maxX4 - x4), context);
        Runs.fill(left, leftIndex, Math.min(height4, maxY4 - y4), context);
    }

    private int lumaAllZeroContext(long aboveContexts, long leftContexts, int width4, int height4) {
        if ((this.block.width4 == width4) && (this.block.height4 == height4)) return 0;
        return LUMA_ALL_ZERO_CONTEXTS[(levelCategory(aboveContexts) * 3) + levelCategory(leftContexts)];
    }

    private int chromaAllZeroContext(long aboveContexts, long leftContexts, int width4, int height4) {
        int context = 7 + ((aboveContexts != 0L) ? 1 : 0) + ((leftContexts != 0L) ? 1 : 0);
        int blockSize = Math.max(1, this.block.width4 >> this.chromaShiftX) * Math.max(1, this.block.height4 >> this.chromaShiftY);
        return (blockSize > (width4 * height4)) ? (context + 3) : context;
    }

    /**
     * @param contexts All context bytes along an edge, combined with OR.
     * @return 0 if all levels are 0, 1 if the highest one is 1 to 3, 2 if it's higher.
     */
    private static int levelCategory(long contexts) {
        return ((contexts & LEVELS_ABOVE_3) != 0L) ? 2 : ((contexts & LEVELS) != 0L) ? 1 : 0;
    }

    /**
     * Counts in how many of the 32 bytes of 4 longs a bit is set. That needs fewer steps than four times {@link Long#bitCount(long)}, which is slow on ARM processors.
     */
    private static int countBits(long a, long b, long c, long d, int shift) {
        // One sum of up to 4 per byte. The multiplication adds all of them up in the highest byte
        long sums = ((a >>> shift) & ONES) + ((b >>> shift) & ONES) + ((c >>> shift) & ONES) + ((d >>> shift) & ONES);
        return (int) ((sums * ONES) >>> 56);
    }

    /**
     * @param sum The number of positive DC coefficients minus the number of negative ones.
     */
    private static int dcSignContext(int sum) {
        return (sum < 0) ? 1 : (sum > 0) ? 2 : 0;
    }

    /**
     * Reads the contexts of the first 8 units (or less) of an edge. It never reads more bytes than needed, because reading bytes that were just written with separate stores is
     * slow on many processors.
     */
    private static long loadContexts(byte[] contexts, int index, int length) {
        return switch (length) {
            case 1 -> contexts[index] & 0xFF;
            case 2 -> (short) SHORTS.get(contexts, index) & 0xFFFF;
            case 4 -> (int) INTS.get(contexts, index) & 0xFFFFFFFFL;
            default -> (long) LONGS.get(contexts, index);
        };
    }

}
