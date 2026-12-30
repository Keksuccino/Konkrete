package de.keksuccino.persephone.media.video.av1.recon;

import de.keksuccino.persephone.media.video.av1.frame.Av1Frame;
import de.keksuccino.persephone.media.video.av1.parse.BlockCommands;
import de.keksuccino.persephone.media.video.decoder.pixel.ReferenceWindow;

/**
 * Predicts a block of one plane from one reference frame (steps 7 to 13 of section 7.11.3.1 of the specification). It finds the pixels in the reference frame and picks the
 * right kind of prediction, and the {@link InterKernels} calculate it. One object per thread, because it has scratch memory.<br><br>
 *
 * The methods have a lot of parameters, because they run for every block. These are always the same:
 * <ul>
 *     <li>{@code x} and {@code y}: position of the block in the plane.</li>
 *     <li>{@code width} and {@code height}: size of the whole block, it decides about the filters.</li>
 *     <li>{@code visibleWidth} and {@code visibleHeight}: size of the part that gets predicted. The output always has at least 8 bytes per row, so there has to be that much
 *     space for narrower blocks too.</li>
 *     <li>{@code target}, {@code offset} and {@code targetStride}: where finished pixels go. If the target is NULL, {@code predictions} gets the more precise values for the {@link InterKernels}
 *     instead. If both are there, {@code target} gets the average with the predictions that are already in the array. That's not possible for warped blocks and scaled reference frames.</li>
 * </ul>
 */
final class BlockPredictor {

    private final InterKernels kernels;
    private final int pixelShift;
    private final ReferenceWindow window;

    /**
     * @param pixelShift See {@link ReconstructionContext#pixelShift}.
     */
    BlockPredictor(InterKernels kernels, int pixelShift) {
        this.kernels = kernels;
        this.pixelShift = pixelShift;
        this.window = new ReferenceWindow(pixelShift);
    }

    /**
     * See {@link ReconstructionContext#clearFrame()}.
     */
    void clearFrame() {
        this.window.pixels = null;
    }

    /**
     * Predicts a block, or a part of it. The class explains the parameters that all methods have.
     *
     * @param reference The reference frame, or 0 (INTRA_FRAME) for the current frame.
     * @param mv Motion vector in the format of {@link BlockCommands#packMv}.
     * @param filterX The horizontal filter of the block: EIGHTTAP, EIGHTTAP_SMOOTH, EIGHTTAP_SHARP or BILINEAR. <b>Not the result of {@link SubpelFilters#select}</b>, because this
     *                method already calls it.
     * @param filterY The same for the vertical filter.
     * @param warp The motion model for a warped block, otherwise NULL. It replaces the motion vector and both filters, so these don't matter then.
     */
    void predict(InterFrameInfo info, int reference, int plane, int x, int y, int width, int height, int visibleWidth, int visibleHeight, int mv, int filterX, int filterY, WarpModel warp, byte[] target, int offset, int targetStride, long[] predictions) {
        if ((warp != null) || !info.unscaled[reference]) {
            this.predictTransformed(info, reference, plane, x, y, width, height, visibleWidth, visibleHeight, mv, filterX, filterY, warp, target, offset, targetStride, predictions);
            return;
        }
        int shiftX = (plane == 0) ? 0 : info.chromaShiftX;
        int shiftY = (plane == 0) ? 0 : info.chromaShiftY;
        Av1Frame source = info.pictures[reference];
        // The position in units of 1/16 pixels of the plane. Without scaling, that's all the motion vector scaling process (section 7.11.3.3) does.
        int positionX = (x << 4) + ((2 * BlockCommands.mvColumn(mv)) >> shiftX);
        int positionY = (y << 4) + ((2 * BlockCommands.mvRow(mv)) >> shiftY);
        int fractionX = positionX & 15;
        int fractionY = positionY & 15;
        int beforeX = (fractionX == 0) ? 0 : 3;
        int beforeY = (fractionY == 0) ? 0 : 3;
        int sourceWidth = visibleWidth + ((fractionX == 0) ? 0 : 7);
        int sourceHeight = visibleHeight + ((fractionY == 0) ? 0 : 7);
        ReferenceWindow window = this.window;
        int area = (reference * 2) + ((plane == 0) ? 0 : 1);
        window.select(source.planes[plane], Av1Frame.ORIGIN, source.strides[plane], info.lastX[area], info.lastY[area], (positionX >> 4) - beforeX, (positionY >> 4) - beforeY, sourceWidth, sourceHeight);
        this.kernels.subpel(window.pixels, window.offset + (beforeY * window.stride) + (beforeX << this.pixelShift), window.stride, SubpelFilters.select(filterX, width), fractionX, SubpelFilters.select(filterY, height), fractionY, visibleWidth, visibleHeight, target, offset, targetStride, predictions);
    }

