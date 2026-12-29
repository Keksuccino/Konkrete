package de.keksuccino.persephone.media.video.av1.filter;

import de.keksuccino.persephone.media.video.av1.Av1Constants;
import de.keksuccino.persephone.media.video.av1.frame.DecodingFrame;
import de.keksuccino.persephone.media.video.av1.header.FrameHeader;
import org.jetbrains.annotations.NotNull;
import java.util.Arrays;

/**
 * Calculates the deblocking levels of blocks (section 7.14.4 of the specification). A level is a number from 0 to 63 that tells how strong {@link DeblockFilter} smooths
 * the edges of a block. With 0, an edge only gets smoothed if the block on its other side has a level. The level in the frame header is the start value. The segment, the
 * reference frame, the mode and the delta values of the block can change it. One object per tile parser.
 */
public final class DeblockLevels {

    private static final int UNKNOWN = -1;

    /** The levels of all combinations of segment (3 bits), reference frame (3 bits) and mode type (1 bit) for the current delta values, or UNKNOWN. */
    private final int[] table = new int[8 * 8 * 2];
    /** The delta values that {@link #table} belongs to. */
    private final int[] tableDeltaLf = new int[Av1Constants.FRAME_LF_COUNT];
    private FrameHeader header;
    private boolean enabled;
    private boolean hasDeltaLf;
    private int planes;

    public void startFrame(@NotNull DecodingFrame frame) {
        this.header = frame.header;
        this.enabled = DeblockInfo.isEnabled(frame.header);
        this.hasDeltaLf = this.enabled && frame.header.deltaLfPresent;
        this.planes = frame.sequence.numPlanes;
        Arrays.fill(this.tableDeltaLf, 0);
        Arrays.fill(this.table, this.enabled ? UNKNOWN : 0);
    }

    /**
     * Returns the four levels of a block as one int with 8 bits each: {@code vertical luma edges | horizontal luma edges << 8 | U << 16 | V << 24}. That's also the
     * format of the command stream, see {@link de.keksuccino.persephone.media.video.av1.parse.BlockCommands}.
     *
     * @param refFrame0 The first reference frame of the block, INTRA_FRAME for intra blocks.
     * @param mode The intra or inter mode of the block (YMode).
     * @param deltaLf What gets added to the four levels of the frame header at the position of the block (DeltaLF). Without delta_lf_multi, the first value is for all of
     *                them. Only used if the frame has delta_lf_present set.
     */
    public int get(int segmentId, int refFrame0, int mode, int[] deltaLf) {
        if (this.hasDeltaLf) this.updateDeltaLf(deltaLf);
        int modeType = ((mode >= Av1Constants.NEARESTMV) && (mode != Av1Constants.GLOBALMV) && (mode != Av1Constants.GLOBAL_GLOBALMV)) ? 1 : 0;
        int index = (segmentId << 4) | (refFrame0 << 1) | modeType;
        int levels = this.table[index];
        if (levels == UNKNOWN) {
            levels = this.calculate(segmentId, refFrame0, modeType);
            this.table[index] = levels;
        }
        return levels;
    }

    /** The delta values change once per superblock at most, so the table stays useful for all blocks of a superblock. */
    private void updateDeltaLf(int[] deltaLf) {
        int[] current = this.tableDeltaLf;
        if ((current[0] == deltaLf[0]) && (current[1] == deltaLf[1]) && (current[2] == deltaLf[2]) && (current[3] == deltaLf[3])) return;
        System.arraycopy(deltaLf, 0, current, 0, current.length);
        Arrays.fill(this.table, UNKNOWN);
    }

    private int calculate(int segmentId, int refFrame0, int modeType) {
        int levels = this.calculateLevel(0, segmentId, refFrame0, modeType) | (this.calculateLevel(1, segmentId, refFrame0, modeType) << 8);
        // A chroma plane with a frame level of 0 isn't filtered at all, no matter what the deltas say. That isn't the case for luma (section 7.14.1).
        for (int plane = 1; plane < this.planes; plane++) {
            if (this.header.loopFilterLevel[plane + 1] != 0) levels |= this.calculateLevel(plane + 1, segmentId, refFrame0, modeType) << (8 * (plane + 1));
        }
        return levels;
    }

    /**
     * Calculates one of the four levels (the adaptive filter strength selection process, section 7.14.5).
     *
     * @param i 0 for vertical luma edges, 1 for horizontal luma edges, 2 for U, 3 for V.
     */
    private int calculateLevel(int i, int segmentId, int refFrame0, int modeType) {
        FrameHeader header = this.header;
        int deltaLf = this.tableDeltaLf[header.deltaLfMulti ? i : 0];
        int level = clampLevel(deltaLf + header.loopFilterLevel[i]);
        int feature = Av1Constants.SEG_LVL_ALT_LF_Y_V + i;
        if (header.isSegFeatureActive(segmentId, feature)) level = clampLevel(level + header.featureData[segmentId][feature]);
        if (header.loopFilterDeltaEnabled) {
            int delta = header.loopFilterRefDeltas[refFrame0];
            if (refFrame0 != Av1Constants.INTRA_FRAME) delta += header.loopFilterModeDeltas[modeType];
            level = clampLevel(level + (delta << (level >> 5)));
        }
        return level;
    }

    private static int clampLevel(int level) {
        return Math.max(0, Math.min(Av1Constants.MAX_LOOP_FILTER, level));
    }

}
