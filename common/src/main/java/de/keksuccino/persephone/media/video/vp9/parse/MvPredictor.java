package de.keksuccino.persephone.media.video.vp9.parse;

import de.keksuccino.persephone.media.video.vp9.frame.DecodingFrame;
import org.jetbrains.annotations.NotNull;

/**
 * The motion vector prediction processes (section 6.4.22 and 6.4.23 of the specification): finds up to two different motion vectors for a block, from the blocks around it and from the last frame.
 */
final class MvPredictor {

    /**
     * mv_ref_blocks: the positions of 8 neighbors per block size, as row and column in units of 8 pixels, relative to the block. The first one is always directly above or on the left, and the
     * second one is on the other side.
     */
    private static final byte[] CANDIDATES = {
            -1, 0, 0, -1, -1, -1, -2, 0, 0, -2, -2, -1, -1, -2, -2, -2,
            -1, 0, 0, -1, -1, -1, -2, 0, 0, -2, -2, -1, -1, -2, -2, -2,
            -1, 0, 0, -1, -1, -1, -2, 0, 0, -2, -2, -1, -1, -2, -2, -2,
            -1, 0, 0, -1, -1, -1, -2, 0, 0, -2, -2, -1, -1, -2, -2, -2,
            0, -1, -1, 0, 1, -1, -1, -1, 0, -2, -2, 0, -2, -1, -1, -2,
            -1, 0, 0, -1, -1, 1, -1, -1, -2, 0, 0, -2, -1, -2, -2, -1,
            -1, 0, 0, -1, -1, 1, 1, -1, -1, -1, -3, 0, 0, -3, -3, -3,
            0, -1, -1, 0, 2, -1, -1, -1, -1, 1, 0, -3, -3, 0, -3, -3,
            -1, 0, 0, -1, -1, 2, -1, -1, 1, -1, -3, 0, 0, -3, -3, -3,
            -1, 1, 1, -1, -1, 2, 2, -1, -1, -1, -3, 0, 0, -3, -3, -3,
            0, -1, -1, 0, 4, -1, -1, 2, -1, -1, 0, -3, -3, 0, 2, -1,
            -1, 0, 0, -1, -1, 4, 2, -1, -1, -1, -3, 0, 0, -3, -1, 2,
            -1, 3, 3, -1, -1, 4, 4, -1, -1, -1, -1, 0, 0, -1, -1, 6
    };
    private static final int CANDIDATE_COUNT = 8;
    /** counter_to_context, with the sum of the counters of both nearest neighbors as index. */
    private static final byte[] COUNTER_TO_CONTEXT = {2, 3, 4, 1, 3, 0, 0, 0, 0, 5, 5, 0, 5, 0, 0, 0, 0, 0, 6};
    /** How far predicted motion vectors can point over the edges of the frame, MV_BORDER in units of 1/8 pixels. */
    private static final int MV_BORDER = 16 << 3;
    /** Value of the parameter {@code part} for the whole block. */
    static final int WHOLE_BLOCK = -1;

    private final BlockContexts contexts;

    private MotionVectorMap map;
    /** NULL if the frame doesn't use the last one. */
    private MotionVectorMap previousMap;
    private boolean[] signBias;
    private int miRows;
    private int miCols;
    private int miColStart;
    private int miColEnd;

    /** The results of {@link #find}: the most likely motion vector, and the second most likely one (RefListMv[ 0 ] and RefListMv[ 1 ]). */
    int nearestMv;
    int nearMv;
    /** How many motion vectors the current search found. */
    private int count;

    MvPredictor(@NotNull BlockContexts contexts) {
        this.contexts = contexts;
    }

    void startTile(@NotNull DecodingFrame frame, int miColStart, int miColEnd) {
        this.map = frame.motionVectors;
        this.previousMap = frame.previousMotionVectors;
        this.signBias = frame.header.refFrameSignBias;
        this.miRows = frame.header.miRows;
        this.miCols = frame.header.miCols;
        this.miColStart = miColStart;
        this.miColEnd = miColEnd;
    }

