package de.keksuccino.persephone.media.video.av1.filter;

import de.keksuccino.persephone.media.video.av1.Av1Constants;
import de.keksuccino.persephone.media.video.av1.frame.Av1Frame;
import de.keksuccino.persephone.media.video.av1.frame.DecodingFrame;
import de.keksuccino.persephone.media.video.av1.header.FrameHeader;
import org.jetbrains.annotations.NotNull;

/**
 * Loop restoration (section 7.17 of the specification), the last loop filter. It brings the pixels closer to the original video. The encoder knows the original, so it
 * can find out which filter helps the most and write its parameters into the video. One object per thread, because it has scratch memory.<br><br>
 *
 * Every plane is split into square areas, the units. Each of them has its own choice in {@link RestorationInfo}: the Wiener filter, the self-guided filter or nothing. This class goes through the units of a
 * stripe and calls the right one of the {@link RestorationKernels}.<br><br>
 *
 * The object is only for frames with one bit depth.
 */
public final class LoopRestoration {

    private final RestorationRows rows;
    private final RestorationKernels kernels;

    /**
     * @param bitDepth Bits per pixel of all frames that the object gets used for.
     */
    public LoopRestoration(int bitDepth) {
        this.rows = new RestorationRows((bitDepth == 8) ? 0 : 1);
        this.kernels = (bitDepth == 8) ? new ByteRestorationKernels() : new ShortRestorationKernels(bitDepth);
    }

    /**
     * Filters one stripe in place, after CDEF and super resolution of the stripe are done.
     */
    public void filterStripe(@NotNull DecodingFrame frame, int stripe) {
        FrameHeader header = frame.header;
        for (int plane = 0; plane < frame.sequence.numPlanes; plane++) {
            if (header.frameRestorationType[plane] != Av1Constants.RESTORE_NONE) this.filterPlane(frame, plane, stripe);
        }
    }

    private void filterPlane(@NotNull DecodingFrame frame, int plane, int stripe) {
        FrameHeader header = frame.header;
        RestorationInfo info = frame.restoration;
        int shiftY = frame.picture.format.shiftY(plane);
        int planeWidth = frame.picture.format.planeWidth(plane, header.upscaledWidth);
        int planeHeight = frame.picture.format.planeHeight(plane, header.frameHeight);
        int startY = Math.max(0, ((64 * stripe) - 8) >> shiftY);
        int endY = Math.min(planeHeight, ((64 * stripe) + 56) >> shiftY);

        int unitSize = header.loopRestorationSize[plane];
        int unitColumns = info.unitColumns(plane);
        // Units are shifted up by 8 luma rows like the stripes, so all rows of a stripe belong to the same row of units
        int unitRow = Math.min(info.unitRows(plane) - 1, ((64 * stripe) >> shiftY) / unitSize);
        if (!hasFilteredUnit(info, plane, unitRow, unitColumns)) return;

        int stride = frame.picture.strides[plane];
        StripeBoundaries boundaries = frame.boundaries;
        int above0 = -1;
        int above1 = -1;
        if (startY > 0) {
            above0 = boundaries.restorationRowAbove(plane, stripe, 0);
            above1 = boundaries.restorationRowAbove(plane, stripe, 1);
        }
        int below0 = -1;
        int below1 = -1;
        if (endY < planeHeight) {
            below0 = boundaries.restorationRowBelow(plane, stripe, 0);
            below1 = ((endY + 1) < planeHeight) ? boundaries.restorationRowBelow(plane, stripe, 1) : below0;
        }
        this.rows.startStripe(frame.picture.planes[plane], Av1Frame.ORIGIN + (startY * stride), stride, endY - startY, boundaries.restorationRows(plane), above0, above1, below0, below1);
        for (int unitColumn = 0; unitColumn < unitColumns; unitColumn++) {
            boolean last = unitColumn == (unitColumns - 1);
            this.rows.nextUnit(last ? (planeWidth - (unitColumn * unitSize)) : unitSize, last);
            this.rows.finishUnit(this.filterUnit(info.get(plane, unitRow, unitColumn)));
        }
        // A thread without work shouldn't keep the memory of the picture alive
        this.rows.picture = null;
    }

    private static boolean hasFilteredUnit(@NotNull RestorationInfo info, int plane, int unitRow, int unitColumns) {
        for (int unitColumn = 0; unitColumn < unitColumns; unitColumn++) {
            if (RestorationInfo.type(info.get(plane, unitRow, unitColumn)) != Av1Constants.RESTORE_NONE) return true;
        }
        return false;
    }

    private boolean filterUnit(long unit) {
        int type = RestorationInfo.type(unit);
        if (type == Av1Constants.RESTORE_NONE) return false;
        this.rows.keepRightPixels();
        if (type == Av1Constants.RESTORE_WIENER) {
            this.kernels.wiener(this.rows, unit);
        } else {
            this.kernels.selfGuided(this.rows, RestorationInfo.parameter(unit, 0), RestorationInfo.parameter(unit, 1), RestorationInfo.parameter(unit, 2));
        }
        return true;
    }

}
