package de.keksuccino.persephone.media.video.vp8.parse;

import de.keksuccino.persephone.media.util.ByteAccess;
import de.keksuccino.persephone.media.video.vp8.Vp8Constants;
import de.keksuccino.persephone.media.video.vp8.Vp8Tables;
import de.keksuccino.persephone.media.video.vp8.frame.DecodingFrame;
import de.keksuccino.persephone.media.video.vpx.BoolDecoder;
import org.jetbrains.annotations.NotNull;
import java.util.Arrays;

/**
 * Reads the coefficients of macroblocks (section 13 of RFC 6386) and dequantizes them. One object per thread.<br><br>
 *
 * Most of the time of the whole parser goes into the loop here, so it works on local copies of the state of the {@link BoolDecoder}. It must not call any method that the JIT compiler doesn't
 * inline, not even in rare cases: a call inside of a loop makes it keep all these variables in memory instead of registers.<br>
 * The state is the one of {@link BoolDecoder}, except that BoolRange is a plain number. After new data got added, there are at least 23 bits behind BoolValue. A bit takes up to 7 of them, and the
 * sign only 1. So not every bit has to check if there are enough: three normal bits and a sign are always possible.
 */
final class TokenParser {

    private static final int COEFFICIENTS = 16;
    private static final int CONTEXTS = 3;
    private static final int NODES = 11;
    private static final int BANDS = 8;
    private static final int BLOCK_TYPES = 4;
    /** Number of entries of a block type in {@link #probabilities}. */
    private static final int TYPE_SIZE = COEFFICIENTS * CONTEXTS;

    /** The token DCT_CAT1. The tokens up to 4 are the absolute values of coefficients. */
    private static final int FIRST_CATEGORY = 5;
    // The smallest absolute values of DCT_CAT1 to DCT_CAT6, and the probabilities of their additional bits (Pcat1 to Pcat6). Every list ends with a 0
    private static final int[] CATEGORY_MINIMUMS = {5, 7, 11, 19, 35, 67};
    private static final int[] CATEGORY_STARTS = {0, 2, 5, 9, 14, 20};
    private static final int[] CATEGORY_PROBABILITIES = {159, 0, 165, 145, 0, 173, 148, 140, 0, 176, 155, 140, 135, 0, 180, 157, 141, 134, 130, 0, 254, 254, 243, 230, 196, 177, 153, 140, 133, 130, 129, 0};
    /** The part of a command that has the position, for every index in the zigzag order. */
    private static final int[] POSITIONS = new int[COEFFICIENTS];

    // Contexts: one bit per block, if it had tokens. Bit 0 to 3 are the luma blocks, 4 and 5 U, 6 and 7 V and 8 the Y2 block
    private static final int Y2_CONTEXT = 1 << 8;

    static {
        for (int i = 0; i < COEFFICIENTS; i++) POSITIONS[i] = Vp8Tables.ZIGZAG[i] << MacroblockCommands.COEFFICIENT_POSITION_SHIFT;
    }

    /** The first 8 nodes of the token tree for every context, one byte per node, at {@code (block type * 16 + index in the zigzag order) * 3 + context}. */
    private final long[] probabilities = new long[BLOCK_TYPES * TYPE_SIZE];
    /** The same for the last 3 nodes, which only large coefficients need. */
    private final int[] lastProbabilities = new int[BLOCK_TYPES * TYPE_SIZE];

    /** The contexts of the macroblocks above. */
    private int[] above = new int[1];
    private int left;

    /** The contexts for the blocks of the plane that gets read: 4 bits for the ones above, and 4 for the ones on the left. */
    private int contexts;

    // The results for the current macroblock
    /** The bits of the blocks that have coefficients, see {@link MacroblockCommands}. */
    int blocks;
    /** If there are any tokens. That's what counts for the loop filter, even if all coefficients are 0. */
    boolean hasTokens;
    /** Index behind the last coefficient in the output. */
    int end;

