package de.keksuccino.persephone.media.video.vp9.parse;

import de.keksuccino.persephone.media.video.vp9.Vp9Constants;

/**
 * The block that gets parsed, shared by all parsers of a tile. The names are the ones of the specification.<br><br>
 *
 * There is only one object, which gets reused for every block. Which fields are valid depends on {@link #isInter}: the ones for intra blocks if it's false, and the ones for inter blocks and
 * {@link #isCompound()} if it's true. The others still have the values of an older block.
 */
final class Block {

    /** Position in the frame, in units of 8 luma pixels. */
    int miRow;
    int miCol;
    /** MiSize: {@link Vp9Constants#BLOCK_4X4} to {@link Vp9Constants#BLOCK_64X64}. */
    int size;
    /** Size in units of 8 luma pixels, at least 1. */
    int width8;
    int height8;
    /** The part of the block that is inside of the frame. */
    int visibleWidth8;
    int visibleHeight8;

    /** 0 to 7, always 0 for frames without segmentation. */
    int segmentId;
    /** If the block has no coefficients. For inter blocks from 8x8 on, {@link TileParser} also sets it when all of their transform blocks turned out to be empty. */
    boolean skip;
    /** Transform size of luma, {@link Vp9Constants#TX_4X4} to {@link Vp9Constants#TX_32X32}. */
    int txSize;
    /** Transform size of both chroma planes, like {@link #txSize}. */
    int chromaTxSize;
    boolean isInter;

    // Intra blocks
    /** sub_modes[ 0 ] to sub_modes[ 3 ] with 4 bits each, the first one in the lowest bits. Blocks from 8x8 on have the same mode in all of them. */
    int intraModes;
    /** The mode of both chroma planes. */
    int uvMode;

    // Inter blocks
    /** ref_frame, {@link Vp9Constants#LAST_FRAME} to {@link Vp9Constants#ALTREF_FRAME}. The second one is 0 if there is none. */
    int refFrame0;
    int refFrame1;
    /** The filter for motion vectors that point between pixels, see {@link de.keksuccino.persephone.media.video.vpx.SubpelFilters}. */
    int interpFilter;
    /** y_mode, {@link Vp9Constants#NEARESTMV} to {@link Vp9Constants#NEWMV}. For blocks smaller than 8x8 the mode of the last part. */
    int interMode;
    /**
     * BlockMvs: the motion vectors in the format of {@link BlockCommands#packMv}, at {@code part * 2} for {@link #refFrame0} and {@code part * 2 + 1} for {@link #refFrame1}. The parts are top left,
     * top right, bottom left and bottom right. Blocks from 8x8 on only set the ones of part 3.
     */
    final int[] mvs = new int[8];

    /**
     * If the block is smaller than 8x8. It covers 8x8 pixels anyway then, as 2 or 4 parts with their own modes.
     */
    boolean isSmall() {
        return this.size < Vp9Constants.BLOCK_8X8;
    }

    /**
     * If an inter block uses two reference frames.
     */
    boolean isCompound() {
        return this.refFrame1 != 0;
    }

}
