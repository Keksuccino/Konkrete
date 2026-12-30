package de.keksuccino.persephone.media.video.vp9.parse;

import de.keksuccino.persephone.media.video.decoder.job.RowCommands;
import de.keksuccino.persephone.media.video.vp9.Vp9Constants;
import de.keksuccino.persephone.media.video.vp9.frame.DecodingFrame;
import org.jetbrains.annotations.NotNull;

/**
 * Calculates how many rows of the reference frames have to be finished before a superblock can get reconstructed ({@link RowCommands#requiredRows}). The results are never too small, but they can be a
 * few rows larger than needed. For reference frames with another size than the frame, it's always the whole reference frame.
 */
final class ReferenceRows {

    /** Rows below a block that the 8-tap filters read. It's 4 rows in every plane, and a chroma row can be as high as 2 luma rows. */
    private static final int FILTER_ROWS = 8;

    /** The limits for the number of rows, with the reference frame as index. */
    private final int[] minRows = new int[4];
    private final int[] maxRows = new int[4];
    private int[] requiredRows;
    private int offset;

    void startTile(@NotNull DecodingFrame frame) {
        for (int ref = Vp9Constants.LAST_FRAME; ref <= Vp9Constants.ALTREF_FRAME; ref++) {
            // Without a reconstruction, nothing has to be there
            this.maxRows[ref] = frame.parseOnly ? 0 : frame.references[ref].height;
            // Rows above the frame are copies of the first one, which can be part of the first two luma rows for chroma. Finding the position in a scaled frame isn't worth it, so it just has to be
            // complete
            this.minRows[ref] = frame.inter.isScaled(ref) ? this.maxRows[ref] : 2;
        }
    }

    /**
     * Sets the superblock that all calls of {@link #add} after this belong to.
     */
    void startSuperblock(@NotNull RowCommands output, int superblock) {
        this.requiredRows = output.requiredRows;
        this.offset = superblock * RowCommands.REFERENCES;
    }

    /**
     * Adds the rows for the prediction of all planes.
     *
     * @param endRow The luma row after the last predicted one.
     * @param isPart If the motion vector is only for a part of a block. The chroma planes can use the average of several parts then. The average never points further down than the part that points
     * down the most, so adding every part is enough. But it can point between two pixels even if no part does, so this always adds the rows for the filter.
     */
    void add(int refFrame, int endRow, int mv, boolean isPart) {
        int mvRow = BlockCommands.mvRow(mv);
        // Whole pixels in both luma and chroma don't need a filter. Without vertical subsampling, that's true for more motion vectors than this finds
        int rows = endRow + (mvRow >> 3) + ((isPart || ((mvRow & 15) != 0)) ? FILTER_ROWS : 0);
        rows = Math.min(Math.max(rows, this.minRows[refFrame]), this.maxRows[refFrame]);
        int index = this.offset + refFrame;
        if (this.requiredRows[index] < rows) this.requiredRows[index] = rows;
    }

}
