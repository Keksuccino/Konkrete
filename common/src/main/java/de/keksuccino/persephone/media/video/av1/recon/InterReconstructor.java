package de.keksuccino.persephone.media.video.av1.recon;

import de.keksuccino.persephone.media.video.av1.Av1Constants;
import de.keksuccino.persephone.media.video.av1.Av1Tables;
import de.keksuccino.persephone.media.video.av1.frame.Av1Frame;
import de.keksuccino.persephone.media.video.av1.header.FrameHeader;
import de.keksuccino.persephone.media.video.av1.parse.BlockCommands;
import de.keksuccino.persephone.media.video.decoder.pixel.ReferenceWindow;

import static de.keksuccino.persephone.media.util.ByteAccess.INTS;
import static de.keksuccino.persephone.media.util.ByteAccess.SHORTS;

/**
 * Predicts inter blocks (section 7.11.3 of the specification). An inter block copies its pixels from a reference frame, and its motion vector tells from where. This class only
 * makes the prediction, {@link SuperblockReconstructor} adds the residual. The {@link InterKernels} do all calculations with pixels. One object per thread, because it has scratch memory.<br><br>
 *
 * There are some special kinds of inter blocks:
 * <ul>
 *     <li><b>Intra block copy:</b> copies the pixels from the current frame, where it's already decoded. That's for recordings of a screen, where things like text often
 *     repeat.</li>
 *     <li><b>Compound:</b> mixes the predictions from two reference frames, see {@link InterKernels}.</li>
 *     <li><b>Inter-intra:</b> mixes the prediction from a reference frame with an intra prediction, see {@link InterMasks}.</li>
 *     <li><b>Warped:</b> doesn't only move the pixels, but also rotates, scales or shears them, see {@link WarpModel}. The block has its own model (local warp), or uses the one
 *     of the frame for its reference frame (global motion).</li>
 *     <li><b>Overlapped (OBMC):</b> also predicts the top and the left side of the block with the motion vectors of the neighbor blocks there, and blends both. That hides the
 *     edges between the blocks.</li>
 * </ul>
 * Blocks can reach over the right and the bottom edge of the frame. Only the part inside of the frame gets predicted, rounded up to a multiple of 8 pixels in width.
 */
final class InterReconstructor {

    /** Distance between two rows in {@link #narrow}, in bytes. */
    private static final int NARROW_STRIDE = 8;
    private static final int[] INTER_INTRA_MODES = {Av1Constants.DC_PRED, Av1Constants.V_PRED, Av1Constants.H_PRED, Av1Constants.SMOOTH_PRED};

    private final InterKernels kernels;
    /** Turns pixels into bytes. */
    private final int pixelShift;
    /** Blocks that are narrower than this many pixels need {@link #narrow}. */
    private final int directWidth;
    private final BlockPredictor predictor;
    private final WarpModel localWarp = new WarpModel();
    /** Both predictions of a compound block, see {@link InterKernels}. */
    private final long[] firstPrediction;
    private final long[] secondPrediction;
    /** The pixels that get blended into the block: the intra part of inter-intra prediction, or an overlapped prediction. */
    private final byte[] overlay;
    /** Distance between two rows in {@link #overlay}, in bytes. */
    private final int overlayStride;
    /** The mask of COMPOUND_DIFFWTD for luma, and the one for chroma planes that are smaller than the luma plane. */
    private final byte[] differenceMask = new byte[(128 * 128) + 8];
    private final byte[] chromaDifferenceMask = new byte[(64 * 128) + 8];
    /** Blocks with less than {@link #NARROW_STRIDE} bytes per row get predicted here first, because the kernels always write that many. */
    private final byte[] narrow = new byte[NARROW_STRIDE * 64];

    // The current block
    private InterFrameInfo info;
    private Av1Frame picture;
    private int inter;
    private int blockSize;
    /** The parameters of the block if it uses a local warp, otherwise NULL. */
    private WarpModel blockWarp;

    /**
     * @param pixelShift See {@link ReconstructionContext#pixelShift}.
     */
    InterReconstructor(InterKernels kernels, int pixelShift) {
        this.kernels = kernels;
        this.pixelShift = pixelShift;
        this.directWidth = NARROW_STRIDE >> pixelShift;
        this.predictor = new BlockPredictor(kernels, pixelShift);
        this.firstPrediction = kernels.createPredictions();
        this.secondPrediction = kernels.createPredictions();
        this.overlayStride = 64 << pixelShift;
        this.overlay = new byte[this.overlayStride * 64];
    }

    /**
     * See {@link ReconstructionContext#clearFrame()}.
     */
    void clearFrame() {
        this.info = null;
        this.picture = null;
        this.predictor.clearFrame();
    }

