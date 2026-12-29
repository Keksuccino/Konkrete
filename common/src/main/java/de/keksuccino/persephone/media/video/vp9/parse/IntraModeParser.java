package de.keksuccino.persephone.media.video.vp9.parse;

import de.keksuccino.persephone.media.video.vp9.Vp9Tables;
import de.keksuccino.persephone.media.video.vp9.entropy.IntraFrameProbabilities;
import de.keksuccino.persephone.media.video.vp9.entropy.Probabilities;
import de.keksuccino.persephone.media.video.vp9.entropy.SymbolCounts;
import de.keksuccino.persephone.media.video.vp9.entropy.SymbolTrees;
import de.keksuccino.persephone.media.video.vp9.frame.DecodingFrame;
import de.keksuccino.persephone.media.video.vpx.BoolDecoder;
import org.jetbrains.annotations.NotNull;

/**
 * Reads the prediction modes of intra blocks (sections 6.4.6 and 6.4.15 of the specification).
 */
final class IntraModeParser {

    /** size_group_lookup: the context of the mode by block size. */
    private static final byte[] SIZE_GROUPS = {0, 0, 0, 1, 1, 1, 2, 2, 2, 3, 3, 3, 3};
    /** Repeats a mode for all 4 parts of a block. */
    private static final int ALL_PARTS = 0x1111;

    private final BoolDecoder decoder;
    private final Block block;
    private final BlockContexts contexts;
    private final int[] counts;
    private byte[] probabilities;

    IntraModeParser(@NotNull BoolDecoder decoder, @NotNull Block block, @NotNull BlockContexts contexts, @NotNull SymbolCounts counts) {
        this.decoder = decoder;
        this.block = block;
        this.contexts = contexts;
        this.counts = counts.values;
    }

    void startTile(@NotNull DecodingFrame frame) {
        this.probabilities = frame.probabilities.values;
    }

    /**
     * Reads the modes of a block in an intra frame, where the modes of the neighbors are the contexts.
     */
    void readIntraFrame() {
        Block block = this.block;
        byte[] above = this.contexts.aboveModes;
        byte[] left = this.contexts.leftModes;
        int column = block.miCol * 2;
        int row = (block.miRow & 7) * 2;
        if (block.isSmall()) {
            int width = Vp9Tables.BLOCK_WIDTH_4[block.size];
            int height = Vp9Tables.BLOCK_HEIGHT_4[block.size];
            block.intraModes = 0;
            for (int y = 0; y < 2; y += height) {
                for (int x = 0; x < 2; x += width) {
                    int mode = this.readFrameMode(above[column + x], left[row + y]);
                    block.intraModes |= expandMode(mode, width, height) << (((y * 2) + x) * 4);
                    above[column + x] = (byte) mode;
                    above[column + x + width - 1] = (byte) mode;
                    left[row + y] = (byte) mode;
                    left[row + y + height - 1] = (byte) mode;
                }
            }
        } else {
            block.intraModes = this.readFrameMode(above[column], left[row]) * ALL_PARTS;
        }
        block.uvMode = this.decoder.tree(SymbolTrees.INTRA_MODE, IntraFrameProbabilities.UV_MODE, (block.intraModes >> 12) * 9);
    }

    /** Reads a luma mode in an intra frame (default_intra_mode). */
    private int readFrameMode(int above, int left) {
        return this.decoder.tree(SymbolTrees.INTRA_MODE, IntraFrameProbabilities.Y_MODE, ((above * 10) + left) * 9);
    }

    /**
     * Copies the mode of a part of a small block to the parts that belong together with it.
     */
    private static int expandMode(int mode, int width, int height) {
        int modes = mode;
        if (width == 2) modes |= modes << 4;
        if (height == 2) modes |= modes << 8;
        return modes;
    }

    /**
     * Reads the modes of an intra block in a frame that isn't intra (intra_block_mode_info).
     */
    void readInterFrame() {
        Block block = this.block;
        if (block.isSmall()) {
            int width = Vp9Tables.BLOCK_WIDTH_4[block.size];
            int height = Vp9Tables.BLOCK_HEIGHT_4[block.size];
            block.intraModes = 0;
            for (int y = 0; y < 2; y += height) {
                for (int x = 0; x < 2; x += width) {
                    block.intraModes |= expandMode(this.readMode(Probabilities.Y_MODE, SymbolCounts.Y_MODE, 0), width, height) << (((y * 2) + x) * 4);
                }
            }
        } else {
            block.intraModes = this.readMode(Probabilities.Y_MODE, SymbolCounts.Y_MODE, SIZE_GROUPS[block.size]) * ALL_PARTS;
        }
        block.uvMode = this.readMode(Probabilities.UV_MODE, SymbolCounts.UV_MODE, block.intraModes >> 12);
    }

    private int readMode(int probabilities, int counts, int context) {
        int mode = this.decoder.tree(SymbolTrees.INTRA_MODE, this.probabilities, probabilities + (context * 9));
        this.counts[counts + (context * 10) + mode]++;
        return mode;
    }

}
