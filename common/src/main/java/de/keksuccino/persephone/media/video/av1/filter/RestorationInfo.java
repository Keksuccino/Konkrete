package de.keksuccino.persephone.media.video.av1.filter;

import de.keksuccino.persephone.media.video.av1.Av1Constants;
import de.keksuccino.persephone.media.video.av1.frame.DecodingFrame;
import de.keksuccino.persephone.media.video.av1.header.FrameHeader;
import org.jetbrains.annotations.NotNull;
import java.util.Arrays;

/**
 * The filters that {@link LoopRestoration} uses, and their parameters. The parser fills it.<br><br>
 *
 * Every plane is split into square units of 64, 128 or 256 pixels, for the chroma planes of 4:2:0 video also 32. Each unit has its own filter. The last unit of a row or column can be up to one
 * and a half times as large. Units that never get set stay unfiltered.<br><br>
 *
 * Every unit is a single {@code long}, so tiles that get parsed at the same time never write to the same array element: the lowest 8 bits are its type (one of the
 * RESTORE constants), and each of the next bytes is one signed parameter, in the order of the set methods.
 */
public final class RestorationInfo {

    private final long[][] units = {new long[0], new long[0], new long[0]};
    private final int[] unitRows = new int[3];
    private final int[] unitColumns = new int[3];

    public void prepare(@NotNull DecodingFrame frame) {
        FrameHeader header = frame.header;
        for (int plane = 0; plane < 3; plane++) {
            this.unitRows[plane] = 0;
            this.unitColumns[plane] = 0;
            if ((plane >= frame.sequence.numPlanes) || (header.frameRestorationType[plane] == Av1Constants.RESTORE_NONE)) continue;
            int unitSize = header.loopRestorationSize[plane];
            int rows = countUnits(unitSize, frame.picture.format.planeHeight(plane, header.frameHeight));
            int columns = countUnits(unitSize, frame.picture.format.planeWidth(plane, header.upscaledWidth));
            this.unitRows[plane] = rows;
            this.unitColumns[plane] = columns;
            if (this.units[plane].length < (rows * columns)) {
                this.units[plane] = new long[rows * columns];
            } else {
                Arrays.fill(this.units[plane], 0, rows * columns, Av1Constants.RESTORE_NONE);
            }
        }
    }

    /** Number of units for the width or height of a plane (count_units_in_frame of section 5.11.57). If less than half a unit is left at the end, it belongs to the last one. */
    private static int countUnits(int unitSize, int frameSize) {
        return Math.max((frameSize + (unitSize >> 1)) / unitSize, 1);
    }

    /** Number of rows of units in a plane (unitRows), 0 if the plane has no loop restoration. */
    public int unitRows(int plane) {
        return this.unitRows[plane];
    }

    /** Number of columns of units in a plane (unitCols), 0 if the plane has no loop restoration. */
    public int unitColumns(int plane) {
        return this.unitColumns[plane];
    }

    public void setNone(int plane, int unitRow, int unitColumn) {
        this.set(plane, unitRow, unitColumn, Av1Constants.RESTORE_NONE);
    }

    /**
     * Lets a unit use the Wiener filter, see {@link RestorationKernels#wiener}. It's symmetric, so 3 of the 7 coefficients are enough for each direction. The one in the center gets calculated, because
     * the sum always has to be 128. The specification calls them LrWiener[ plane ][ unitRow ][ unitCol ][ pass ][ i ], where pass 0 is vertical and pass 1 is horizontal.
     *
     * @param v0 The outermost coefficient of the vertical filter. Has to be 0 for chroma.
     * @param v1 The one after it, towards the center.
     * @param v2 The one next to the center.
     * @param h0 The same as {@code v0} for the horizontal filter.
     * @param h1 The same as {@code v1} for the horizontal filter.
     * @param h2 The same as {@code v2} for the horizontal filter.
     */
    public void setWiener(int plane, int unitRow, int unitColumn, int v0, int v1, int v2, int h0, int h1, int h2) {
        this.set(plane, unitRow, unitColumn, Av1Constants.RESTORE_WIENER | pack(v0, 0) | pack(v1, 1) | pack(v2, 2) | pack(h0, 3) | pack(h1, 4) | pack(h2, 5));
    }

    /**
     * Lets a unit use the self-guided filter, see {@link RestorationKernels#selfGuided}.
     *
     * @param set Number of a fixed set of parameters from the specification, 0 to 15 (LrSgrSet).
     * @param xqd0 Weight of the 5x5 filter in 1/128 (LrSgrXqd[ 0 ]).
     * @param xqd1 Weight of the unfiltered pixel in 1/128 (LrSgrXqd[ 1 ]). The 3x3 filter gets the rest.
     */
    public void setSelfGuided(int plane, int unitRow, int unitColumn, int set, int xqd0, int xqd1) {
        this.set(plane, unitRow, unitColumn, Av1Constants.RESTORE_SGRPROJ | pack(set, 0) | pack(xqd0, 1) | pack(xqd1, 2));
    }

    private void set(int plane, int unitRow, int unitColumn, long unit) {
        this.units[plane][(unitRow * this.unitColumns[plane]) + unitColumn] = unit;
    }

    private static long pack(int parameter, int index) {
        return (parameter & 255L) << (8 + (8 * index));
    }

    /** Returns a unit in its packed form, for {@link #type(long)} and {@link #parameter(long, int)}. */
    long get(int plane, int unitRow, int unitColumn) {
        return this.units[plane][(unitRow * this.unitColumns[plane]) + unitColumn];
    }

    static int type(long unit) {
        return (int) unit & 255;
    }

    /** Returns a parameter of a packed unit. The index is its number in the set method: 0 is {@code v0} or {@code set}, and so on. */
    static int parameter(long unit, int index) {
        return (byte) (unit >>> (8 + (8 * index)));
    }

}