    /**
     * Predicts warped blocks and blocks from reference frames with another size than the current frame.
     */
    private void predictTransformed(InterFrameInfo info, int reference, int plane, int x, int y, int width, int height, int visibleWidth, int visibleHeight, int mv, int filterX, int filterY, WarpModel warp, byte[] target, int offset, int targetStride, long[] predictions) {
        int shiftX = (plane == 0) ? 0 : info.chromaShiftX;
        int shiftY = (plane == 0) ? 0 : info.chromaShiftY;
        int area = (reference * 2) + ((plane == 0) ? 0 : 1);
        Av1Frame source = info.pictures[reference];
        byte[] pixels = source.planes[plane];
        int stride = source.strides[plane];
        int lastX = info.lastX[area];
        int lastY = info.lastY[area];
        ReferenceWindow window = this.window;
        if (warp != null) {
            this.predictWarped(warp, shiftX, shiftY, pixels, stride, lastX, lastY, x, y, visibleWidth, visibleHeight, target, offset, targetStride, predictions);
            return;
        }
        int startX = scale((x << 4) + ((2 * BlockCommands.mvColumn(mv)) >> shiftX), info.scaleX[reference]);
        int startY = scale((y << 4) + ((2 * BlockCommands.mvRow(mv)) >> shiftY), info.scaleY[reference]);
        // Round2Signed( scale, REF_SCALE_SHIFT - SCALE_SUBPEL_BITS )
        int stepX = (info.scaleX[reference] + 8) >> 4;
        int stepY = (info.scaleY[reference] + 8) >> 4;
        int fractionX = startX & 1023;
        int fractionY = startY & 1023;
        int sourceWidth = ((fractionX + (stepX * (visibleWidth - 1))) >> 10) + 8;
        int sourceHeight = ((fractionY + (stepY * (visibleHeight - 1))) >> 10) + 8;
        window.select(pixels, Av1Frame.ORIGIN, stride, lastX, lastY, (startX >> 10) - 3, (startY >> 10) - 3, sourceWidth, sourceHeight);
        this.kernels.scaled(window.pixels, window.offset + (3 * window.stride) + (3 << this.pixelShift), window.stride, SubpelFilters.select(filterX, width), fractionX, stepX, SubpelFilters.select(filterY, height), fractionY, stepY, visibleWidth, visibleHeight, target, offset, targetStride, predictions);
    }

    /**
     * Predicts a block with a motion model (section 7.11.3.5 of the specification). Every area of 8x8 pixels has its own place in the reference frame, and the model tells where the center of the area is.
     *
     * @param shiftX 1 if the plane has half the width of the luma plane, otherwise 0. The model is for positions in the luma plane.
     * @param shiftY The same for the height.
     */
    private void predictWarped(WarpModel model, int shiftX, int shiftY, byte[] plane, int stride, int lastX, int lastY, int x, int y, int width, int height, byte[] target, int offset, int targetStride, long[] predictions) {
        ReferenceWindow window = this.window;
        int[] params = model.params;
        for (int row = 0; row < height; row += 8) {
            int rows = Math.min(8, height - row);
            long centerY = (long) (y + row + 4) << shiftY;
            for (int column = 0; column < width; column += 8) {
                long centerX = (long) (x + column + 4) << shiftX;
                long positionX = ((params[2] * centerX) + (params[3] * centerY) + params[0]) >> shiftX;
                long positionY = ((params[4] * centerX) + (params[5] * centerY) + params[1]) >> shiftY;
                window.select(plane, Av1Frame.ORIGIN, stride, lastX, lastY, (int) (positionX >> 16) - 7, (int) (positionY >> 16) - 7, 15, rows + 7);
                // From the center to the first pixel. The horizontal filter also needs the 3 rows above the area.
                int fractionX = (int) (positionX & 0xFFFF) - (4 * model.alpha) - (7 * model.beta);
                int fractionY = (int) (positionY & 0xFFFF) - (4 * model.gamma) - (4 * model.delta);
                this.kernels.warped(model, window.pixels, window.offset, window.stride, fractionX, fractionY, rows, target, offset + (row * targetStride) + (column << this.pixelShift), targetStride, predictions, column, row, width, height);
            }
        }
    }

    /**
     * Turns a position in the current frame into the one in a reference frame with another size (startX and startY of the motion vector scaling process, section 7.11.3.3 of the
     * specification).
     *
     * @param position Position in the current frame, in units of 1/16 pixels.
     * @param scale Size of the reference frame, see {@link InterFrameInfo#scaleX}.
     * @return Position in the reference frame, in units of 1/1024 pixels.
     */
    private static int scale(int position, int scale) {
        long base = ((position + 8L) * scale) - (8L << 14);
        return (int) ((base >= 0L) ? ((base + 128L) >> 8) : -((128L - base) >> 8)) + 32;
    }

}