    /**
     * Predicts all planes of an inter block, no matter which of the kinds in {@link InterReconstructor} it is.
     *
     * @param position Index of the inter int of the block, see {@link BlockCommands}.
     * @return Index of the first int after the prediction, so of the number of transform blocks if the block has any.
     */
    public int predict(ReconstructionContext context, int[] commands, int position, int header, int miRow, int miCol) {
        FrameHeader frameHeader = context.frame.header;
        this.info = context.frame.inter;
        this.picture = context.picture;
        int size = header & BlockCommands.HEADER_SIZE_MASK;
        this.blockSize = size;
        int width4 = Av1Tables.BLOCK_WIDTH_4[size];
        int height4 = Av1Tables.BLOCK_HEIGHT_4[size];

        int inter = commands[position++];
        this.inter = inter;
        int mv0 = commands[position++];
        int mv1 = 0;
        if (((inter >> BlockCommands.INTER_REF1_SHIFT) & 7) != 0) mv1 = commands[position++];
        this.blockWarp = null;
        if ((inter & BlockCommands.INTER_LOCAL_WARP_VALID) != 0) {
            this.localWarp.set(commands, position);
            this.blockWarp = this.localWarp;
            position += 6;
        }
        int chromaBlocks = position;
        boolean chromaFromNeighbors = (inter & BlockCommands.INTER_CHROMA_FROM_NEIGHBORS) != 0;
        int chromaShiftX = context.chromaShiftX;
        int chromaShiftY = context.chromaShiftY;
        if (chromaFromNeighbors) position += 2 << (((width4 == 1) ? chromaShiftX : 0) + ((height4 == 1) ? chromaShiftY : 0));
        int overlaps = position;
        boolean overlapped = ((inter >> BlockCommands.INTER_MOTION_MODE_SHIFT) & 3) == Av1Constants.OBMC;
        if (overlapped) position += 1 + (2 * ((commands[position] & 0xFF) + ((commands[position] >> 8) & 0xFF)));

        int planes = ((header & BlockCommands.HEADER_CHROMA) != 0) ? 3 : 1;
        for (int plane = 0; plane < planes; plane++) {
            int shiftX = (plane == 0) ? 0 : chromaShiftX;
            int shiftY = (plane == 0) ? 0 : chromaShiftY;
            int x = (miCol >> shiftX) * 4;
            int y = (miRow >> shiftY) * 4;
            // Chroma blocks have at least 4x4 pixels, smaller luma blocks share them
            int width = Math.max(4, (width4 * 4) >> shiftX);
            int height = Math.max(4, (height4 * 4) >> shiftY);
            int visibleWidth = visible(width, ((frameHeader.miCols * 4) >> shiftX) - x);
            int visibleHeight = Math.min(height, ((frameHeader.miRows * 4) >> shiftY) - y);
            if ((plane != 0) && chromaFromNeighbors) {
                this.predictFromNeighbors(commands, chromaBlocks, plane, x, y, (width4 * 4) >> shiftX, (height4 * 4) >> shiftY, visibleWidth, visibleHeight);
                continue;
            }
            this.predictPlane(plane, x, y, width, height, visibleWidth, visibleHeight, mv0, mv1);
            if ((inter & BlockCommands.INTER_INTERINTRA) != 0) this.blendIntra(context, header, plane, x, y, width, height, visibleWidth, visibleHeight);
            if (overlapped) this.blendOverlaps(commands, overlaps, plane, x, y, width, height, visibleWidth, visibleHeight);
        }
        return position;
    }

    /**
     * Returns how many pixels of a width need prediction if only {@code available} pixels are inside of the frame.
     */
    private static int visible(int width, int available) {
        return ((width <= 8) || (width <= available)) ? width : ((available + 7) & ~7);
    }

    private void predictPlane(int plane, int x, int y, int width, int height, int visibleWidth, int visibleHeight, int mv0, int mv1) {
        byte[] pixels = this.picture.planes[plane];
        int stride = this.picture.strides[plane];
        int offset = Av1Frame.ORIGIN + (y * stride) + (x << this.pixelShift);
        if (visibleWidth >= this.directWidth) {
            this.predictPlane(plane, x, y, width, height, visibleWidth, visibleHeight, mv0, mv1, pixels, offset, stride);
        } else {
            this.predictPlane(plane, x, y, width, height, visibleWidth, visibleHeight, mv0, mv1, this.narrow, 0, NARROW_STRIDE);
            copyNarrow(this.narrow, pixels, offset, stride, visibleWidth << this.pixelShift, visibleHeight);
        }
    }