    void startFrame(@NotNull DecodingFrame frame) {
        byte[] source = frame.probabilities.coefficients;
        for (int type = 0; type < BLOCK_TYPES; type++) {
            for (int i = 0; i < COEFFICIENTS; i++) {
                int band = (type * BANDS) + Vp8Tables.COEFFICIENT_BANDS[i];
                for (int context = 0; context < CONTEXTS; context++) {
                    int offset = ((band * CONTEXTS) + context) * NODES;
                    long first = 0L;
                    int last = 0;
                    for (int node = 0; node < 8; node++) first |= (source[offset + node] & 0xFFL) << (node * 8);
                    for (int node = 8; node < NODES; node++) last |= (source[offset + node] & 0xFF) << ((node - 8) * 8);
                    int index = (((type * COEFFICIENTS) + i) * CONTEXTS) + context;
                    this.probabilities[index] = first;
                    this.lastProbabilities[index] = last;
                }
            }
        }
        if (this.above.length < frame.header.mbCols) this.above = new int[frame.header.mbCols];
        Arrays.fill(this.above, 0);
    }

    void startRow() {
        this.left = 0;
    }

    /**
     * Has to get called for macroblocks without coefficients.
     *
     * @param hasY2 If the macroblock would have a Y2 block. Otherwise, the context for the next Y2 block stays.
     */
    void skip(int mbCol, boolean hasY2) {
        int kept = hasY2 ? 0 : Y2_CONTEXT;
        this.above[mbCol] &= kept;
        this.left &= kept;
    }

    /**
     * Reads all coefficients of a macroblock and writes them in the format of {@link MacroblockCommands}, without the bits of the blocks.
     *
     * @param quantizers See {@link Quantizers}.
     * @param segment Index of the first quantizer.
     * @param output Needs room for {@link MacroblockCommands#MAX_INTS}.
     */
    void read(@NotNull BoolDecoder decoder, int mbCol, boolean hasY2, int @NotNull [] quantizers, int segment, int @NotNull [] output, int index) {
        this.blocks = 0;
        this.hasTokens = false;
        this.end = index;
        int above = this.above[mbCol];
        int left = this.left;
        int newAbove = above & Y2_CONTEXT;
        int newLeft = left & Y2_CONTEXT;
        if (hasY2) {
            this.contexts = (above >> 8) | ((left >> 8) << 4);
            this.readBlocks(decoder, Vp8Constants.Y2_BLOCK, MacroblockCommands.Y2_BLOCK, 0, quantizers[segment + Quantizers.Y2_DC], quantizers[segment + Quantizers.Y2_AC], output);
            newAbove = (this.contexts & 1) << 8;
            newLeft = newAbove;
        }
        this.contexts = (above & 15) | ((left & 15) << 4);
        this.readBlocks(decoder, hasY2 ? Vp8Constants.Y_BLOCK_AFTER_Y2 : Vp8Constants.Y_BLOCK, 0, 2, quantizers[segment + Quantizers.Y_DC], quantizers[segment + Quantizers.Y_AC], output);
        newAbove |= this.contexts & 15;
        newLeft |= this.contexts >> 4;
        for (int plane = 0; plane < 2; plane++) {
            int shift = 4 + (plane * 2);
            this.contexts = ((above >> shift) & 3) | (((left >> shift) & 3) << 4);
            this.readBlocks(decoder, Vp8Constants.UV_BLOCK, MacroblockCommands.FIRST_CHROMA_BLOCK + (plane * 4), 1, quantizers[segment + Quantizers.UV_DC], quantizers[segment + Quantizers.UV_AC], output);
            newAbove |= (this.contexts & 3) << shift;
            newLeft |= (this.contexts >> 4) << shift;
        }
        this.above[mbCol] = newAbove;
        this.left = newLeft;
    }

