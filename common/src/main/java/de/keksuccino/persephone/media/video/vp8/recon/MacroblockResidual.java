package de.keksuccino.persephone.media.video.vp8.recon;

import de.keksuccino.persephone.media.video.decoder.pixel.ConstantAdder;
import de.keksuccino.persephone.media.video.vp8.frame.Vp8Frame;
import de.keksuccino.persephone.media.video.vp8.parse.MacroblockCommands;
import java.util.Arrays;

/**
 * Reads the coefficients of macroblocks from the command stream, transforms them and adds them to the prediction (section 14 of RFC 6386). One object per thread, because it has scratch memory.
 */
final class MacroblockResidual {

    /** The upper half of a coefficient with position 0 if it's also the last one of its block. */
    private static final int ONLY_DC = MacroblockCommands.COEFFICIENT_LAST >>> 16;

    /** The coefficients of a subblock in the format of {@link InverseTransform#add}. All 0 between two blocks. */
    private final long[] coefficients = new long[8];
    /** The coefficients of a subblock with huge ones. */
    private final short[] hugeCoefficients = new short[16];
    /** The DC coefficients of the luma blocks if the macroblock has a Y2 block. */
    private final short[] lumaDc = new short[16];
    /** The blocks of the current macroblock that have coefficients, see {@link MacroblockCommands}. */
    private int blocks;

    /**
     * Has to get called before {@link #addBlock} and {@link #addChroma}, once for every macroblock whose blocks get added one by one. That's the case for B_PRED. {@link #add} calls it on its own.
     *
     * @param blocks The bits of the blocks that have coefficients, see {@link MacroblockCommands}.
     */
    void start(int blocks) {
        this.blocks = blocks;
        // An exception could have left something behind
        Arrays.fill(this.coefficients, 0L);
    }

    /**
     * Adds the residual of a whole macroblock, which has to be predicted completely before. Not for B_PRED, because the subblocks of these macroblocks need the finished pixels of each other.
     *
     * @param position Index of the bits of the blocks.
     * @return Index of the first int after the macroblock.
     */
    int add(int[] data, int position, Vp8Frame picture, int mbRow, int mbCol) {
        this.start(data[position++]);
        byte[] pixels = picture.planes[0];
        int stride = picture.strides[0];
        int offset = Vp8Frame.ORIGIN + (((mbRow * stride) + mbCol) << 4);
        short[] lumaDc = this.lumaDc;
        if ((this.blocks >> MacroblockCommands.Y2_BLOCK) != 0) {
            position = this.readY2(data, position);
        } else {
            Arrays.fill(lumaDc, (short) 0);
        }
        int lumaBlocks = this.blocks & MacroblockCommands.LUMA_BLOCKS;
        for (int y = 0; y < 4; y++) {
            for (int x = 0; x < 4; x++) {
                int block = (y * 4) + x;
                int target = offset + (x * 4);
                if (((lumaBlocks >> block) & 1) != 0) {
                    position = this.addBlock(data, position, lumaDc[block], pixels, target, stride);
                } else {
                    addDc(lumaDc[block], pixels, target, stride);
                }
            }
            offset += stride * 4;
        }
        return this.addChroma(data, position, picture, mbRow, mbCol);
    }

    /**
     * Adds the residual of the chroma blocks. {@link #start} has to get called for the same macroblock before, otherwise this reads the coefficients of the wrong blocks.
     *
     * @param position Index of the first chroma coefficient.
     * @return Index of the first int after the macroblock.
     */
    int addChroma(int[] data, int position, Vp8Frame picture, int mbRow, int mbCol) {
        int chromaBlocks = (this.blocks >> MacroblockCommands.FIRST_CHROMA_BLOCK) & 0xFF;
        while (chromaBlocks != 0) {
            int block = Integer.numberOfTrailingZeros(chromaBlocks);
            chromaBlocks &= chromaBlocks - 1;
            int plane = 1 + (block >> 2);
            int stride = picture.strides[plane];
            int offset = Vp8Frame.ORIGIN + (((mbRow << 3) + ((block & 2) << 1)) * stride) + (mbCol << 3) + ((block & 1) << 2);
            position = this.addBlock(data, position, 0, picture.planes[plane], offset, stride);
        }
        return position;
    }