    /**
     * Copies a block with 2 or 4 bytes per row to its place in the picture.
     */
    private static void copyNarrow(byte[] narrow, byte[] target, int offset, int stride, int rowBytes, int height) {
        for (int y = 0; y < height; y++) {
            if (rowBytes == 4) {
                INTS.set(target, offset, (int) INTS.get(narrow, y * NARROW_STRIDE));
            } else {
                SHORTS.set(target, offset, (short) SHORTS.get(narrow, y * NARROW_STRIDE));
            }
            offset += stride;
        }
    }

    private void predictPlane(int plane, int x, int y, int width, int height, int visibleWidth, int visibleHeight, int mv0, int mv1, byte[] target, int offset, int stride) {
        int inter = this.inter;
        int reference0 = inter & BlockCommands.INTER_REF0_MASK;
        int reference1 = (inter >> BlockCommands.INTER_REF1_SHIFT) & 7;
        int filterY = (inter >> BlockCommands.INTER_FILTER_Y_SHIFT) & 3;
        int filterX = (inter >> BlockCommands.INTER_FILTER_X_SHIFT) & 3;
        if (reference1 == 0) {
            this.predictor.predict(this.info, reference0, plane, x, y, width, height, visibleWidth, visibleHeight, mv0, filterX, filterY, this.warp(reference0, width, height), target, offset, stride, null);
            return;
        }
        int compoundType = (inter >> BlockCommands.INTER_COMPOUND_TYPE_SHIFT) & 7;
        if ((compoundType == Av1Constants.COMPOUND_AVERAGE) && this.averageWholePixels(reference0, reference1, plane, x, y, width, height, visibleWidth, visibleHeight, mv0, mv1, target, offset, stride)) return;
        long[] first = this.firstPrediction;
        long[] second = this.secondPrediction;
        this.predictor.predict(this.info, reference0, plane, x, y, width, height, visibleWidth, visibleHeight, mv0, filterX, filterY, this.warp(reference0, width, height), null, 0, 0, first);
        WarpModel secondWarp = this.warp(reference1, width, height);
        if ((compoundType == Av1Constants.COMPOUND_AVERAGE) && (secondWarp == null) && this.info.unscaled[reference1]) {
            this.predictor.predict(this.info, reference1, plane, x, y, width, height, visibleWidth, visibleHeight, mv1, filterX, filterY, null, target, offset, stride, first);
            return;
        }
        this.predictor.predict(this.info, reference1, plane, x, y, width, height, visibleWidth, visibleHeight, mv1, filterX, filterY, secondWarp, null, 0, 0, second);
        switch (compoundType) {
            case Av1Constants.COMPOUND_AVERAGE -> this.kernels.average(first, second, target, offset, stride, visibleWidth, visibleHeight);
            case Av1Constants.COMPOUND_DISTANCE -> this.kernels.weighted(first, second, this.info.forwardWeights[(reference0 * 8) + reference1], target, offset, stride, visibleWidth, visibleHeight);
            case Av1Constants.COMPOUND_WEDGE -> this.kernels.masked(first, second, this.wedge(plane), width, target, offset, stride, visibleWidth, visibleHeight);
            case Av1Constants.COMPOUND_DIFFWTD -> {
                if (plane == 0) this.kernels.createDifferenceMask(first, second, ((inter >> BlockCommands.INTER_MASK_TYPE_SHIFT) & 1) != 0, this.differenceMask, 128, visibleWidth, visibleHeight);
                if ((plane == 0) || (this.info.chromaShiftX == 0)) {
                    this.kernels.masked(first, second, this.differenceMask, 128, target, offset, stride, visibleWidth, visibleHeight);
                } else {
                    if (plane == 1) InterMasks.subsample(this.differenceMask, 128, this.chromaDifferenceMask, 64, visibleWidth, visibleHeight, this.info.chromaShiftY);
                    this.kernels.masked(first, second, this.chromaDifferenceMask, 64, target, offset, stride, visibleWidth, visibleHeight);
                }
            }
            default -> throw new IllegalStateException("Invalid AV1 compound type");
        }
    }