    void clearFrame() {
        this.map = null;
        this.previousMap = null;
    }

    /**
     * The context of inter_mode (ModeContext). It depends on the modes of the two nearest neighbors.
     */
    int modeContext(@NotNull Block block) {
        int sum = 0;
        for (int i = block.size * CANDIDATE_COUNT * 2, end = i + 4; i < end; i += 2) {
            // Positions outside of the tile have no counter
            int row = CANDIDATES[i];
            sum += (row < 0) ? this.contexts.aboveModeCounter(block.miCol + CANDIDATES[i + 1]) : this.contexts.leftModeCounter(block.miRow + row);
        }
        return COUNTER_TO_CONTEXT[sum];
    }

    /**
     * Finds the two most likely motion vectors of a block, and stores them in {@link #nearestMv} and {@link #nearMv} (find_mv_refs). It looks at 8 blocks around the block, and at the same position in
     * the last frame. First it only takes motion vectors for the same reference frame, and if that isn't enough, also the ones for others.<br><br>
     *
     * {@link #nearestMv} is the first motion vector that it finds, and {@link #nearMv} is the first one after it that is different. If there is none, they are 0. Both get {@link #clamp limited} at
     * the end, so they can still be the same.
     *
     * @param refFrame The reference frame that the motion vectors are for, LAST_FRAME to ALTREF_FRAME.
     * @param part Number of the part of a block smaller than 8x8, or {@link #WHOLE_BLOCK}.
     * @param nearestOnly If only {@link #nearestMv} matters. That's a lot faster, but {@link #nearMv} is wrong then.
     */
    void find(@NotNull Block block, int refFrame, int part, boolean nearestOnly) {
        this.nearestMv = 0;
        this.nearMv = 0;
        this.count = 0;
        int needed = nearestOnly ? 1 : 2;
        if (!this.findSameReference(block, refFrame, part, needed)) this.findOtherReference(block, refFrame, needed);
        this.nearestMv = this.clamp(block, this.nearestMv);
        this.nearMv = this.clamp(block, this.nearMv);
    }

    /**
     * Looks for motion vectors of the same reference frame.
     *
     * @return True if there are enough of them.
     */
    private boolean findSameReference(Block block, int refFrame, int part, int needed) {
        long[] mvs = this.map.mvs;
        byte[] refs = this.map.refs;
        int first = block.size * CANDIDATE_COUNT * 2;
        for (int i = first; i < (first + (CANDIDATE_COUNT * 2)); i += 2) {
            int row = block.miRow + CANDIDATES[i];
            int column = block.miCol + CANDIDATES[i + 1];
            if (!this.isInside(row, column)) continue;
            int index = (row * this.miCols) + column;
            int candidateRefs = refs[index];
            boolean second = (candidateRefs >> 2) == refFrame;
            if (!second && ((candidateRefs & 3) != refFrame)) continue;
            long candidate = mvs[index];
            // Only the two nearest neighbors can have other motion vectors for the parts of a block
            if ((part >= 0) && (i < (first + 4))) candidate = this.partOf(block, i > first, part, candidate);
            if (this.add((int) (second ? (candidate >> 32) : candidate)) == needed) return true;
        }
        if (this.previousMap == null) return false;
        int index = (block.miRow * this.miCols) + block.miCol;
        int previousRefs = this.previousMap.refs[index];
        if ((previousRefs & 3) == refFrame) return this.add((int) this.previousMap.mvs[index]) == needed;
        if ((previousRefs >> 2) == refFrame) return this.add((int) (this.previousMap.mvs[index] >> 32)) == needed;
        return false;
    }