    /**
     * Adds the residual of a 4x4 block that has coefficients in the stream. {@link #start} has to get called for the same macroblock before.
     *
     * @param dc The DC coefficient if it comes from the Y2 block, otherwise 0.
     * @return Index of the first int after the block.
     */
    int addBlock(int[] data, int position, int dc, byte[] pixels, int offset, int stride) {
        int command = data[position];
        if ((command >>> MacroblockCommands.COEFFICIENT_POSITION_SHIFT) == ONLY_DC) {
            addDc((short) command, pixels, offset, stride);
            return position + 1;
        }
        long[] coefficients = this.coefficients;
        coefficients[0] = dc;
        int first = position;
        int range = dc + InverseTransform.LIMIT;
        do {
            command = data[position++];
            int value = (short) command;
            // Two coefficients per long, the one with the odd position in the upper half
            coefficients[(command >>> 17) & 7] += (long) value << ((command >>> 11) & 32);
            range |= value + InverseTransform.LIMIT;
        } while (command >= 0);
        if ((range & -(2 * InverseTransform.LIMIT)) == 0) {
            InverseTransform.add(coefficients, pixels, offset, stride);
        } else {
            Arrays.fill(coefficients, 0L);
            this.addHugeBlock(data, first, dc, pixels, offset, stride);
        }
        return position;
    }

    private void addHugeBlock(int[] data, int position, int dc, byte[] pixels, int offset, int stride) {
        short[] coefficients = this.hugeCoefficients;
        Arrays.fill(coefficients, (short) 0);
        coefficients[0] = (short) dc;
        int command;
        do {
            command = data[position++];
            coefficients[(command >>> MacroblockCommands.COEFFICIENT_POSITION_SHIFT) & 15] = (short) command;
        } while (command >= 0);
        InverseTransform.addHuge(coefficients, pixels, offset, stride);
    }

    /**
     * The result of the inverse transform if there is only a DC coefficient.
     */
    private static void addDc(int dc, byte[] pixels, int offset, int stride) {
        int value = (dc + 4) >> 3;
        if (value != 0) ConstantAdder.addToBlock(value, pixels, offset, stride, 4, 4);
    }

    /**
     * Reads the Y2 block and inverts its Walsh-Hadamard transform (section 14.3). The results are the DC coefficients of the luma blocks.
     */
    private int readY2(int[] data, int position) {
        // Everything gets calculated with 16 bits, huge coefficients can overflow
        short[] values = this.lumaDc;
        int command = data[position];
        if ((command >>> MacroblockCommands.COEFFICIENT_POSITION_SHIFT) == ONLY_DC) {
            Arrays.fill(values, (short) (((short) command + 3) >> 3));
            return position + 1;
        }
        Arrays.fill(values, (short) 0);
        do {
            command = data[position++];
            values[(command >>> MacroblockCommands.COEFFICIENT_POSITION_SHIFT) & 15] = (short) command;
        } while (command >= 0);
        for (int i = 0; i < 4; i++) {
            int a = values[i] + values[i + 12];
            int b = values[i + 4] + values[i + 8];
            int c = values[i + 4] - values[i + 8];
            int d = values[i] - values[i + 12];
            values[i] = (short) (a + b);
            values[i + 4] = (short) (c + d);
            values[i + 8] = (short) (a - b);
            values[i + 12] = (short) (d - c);
        }
        for (int i = 0; i < 16; i += 4) {
            int a = values[i] + values[i + 3] + 3;
            int b = values[i + 1] + values[i + 2];
            int c = values[i + 1] - values[i + 2];
            int d = values[i] - values[i + 3] + 3;
            values[i] = (short) ((short) (a + b) >> 3);
            values[i + 1] = (short) ((short) (c + d) >> 3);
            values[i + 2] = (short) ((short) (a - b) >> 3);
            values[i + 3] = (short) ((short) (d - c) >> 3);
        }
        return position;
    }

}