    /**
     * Averages the pixels of two reference frames directly, without the detour over predictions. That's the usual case for areas without motion.
     *
     * @return If it was possible: both motion vectors point to whole pixels inside of reference frames with the same size as the current frame, and there is no warp.
     */
    private boolean averageWholePixels(int reference0, int reference1, int plane, int x, int y, int width, int height, int visibleWidth, int visibleHeight, int mv0, int mv1, byte[] target, int offset, int stride) {
        InterFrameInfo info = this.info;
        int shiftX = 3 + ((plane == 0) ? 0 : info.chromaShiftX);
        int shiftY = 3 + ((plane == 0) ? 0 : info.chromaShiftY);
        if ((((mv0 | mv1) & ((((1 << shiftY) - 1) << 16) | ((1 << shiftX) - 1))) != 0) || !info.unscaled[reference0] || !info.unscaled[reference1]) return false;
        if ((this.warp(reference0, width, height) != null) || (this.warp(reference1, width, height) != null)) return false;
        int x0 = x + (BlockCommands.mvColumn(mv0) >> shiftX);
        int y0 = y + (BlockCommands.mvRow(mv0) >> shiftY);
        int x1 = x + (BlockCommands.mvColumn(mv1) >> shiftX);
        int y1 = y + (BlockCommands.mvRow(mv1) >> shiftY);
        // Both reference frames have the same size
        int area = (reference0 * 2) + ((plane == 0) ? 0 : 1);
        int lastX = info.lastX[area];
        int lastY = info.lastY[area];
        if (!ReferenceWindow.isInside(lastX, lastY, x0, y0, visibleWidth, visibleHeight) || !ReferenceWindow.isInside(lastX, lastY, x1, y1, visibleWidth, visibleHeight)) return false;
        Av1Frame first = info.pictures[reference0];
        Av1Frame second = info.pictures[reference1];
        int stride0 = first.strides[plane];
        int stride1 = second.strides[plane];
        this.kernels.averagePixels(first.planes[plane], Av1Frame.ORIGIN + (y0 * stride0) + (x0 << this.pixelShift), stride0, second.planes[plane], Av1Frame.ORIGIN + (y1 * stride1) + (x1 << this.pixelShift), stride1, target, offset, stride, visibleWidth, visibleHeight);
        return true;
    }

    private byte[] wedge(int plane) {
        return InterMasks.wedge(this.blockSize, (this.inter >> BlockCommands.INTER_WEDGE_SIGN_SHIFT) & 1, (this.inter >> BlockCommands.INTER_WEDGE_INDEX_SHIFT) & 15, (plane == 0) ? 0 : this.info.chromaShiftX, (plane == 0) ? 0 : this.info.chromaShiftY);
    }

    /**
     * Returns the motion model that a block uses for a reference frame (useWarp, step 7 of section 7.11.3.1), or NULL if it doesn't get warped.
     */
    private WarpModel warp(int reference, int width, int height) {
        if ((width < 8) || (height < 8)) return null;
        if (this.blockWarp != null) return this.blockWarp;
        return (((this.inter & BlockCommands.INTER_GLOBAL_MV) != 0) && this.info.globalWarpUsable[reference]) ? this.info.globalWarps[reference] : null;
    }

    /**
     * Predicts a chroma block that belongs to several luma blocks. Every part of it uses the motion vector of its own luma block.
     *
     * @param width Size of one part.
     */
    private void predictFromNeighbors(int[] commands, int position, int plane, int x, int y, int width, int height, int visibleWidth, int visibleHeight) {
        byte[] pixels = this.picture.planes[plane];
        int stride = this.picture.strides[plane];
        for (int partY = 0; partY < Math.max(4, height); partY += height) {
            for (int partX = 0; partX < Math.max(4, width); partX += width) {
                int neighbor = commands[position];
                int offset = Av1Frame.ORIGIN + ((y + partY) * stride) + ((x + partX) << this.pixelShift);
                boolean direct = width >= this.directWidth;
                this.predictor.predict(this.info, (neighbor >> BlockCommands.NEIGHBOR_REF_SHIFT) & 7, plane, x + partX, y + partY, width, height, Math.min(width, visibleWidth), Math.min(height, visibleHeight), commands[position + 1], (neighbor >> BlockCommands.NEIGHBOR_FILTER_X_SHIFT) & 3, (neighbor >> BlockCommands.NEIGHBOR_FILTER_Y_SHIFT) & 3, null, direct ? pixels : this.narrow, direct ? offset : 0, direct ? stride : NARROW_STRIDE, null);
                if (!direct) copyNarrow(this.narrow, pixels, offset, stride, width << this.pixelShift, height);
                position += 2;
            }
        }
    }

