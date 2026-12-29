package de.keksuccino.persephone.media.video.vp9.parse;

import de.keksuccino.persephone.media.video.vp9.Vp9Constants;

/**
 * The block that gets parsed, shared by all parsers of a tile. The names are the ones of the specification.
 */
final class Block {

    /** Position in the frame, in units of 8 luma pixels. */
    int miRow;
    int miCol;
    /** MiSize. */
    int size;
    /** Size in units of 8 luma pixels, at least 1. */
    int width8;
    int height8;
    /** The part of the block that is inside of the frame. */
    int visibleWidth8;
    int visibleHeight8;

    int segmentId;
    boolean skip;
    int txSize;
    int chromaTxSize;
    boolean isInter;

    // Intra blocks
    /** sub_modes[ 0 ] to sub_modes[ 3 ] with 4 bits each, the first one in the lowest bits. Blocks from 8x8 on have the same mode in all of them. */
    int intraModes;
    int uvMode;

    // Inter blocks
    /** ref_frame. The second one is 0 if there is none. */
    int refFrame0;
    int refFrame1;
    int interpFilter;
    /** y_mode. For blocks smaller than 8x8 the mode of the last part. */
    int interMode;
    /** BlockMvs: the motion vectors of the 4 parts at {@code part * 2 + number of the reference frame}. Blocks from 8x8 on only set the ones of part 3. */
    final int[] mvs = new int[8];

    boolean isSmall() {
        return this.size < Vp9Constants.BLOCK_8X8;
    }

    boolean isCompound() {
        return this.refFrame1 != 0;
    }

}