    /**
     * Reads the blocks of a plane.
     *
     * @param firstBlock Number of the first block in {@link #blocks}.
     * @param sizeLog2 Base 2 logarithm of the number of blocks in every direction.
     */
    private void readBlocks(BoolDecoder decoder, int type, int firstBlock, int sizeLog2, int dcQuantizer, int acQuantizer, int[] output) {
        long[] probabilities = this.probabilities;
        int typeOffset = type * TYPE_SIZE;
        int firstCoefficient = (type == Vp8Constants.Y_BLOCK_AFTER_Y2) ? 1 : 0;
        byte[] data = decoder.data;
        int end = decoder.end;
        int position = decoder.position;
        int range = (int) (decoder.range >>> BoolDecoder.VALUE_SHIFT);
        long window = decoder.window;
        int contexts = this.contexts;
        int blocks = 0;
        boolean hasTokens = false;
        int index = this.end;
        for (int block = 0, count = 1 << (2 * sizeLog2); block < count; block++) {
            int aboveShift = block & ((1 << sizeLog2) - 1);
            int leftShift = 4 + (block >> sizeLog2);
            int i = firstCoefficient;
            int entry = typeOffset + (i * CONTEXTS) + ((contexts >> aboveShift) & 1) + ((contexts >> leftShift) & 1);
            int start = index;
            // Every round reads the tokens up to the next coefficient that isn't 0
            tokenLoop:
            while (true) {
                // Enough for DCT_EOB, DCT_0, DCT_1 and the sign
                if ((int) window == 0) {
                    int marker = Long.numberOfTrailingZeros(window);
                    window = (window & (window - 1L)) | ((((long) (int) ByteAccess.BIG_ENDIAN_INTS.get(data, Math.min(position, end)) << 32) | BoolDecoder.MARKER) >>> (63 - marker));
                    position += 4;
                }
                long nodes = probabilities[entry];
                int split;
                long bigSplit;
                int shift;
                // DCT_EOB
                split = 1 + (((range - 1) * (int) (nodes & 0xFFL)) >>> 8);
                bigSplit = (long) split << BoolDecoder.VALUE_SHIFT;
                if (window < bigSplit) {
                    range = split;
                    shift = Integer.numberOfLeadingZeros(range) - 24;
                    window <<= shift;
                    range <<= shift;
                    break;
                }
                window -= bigSplit;
                range -= split;
                shift = Integer.numberOfLeadingZeros(range) - 24;
                window <<= shift;
                range <<= shift;
                // DCT_0. There can't be a DCT_EOB right behind it
                while (true) {
                    split = 1 + (((range - 1) * ((int) (nodes >>> 8) & 0xFF)) >>> 8);
                    bigSplit = (long) split << BoolDecoder.VALUE_SHIFT;
                    if (window >= bigSplit) break;
                    range = split;
                    shift = Integer.numberOfLeadingZeros(range) - 24;
                    window <<= shift;
                    range <<= shift;
                    if ((int) window == 0) {
                        int marker = Long.numberOfTrailingZeros(window);
                        window = (window & (window - 1L)) | ((((long) (int) ByteAccess.BIG_ENDIAN_INTS.get(data, Math.min(position, end)) << 32) | BoolDecoder.MARKER) >>> (63 - marker));
                        position += 4;
                    }
                    if (++i == COEFFICIENTS) break tokenLoop;
                    entry = typeOffset + (i * CONTEXTS);
                    nodes = probabilities[entry];
                }
                window -= bigSplit;
                range -= split;
                shift = Integer.numberOfLeadingZeros(range) - 24;
                window <<= shift;
                range <<= shift;
                int value;
                int nextContext;
                // DCT_1
                split = 1 + (((range - 1) * ((int) (nodes >>> 16) & 0xFF)) >>> 8);
                bigSplit = (long) split << BoolDecoder.VALUE_SHIFT;
                if (window < bigSplit) {
                    range = split;
                    shift = Integer.numberOfLeadingZeros(range) - 24;
                    window <<= shift;
                    range <<= shift;
                    value = 1;
                    nextContext = 1;
                } else {
                    window -= bigSplit;
                    range -= split;
                    shift = Integer.numberOfLeadingZeros(range) - 24;
                    window <<= shift;
                    range <<= shift;
                    if ((int) window == 0) {
                        int marker = Long.numberOfTrailingZeros(window);
                        window = (window & (window - 1L)) | ((((long) (int) ByteAccess.BIG_ENDIAN_INTS.get(data, Math.min(position, end)) << 32) | BoolDecoder.MARKER) >>> (63 - marker));
                        position += 4;
                    }
                    nextContext = 2;
                    // The rest of the tree. The bits of a node are at "node * 4", because nodes are two numbers in the tree and one byte in the probabilities
                    int node = 6;
                    do {
                        int probability = ((node < 16) ? (int) (nodes >>> (node * 4)) : (this.lastProbabilities[entry] >>> ((node - 16) * 4))) & 0xFF;
                        split = 1 + (((range - 1) * probability) >>> 8);
                        bigSplit = (long) split << BoolDecoder.VALUE_SHIFT;
                        if (window >= bigSplit) {
                            window -= bigSplit;
                            range -= split;
                            node++;
                        } else {
                            range = split;
                        }
                        shift = Integer.numberOfLeadingZeros(range) - 24;
                        window <<= shift;
                        range <<= shift;
                        if ((int) window == 0) {
                            int marker = Long.numberOfTrailingZeros(window);
                            window = (window & (window - 1L)) | ((((long) (int) ByteAccess.BIG_ENDIAN_INTS.get(data, Math.min(position, end)) << 32) | BoolDecoder.MARKER) >>> (63 - marker));
                            position += 4;
                        }
                        node = Vp8Tables.TOKEN_TREE[node];
                    } while (node > 0);
                    value = -node;
                    if (value >= FIRST_CATEGORY) {
                        int category = value - FIRST_CATEGORY;
                        value = 0;
                        for (int j = CATEGORY_STARTS[category]; CATEGORY_PROBABILITIES[j] != 0; j++) {
                            split = 1 + (((range - 1) * CATEGORY_PROBABILITIES[j]) >>> 8);
                            bigSplit = (long) split << BoolDecoder.VALUE_SHIFT;
                            value <<= 1;
                            if (window >= bigSplit) {
                                window -= bigSplit;
                                range -= split;
                                value++;
                            } else {
                                range = split;
                            }
                            shift = Integer.numberOfLeadingZeros(range) - 24;
                            window <<= shift;
                            range <<= shift;
                            if ((int) window == 0) {
                                int marker = Long.numberOfTrailingZeros(window);
                                window = (window & (window - 1L)) | ((((long) (int) ByteAccess.BIG_ENDIAN_INTS.get(data, Math.min(position, end)) << 32) | BoolDecoder.MARKER) >>> (63 - marker));
                                position += 4;
                            }
                        }
                        value += CATEGORY_MINIMUMS[category];
                    }
                }
                // The sign without branches, because nobody can predict it: mask is -1 if the bit is 0
                split = (range + 1) >> 1;
                bigSplit = (long) split << BoolDecoder.VALUE_SHIFT;
                window -= bigSplit;
                long mask = window >> 63;
                window += bigSplit & mask;
                range = (range - split) + (((split << 1) - range) & (int) mask);
                shift = Integer.numberOfLeadingZeros(range) - 24;
                window <<= shift;
                range <<= shift;
                value *= (i == 0) ? dcQuantizer : acQuantizer;
                int sign = (int) ~mask;
                output[index++] = POSITIONS[i] | (((value ^ sign) - sign) & 0xFFFF);
                if (++i == COEFFICIENTS) break;
                entry = typeOffset + (i * CONTEXTS) + nextContext;
            }
            int contextBits = (1 << aboveShift) | (1 << leftShift);
            if (i > firstCoefficient) {
                contexts |= contextBits;
                hasTokens = true;
            } else {
                contexts &= ~contextBits;
            }
            if (index > start) {
                output[index - 1] |= MacroblockCommands.COEFFICIENT_LAST;
                blocks |= 1 << block;
            }
        }
        if ((int) window == 0) {
            // The next plane starts with a new check, but everything else that reads bits expects that there are enough
            int marker = Long.numberOfTrailingZeros(window);
            window = (window & (window - 1L)) | ((((long) (int) ByteAccess.BIG_ENDIAN_INTS.get(data, Math.min(position, end)) << 32) | BoolDecoder.MARKER) >>> (63 - marker));
            position += 4;
        }
        decoder.position = position;
        decoder.range = (long) range << BoolDecoder.VALUE_SHIFT;
        decoder.window = window;
        this.contexts = contexts;
        this.blocks |= blocks << firstBlock;
        this.hasTokens |= hasTokens;
        this.end = index;
    }

}
