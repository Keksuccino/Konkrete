package de.keksuccino.persephone.media.video.vp8.filter;

import de.keksuccino.persephone.media.video.decoder.frame.VideoFrame;
import de.keksuccino.persephone.media.video.decoder.pixel.DeblockColumns;
import de.keksuccino.persephone.media.video.decoder.pixel.DeblockLimits;
import de.keksuccino.persephone.media.video.decoder.pixel.DeblockRows;
import de.keksuccino.persephone.media.video.decoder.pixel.DeblockType;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The normal and the simple loop filter (section 15 of RFC 6386). One object per thread, because it has scratch memory.
 */
public final class MacroblockFilter {

    private static final int LEVELS = 64;
    /** The limits for the edges between macroblocks, for all levels of all sharpness values: {@link DeblockLimits#getIndex} plus {@link #KEY_FRAME} or {@link #SIMPLE}. */
    private static final DeblockLimits[] EDGE_LIMITS = new DeblockLimits[3 * 8 * LEVELS];
    /** The limits for the edges inside of macroblocks. */
    private static final DeblockLimits[] INNER_LIMITS = new DeblockLimits[3 * 8 * LEVELS];
    private static final int KEY_FRAME = 8 * LEVELS;
    private static final int SIMPLE = 2 * KEY_FRAME;

    static {
        for (int sharpness = 0; sharpness < 8; sharpness++) {
            for (int level = 1; level < LEVELS; level++) {
                int index = DeblockLimits.getIndex(sharpness, level);
                int limit = DeblockLimits.getLimit(sharpness, level);
                setLimits(index, level, limit, limit, (level < 15) ? 0 : ((level < 20) ? 1 : ((level < 40) ? 2 : 3)));
                setLimits(KEY_FRAME + index, level, limit, limit, (level < 15) ? 0 : ((level < 40) ? 1 : 2));
                // The simple filter only checks the step at the edge. It never changes p1 and q1, but always looks at them, like the normal one does for pixels with a high edge variance.
                setLimits(SIMPLE + index, level, limit, 255, -1);
            }
        }
    }

    private final DeblockColumns columns = new DeblockColumns();
    private final DeblockRows rows = new DeblockRows();
    private VideoFrame picture;
    private boolean simple;
    /** Index of the limits of level 0 for the current frame. */
    private int firstLimits;

    /**
     * @param interiorLimit interior_limit, which is also a part of the edge limits.
     * @param limit The limit of the differences between neighbor pixels.
     * @param varianceLimit hev_threshold.
     */
    private static void setLimits(int index, int level, int interiorLimit, int limit, int varianceLimit) {
        EDGE_LIMITS[index] = new DeblockLimits(limit, ((level + 2) * 2) + interiorLimit, varianceLimit);
        INNER_LIMITS[index] = new DeblockLimits(limit, (level * 2) + interiorLimit, varianceLimit);
    }

    /**
     * Has to get called before the first macroblock of every task.
     *
     * @param simple If the frame uses the simple filter, which only changes luma pixels.
     * @param sharpness sharpness_level of the frame header, 0 to 7.
     */
    public void startFrame(@NotNull VideoFrame picture, boolean keyFrame, boolean simple, int sharpness) {
        this.picture = picture;
        this.simple = simple;
        this.firstLimits = DeblockLimits.getIndex(sharpness, 0) + (simple ? SIMPLE : (keyFrame ? KEY_FRAME : 0));
    }

    /**
     * Forgets the frame, so a thread without work doesn't keep its memory alive.
     */
    public void clearFrame() {
        this.picture = null;
    }

    /**
     * Filters all edges of a macroblock: the left one, the vertical ones inside, the top one and the horizontal ones inside. Edges of the frame don't get filtered. The macroblocks before it have
     * to be filtered already: the one on the left and the ones above and above right.
     *
     * @param level Level of the filter, 1 to 63.
     * @param innerEdges If the edges inside of the macroblock get filtered too.
     */
    public void filter(int mbRow, int mbCol, int level, boolean innerEdges) {
        DeblockLimits edgeLimits = EDGE_LIMITS[this.firstLimits + level];
        DeblockLimits innerLimits = innerEdges ? INNER_LIMITS[this.firstLimits + level] : null;
        if (this.simple) {
            this.filterPlane(0, mbRow, mbCol, DeblockType.AV1_4, edgeLimits, DeblockType.AV1_4, innerLimits);
            return;
        }
        for (int plane = 0; plane < 3; plane++) {
            this.filterPlane(plane, mbRow, mbCol, DeblockType.VP8_MACROBLOCK, edgeLimits, DeblockType.NARROW, innerLimits);
        }
    }

    /**
     * Filters a 16x16 luma block or an 8x8 chroma block.
     *
     * @param innerLimits NULL if the inner edges don't get filtered.
     */
    private void filterPlane(int plane, int mbRow, int mbCol, DeblockType edgeType, DeblockLimits edgeLimits, DeblockType innerType, @Nullable DeblockLimits innerLimits) {
        byte[] pixels = this.picture.planes[plane];
        int stride = this.picture.strides[plane];
        // Number of pieces with 8 pixels per edge
        int pieces = (plane == 0) ? 2 : 1;
        int size = 8 * pieces;
        int position = VideoFrame.ORIGIN + (((mbRow * stride) + mbCol) * size);
        if (mbCol > 0) this.columns.filter(pixels, position, stride, pieces, edgeType, edgeLimits);
        if (innerLimits != null) {
            for (int i = 4; i < size; i += 4) {
                this.columns.filter(pixels, position + i, stride, pieces, innerType, innerLimits);
            }
        }
        if (mbRow > 0) this.rows.filter(pixels, position, stride, pieces, edgeType, edgeLimits);
        if (innerLimits != null) {
            for (int i = 4; i < size; i += 4) {
                this.rows.filter(pixels, position + (i * stride), stride, pieces, innerType, innerLimits);
            }
        }
    }

}