    /**
     * Blends the intra part of an inter-intra block into its inter prediction (section 7.11.3.14 of the specification).
     */
    private void blendIntra(ReconstructionContext context, int header, int plane, int x, int y, int width, int height, int visibleWidth, int visibleHeight) {
        boolean haveLeft = (header & ((plane == 0) ? BlockCommands.HEADER_AVAILABLE_LEFT : BlockCommands.HEADER_AVAILABLE_LEFT_CHROMA)) != 0;
        boolean haveAbove = (header & ((plane == 0) ? BlockCommands.HEADER_AVAILABLE_ABOVE : BlockCommands.HEADER_AVAILABLE_ABOVE_CHROMA)) != 0;
        int mode = (this.inter >> BlockCommands.INTER_INTERINTRA_MODE_SHIFT) & 3;
        context.intra.predictInterIntra(context, plane, x, y, width, height, INTER_INTRA_MODES[mode], haveLeft, haveAbove, this.overlay, 0, this.overlayStride);
        boolean wedge = ((this.inter >> BlockCommands.INTER_COMPOUND_TYPE_SHIFT) & 7) == Av1Constants.COMPOUND_WEDGE;
        int size = Math.max(width, height);
        byte[] mask = wedge ? this.wedge(plane) : InterMasks.interIntra(mode, size);
        int stride = this.picture.strides[plane];
        this.kernels.blend(this.picture.planes[plane], Av1Frame.ORIGIN + (y * stride) + (x << this.pixelShift), stride, this.overlay, this.overlayStride, mask, wedge ? width : size, visibleWidth, visibleHeight);
    }

    /**
     * Overlapped motion compensation (section 7.11.3.9 of the specification): predicts the first half of the block with the motion vectors of the blocks above, and blends it into
     * the prediction. Then the same with the blocks on the left.
     */
    private void blendOverlaps(int[] commands, int position, int plane, int x, int y, int width, int height, int visibleWidth, int visibleHeight) {
        int shiftX = (plane == 0) ? 0 : this.info.chromaShiftX;
        int shiftY = (plane == 0) ? 0 : this.info.chromaShiftY;
        byte[] pixels = this.picture.planes[plane];
        int stride = this.picture.strides[plane];
        int offset = Av1Frame.ORIGIN + (y * stride) + (x << this.pixelShift);
        int above = commands[position] & 0xFF;
        int left = (commands[position] >> 8) & 0xFF;
        position++;
        if ((plane == 0) || (Av1Tables.chromaBlockSize(this.blockSize, shiftX, shiftY) >= Av1Constants.BLOCK_8X8)) {
            int overlap = Math.min(height >> 1, 32 >> shiftY);
            // The last quarter has no weight
            int rows = Math.min(overlap - (overlap >> 2), visibleHeight);
            byte[] weights = InterMasks.overlap(overlap);
            for (int i = 0; i < above; i++) {
                int neighbor = commands[position + (2 * i)];
                int start = ((neighbor & BlockCommands.NEIGHBOR_POSITION_MASK) * 4) >> shiftX;
                int length = (((neighbor >> BlockCommands.NEIGHBOR_LENGTH_SHIFT) & 63) * 4) >> shiftX;
                int columns = visible(length, visibleWidth - start);
                this.predictOverlap(neighbor, commands[position + (2 * i) + 1], plane, x + start, y, length, overlap, columns, rows);
                this.kernels.blendRows(pixels, offset + (start << this.pixelShift), stride, this.overlay, this.overlayStride, weights, columns, rows);
            }
        }
        position += 2 * above;
        int overlap = Math.min(width >> 1, 32 >> shiftX);
        int columns = visible(overlap, overlap - (overlap >> 2));
        byte[] weights = InterMasks.overlap(overlap);
        for (int i = 0; i < left; i++) {
            int neighbor = commands[position + (2 * i)];
            int start = ((neighbor & BlockCommands.NEIGHBOR_POSITION_MASK) * 4) >> shiftY;
            int length = (((neighbor >> BlockCommands.NEIGHBOR_LENGTH_SHIFT) & 63) * 4) >> shiftY;
            int rows = Math.min(length, visibleHeight - start);
            this.predictOverlap(neighbor, commands[position + (2 * i) + 1], plane, x, y + start, overlap, length, columns, rows);
            this.kernels.blend(pixels, offset + (start * stride), stride, this.overlay, this.overlayStride, weights, 0, columns, rows);
        }
    }

    private void predictOverlap(int neighbor, int mv, int plane, int x, int y, int width, int height, int visibleWidth, int visibleHeight) {
        int filterY = (neighbor >> BlockCommands.NEIGHBOR_FILTER_Y_SHIFT) & 3;
        int filterX = (neighbor >> BlockCommands.NEIGHBOR_FILTER_X_SHIFT) & 3;
        this.predictor.predict(this.info, (neighbor >> BlockCommands.NEIGHBOR_REF_SHIFT) & 7, plane, x, y, width, height, visibleWidth, visibleHeight, mv, filterX, filterY, null, this.overlay, 0, this.overlayStride, null);
    }

}