    /**
     * The motion vectors of the 4x4 block that is right next to a part of the current block, for neighbors that are smaller than 8x8 too. The motion vector map only has the ones of their last part.
     *
     * @param left If the neighbor is on the left, otherwise it's above.
     * @param candidate The motion vectors of the last part.
     */
    private long partOf(Block block, boolean left, int part, long candidate) {
        if (left) return (((part & 2) == 0) && this.contexts.hasLeftPart(block.miRow)) ? this.contexts.leftPart(block.miRow) : candidate;
        return (((part & 1) == 0) && this.contexts.hasAbovePart(block.miCol)) ? this.contexts.abovePart(block.miCol) : candidate;
    }

    /**
     * Looks for motion vectors of other reference frames.
     */
    private void findOtherReference(Block block, int refFrame, int needed) {
        int first = block.size * CANDIDATE_COUNT * 2;
        for (int i = first; i < (first + (CANDIDATE_COUNT * 2)); i += 2) {
            int row = block.miRow + CANDIDATES[i];
            int column = block.miCol + CANDIDATES[i + 1];
            if (this.isInside(row, column) && this.addOther(this.map, (row * this.miCols) + column, refFrame, needed)) return;
        }
        if (this.previousMap != null) this.addOther(this.previousMap, (block.miRow * this.miCols) + block.miCol, refFrame, needed);
    }

    /**
     * Adds the motion vectors of a block that belong to other reference frames (if_diff_ref_frame_add_mv).
     *
     * @return True if there are enough motion vectors.
     */
    private boolean addOther(MotionVectorMap map, int index, int refFrame, int needed) {
        int refs = map.refs[index];
        int ref0 = refs & 3;
        if (ref0 == 0) return false;
        long mvs = map.mvs[index];
        int mv0 = (int) mvs;
        if ((ref0 != refFrame) && (this.add(this.scale(mv0, ref0, refFrame)) == needed)) return true;
        int ref1 = refs >> 2;
        int mv1 = (int) (mvs >> 32);
        // The comparison happens before the sign gets changed
        return (ref1 != 0) && (ref1 != refFrame) && (mv1 != mv0) && (this.add(this.scale(mv1, ref1, refFrame)) == needed);
    }

    /**
     * Makes a motion vector of one reference frame usable for another one (scale_mv): it gets turned around if both are in different directions.
     */
    private int scale(int mv, int from, int to) {
        return (this.signBias[from] == this.signBias[to]) ? mv : BlockCommands.packMv(-BlockCommands.mvRow(mv), -BlockCommands.mvColumn(mv));
    }

    /**
     * Adds a motion vector to the results if it's a new one (add_mv_ref_list).
     *
     * @return The number of different motion vectors so far.
     */
    private int add(int mv) {
        if (this.count == 0) {
            this.nearestMv = mv;
            this.count = 1;
        } else if (mv != this.nearestMv) {
            this.nearMv = mv;
            this.count = 2;
        }
        return this.count;
    }

    /**
     * If a position belongs to the tile column, so there can be a block (is_inside). Only the edges of tile columns count, tile rows depend on each other.
     */
    private boolean isInside(int row, int column) {
        return (row >= 0) && (row < this.miRows) && (column >= this.miColStart) && (column < this.miColEnd);
    }

    /**
     * Limits a motion vector, so the block that it points to is at most 16 pixels outside of the frame (clamp_mv_ref). If the block itself is further outside than that, even a motion vector of 0 gets
     * changed.
     */
    private int clamp(Block block, int mv) {
        int top = -(block.miRow << 6) - MV_BORDER;
        int bottom = ((this.miRows - block.height8 - block.miRow) << 6) + MV_BORDER;
        int left = -(block.miCol << 6) - MV_BORDER;
        int right = ((this.miCols - block.width8 - block.miCol) << 6) + MV_BORDER;
        int row = Math.max(top, Math.min(bottom, BlockCommands.mvRow(mv)));
        int column = Math.max(left, Math.min(right, BlockCommands.mvColumn(mv)));
        return BlockCommands.packMv(row, column);
    }

}
