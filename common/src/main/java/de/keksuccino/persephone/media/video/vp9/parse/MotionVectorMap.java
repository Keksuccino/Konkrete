package de.keksuccino.persephone.media.video.vp9.parse;

import de.keksuccino.persephone.media.video.vp9.frame.ParsedState;
import de.keksuccino.persephone.media.video.vp9.frame.StatePool;
import org.jetbrains.annotations.NotNull;

/**
 * The reference frames and motion vectors of a frame that isn't intra, with one entry per 8x8 luma pixels at {@code miRow * miCols + miCol}. The blocks of the same frame use them to predict
 * their own motion vectors, and the ones of the next frame too (PrevRefFrames and PrevMvs). Blocks smaller than 8x8 only have the ones of their last part.
 */
public final class MotionVectorMap extends ParsedState {

    /** The first motion vector in the lower half, the second one in the upper half, both like in {@link BlockCommands#packMv(int, int)}. Not set for intra blocks. */
    long @NotNull [] mvs = new long[0];
    /** ref_frame[ 0 ] | ref_frame[ 1 ] &lt;&lt; 2, with 0 for INTRA_FRAME and also if there is no second one. So it's 0 for intra blocks. */
    byte @NotNull [] refs = new byte[0];

    public MotionVectorMap(@NotNull StatePool<MotionVectorMap> pool) {
        super(pool);
    }

    /**
     * Makes room for a frame. The old content stays, because the parser writes every entry before it reads it.
     */
    public void prepare(int size) {
        if (this.refs.length >= size) return;
        this.mvs = new long[size];
        this.refs = new byte[size];
    }

    /**
     * Stores a block, except for the part of it that is outside of the frame.
     */
    void store(@NotNull Block block, int miCols) {
        int refs = block.isInter ? (block.refFrame0 | (block.refFrame1 << 2)) : 0;
        long mvs = ((long) block.mvs[7] << 32) | (block.mvs[6] & 0xFFFFFFFFL);
        for (int row = 0; row < block.visibleHeight8; row++) {
            int start = ((block.miRow + row) * miCols) + block.miCol;
            int end = start + block.visibleWidth8;
            for (int i = start; i < end; i++) {
                this.refs[i] = (byte) refs;
                this.mvs[i] = mvs;
            }
        }
    }

}
