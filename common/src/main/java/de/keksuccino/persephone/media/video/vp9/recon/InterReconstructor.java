package de.keksuccino.persephone.media.video.vp9.recon;

import de.keksuccino.persephone.media.video.decoder.pixel.ReferenceWindow;
import de.keksuccino.persephone.media.video.vp9.Vp9Constants;
import de.keksuccino.persephone.media.video.vp9.Vp9Tables;
import de.keksuccino.persephone.media.video.vp9.frame.Vp9Frame;
import de.keksuccino.persephone.media.video.vp9.header.FrameHeader;
import de.keksuccino.persephone.media.video.vp9.parse.BlockCommands;
import de.keksuccino.persephone.media.video.vpx.ScaledPredictor;
import de.keksuccino.persephone.media.video.vpx.SubpelPredictor;

/**
 * Predicts inter blocks (section 8.5.2 of the specification). One object per thread, because it has scratch memory.<br><br>
 *
 * Blocks can reach over the right and the bottom edge of the frame. Only the part inside of the frame gets predicted, up to the last block of 8x8 luma pixels. Nothing reads the pixels after it.
 */
final class InterReconstructor {

    /** How far a clamped motion vector can point outside of the frame, in pixels, additional to the size of the block. */
    private static final int INTERP_EXTEND = 4;

    private final SubpelPredictor subpel = new SubpelPredictor();
    private final ScaledPredictor scaled = new ScaledPredictor();
    private final ReferenceWindow window = new ReferenceWindow(0);

    // The current block
    private InterFrameInfo info;
    private Vp9Frame picture;
    private int filter;
    private int reference0;
    /** 0 if there is no second reference frame. */
    private int reference1;

    // The luma plane or both chroma planes of the block, everything in pixels of the plane
    /** 0 for luma and 1 for chroma. */
    private int subsampling;
    /** Position and size of the whole block. */
    private int x;
    private int y;
    private int width;
    private int height;
    /** Size of the frame, rounded up to a multiple of 8 luma pixels. */
    private int frameWidth;
    private int frameHeight;

    /**
     * See {@link ReconstructionContext#clearFrame()}.
     */
    void clearFrame() {
        this.info = null;
        this.picture = null;
        this.window.pixels = null;
    }

    /**
     * Predicts all planes of an inter block.
     *
     * @param position Index of the first motion vector, see {@link BlockCommands}.
     * @return Index of the first int after the motion vectors.
     */
    int predict(ReconstructionContext context, int[] commands, int position, int header, int miRow, int miCol) {
        this.info = context.frame.inter;
        this.picture = context.picture;
        this.filter = (header >> BlockCommands.HEADER_FILTER_SHIFT) & 3;
        this.reference0 = (header >> BlockCommands.HEADER_REF0_SHIFT) & 3;
        this.reference1 = (header >> BlockCommands.HEADER_REF1_SHIFT) & 3;
        if (!this.info.isValid(this.reference0) || ((this.reference1 != 0) && !this.info.isValid(this.reference1))) throw new IllegalStateException("VP9 block uses a reference frame with an invalid size");
        int blockSize = header & BlockCommands.HEADER_SIZE_MASK;
        FrameHeader frameHeader = context.frame.header;
        if (blockSize < Vp9Constants.BLOCK_8X8) return this.predictParts(frameHeader, commands, position, blockSize, miRow, miCol);
        int mv0 = commands[position++];
        int mv1 = (this.reference1 != 0) ? commands[position++] : 0;
        for (int subsampling = 0; subsampling < 2; subsampling++) {
            this.startPlanes(frameHeader, subsampling, blockSize, miRow, miCol);
            this.predictPart(0, 0, Math.min(this.width, this.frameWidth - this.x), Math.min(this.height, this.frameHeight - this.y), mv0, mv1);
        }
        return position;
    }

    /**
     * Predicts a block smaller than 8x8, whose parts have their own motion vectors.
     */
    private int predictParts(FrameHeader frameHeader, int[] commands, int position, int blockSize, int miRow, int miCol) {
        int references = (this.reference1 != 0) ? 2 : 1;
        this.startPlanes(frameHeader, 0, blockSize, miRow, miCol);
        // Luma always has 4 blocks of 4x4 pixels. The ones with the same motion vectors can get predicted together, but not with scaling, because the start position of every block gets rounded.
        boolean scaled = this.info.isScaled(this.reference0) || ((this.reference1 != 0) && this.info.isScaled(this.reference1));
        int partWidth = scaled ? 4 : (4 * Vp9Tables.BLOCK_WIDTH_4[blockSize]);
        int partHeight = scaled ? 4 : (4 * Vp9Tables.BLOCK_HEIGHT_4[blockSize]);
        for (int partY = 0; partY < 8; partY += partHeight) {
            for (int partX = 0; partX < 8; partX += partWidth) {
                int mv = position + (((partY >> 1) + (partX >> 2)) * references);
                this.predictPart(partX, partY, partWidth, partHeight, commands[mv], commands[mv + references - 1]);
            }
        }
        // Chroma only has a single block of 4x4 pixels, it uses the average of all motion vectors (section 8.5.2.1 of the specification)
        int mv0 = averageMv(commands, position, references);
        int mv1 = averageMv(commands, position + references - 1, references);
        this.startPlanes(frameHeader, 1, blockSize, miRow, miCol);
        this.predictPart(0, 0, 4, 4, mv0, mv1);
        return position + (4 * references);
    }

    private static int averageMv(int[] commands, int position, int step) {
        int row = 0;
        int column = 0;
        for (int i = 0; i < 4; i++, position += step) {
            row += BlockCommands.mvRow(commands[position]);
            column += BlockCommands.mvColumn(commands[position]);
        }
        return BlockCommands.packMv(divideBy4(row), divideBy4(column));
    }

    /** Rounds to the nearest number, and away from zero if there are two of them. */
    private static int divideBy4(int sum) {
        return ((sum < 0) ? (sum - 2) : (sum + 2)) / 4;
    }

    /**
     * @param subsampling 0 to prepare the luma plane, 1 for both chroma planes.
     */
    private void startPlanes(FrameHeader frameHeader, int subsampling, int blockSize, int miRow, int miCol) {
        int shift = 3 - subsampling;
        this.subsampling = subsampling;
        this.x = miCol << shift;
        this.y = miRow << shift;
        this.width = Vp9Tables.BLOCK_WIDTH_8[blockSize] << shift;
        this.height = Vp9Tables.BLOCK_HEIGHT_8[blockSize] << shift;
        this.frameWidth = frameHeader.miCols << shift;
        this.frameHeight = frameHeader.miRows << shift;
    }

    /**
     * Predicts a part of the current block.
     *
     * @param partX Position in the block.
     * @param width Size of the part. If it ends at the edge of the frame, it can be any multiple of 4.
     */
    private void predictPart(int partX, int partY, int width, int height, int mv0, int mv1) {
        this.predict(this.reference0, partX, partY, width, height, mv0, false);
        if (this.reference1 != 0) this.predict(this.reference1, partX, partY, width, height, mv1, true);
    }

    private void predict(int reference, int partX, int partY, int width, int height, int mv, boolean average) {
        int subsampling = this.subsampling;
        // The motion vector clamping process (section 8.5.2.2 of the specification). Clamped motion vectors have units of 1/16 pixels of the plane.
        int mvX = clampMv((2 * BlockCommands.mvColumn(mv)) >> subsampling, this.x, this.width, this.frameWidth);
        int mvY = clampMv((2 * BlockCommands.mvRow(mv)) >> subsampling, this.y, this.height, this.frameHeight);
        int x = this.x + partX;
        int y = this.y + partY;
        // Blocks at the edge of the frame can have a width of 12, 20 or 28 pixels in chroma planes. There is space for 4 more pixels, because the memory ends at the edge of a superblock.
        if (width > 4) width = (width + 7) & ~7;
        if (this.info.isScaled(reference)) {
            this.predictScaled(reference, x, y, width, height, mvX, mvY, average);
            return;
        }
        Vp9Frame source = this.info.pictures[reference];
        int area = (reference * 2) + subsampling;
        int lastX = this.info.lastX[area];
        int lastY = this.info.lastY[area];
        int fractionX = mvX & 15;
        int fractionY = mvY & 15;
        int beforeX = (fractionX == 0) ? 0 : 3;
        int beforeY = (fractionY == 0) ? 0 : 3;
        int sourceX = x + (mvX >> 4) - beforeX;
        int sourceY = y + (mvY >> 4) - beforeY;
        int sourceWidth = width + ((fractionX == 0) ? 0 : 7);
        int sourceHeight = height + ((fractionY == 0) ? 0 : 7);
        ReferenceWindow window = this.window;
        // Only plane 0, or the planes 1 and 2
        for (int plane = subsampling; plane <= (2 * subsampling); plane++) {
            window.select(source.planes[plane], Vp9Frame.ORIGIN, source.strides[plane], lastX, lastY, sourceX, sourceY, sourceWidth, sourceHeight);
            int targetStride = this.picture.strides[plane];
            this.subpel.predict(window.pixels, window.offset + (beforeY * window.stride) + beforeX, window.stride, this.filter, fractionX, fractionY, width, height, this.picture.planes[plane], Vp9Frame.ORIGIN + (y * targetStride) + x, targetStride, average);
        }
    }

    private static int clampMv(int mv, int position, int size, int frameSize) {
        return Math.max(-(position + size + INTERP_EXTEND) * 16, Math.min(mv, (frameSize - position + INTERP_EXTEND - 1) * 16));
    }

    /**
     * Predicts a part from a reference frame with another size (the motion vector scaling process, section 8.5.2.3 of the specification).
     */
    private void predictScaled(int reference, int x, int y, int width, int height, int mvX, int mvY, boolean average) {
        Vp9Frame source = this.info.pictures[reference];
        int area = (reference * 2) + this.subsampling;
        int scaleX = this.info.scaleX[reference];
        int scaleY = this.info.scaleY[reference];
        int startX = this.scale(x, mvX, scaleX);
        int startY = this.scale(y, mvY, scaleY);
        int stepX = scale(16, scaleX);
        int stepY = scale(16, scaleY);
        int fractionX = startX & 15;
        int fractionY = startY & 15;
        int sourceWidth = ((fractionX + (stepX * (width - 1))) >> 4) + 8;
        int sourceHeight = ((fractionY + (stepY * (height - 1))) >> 4) + 8;
        ReferenceWindow window = this.window;
        for (int plane = this.subsampling; plane <= (2 * this.subsampling); plane++) {
            window.select(source.planes[plane], Vp9Frame.ORIGIN, source.strides[plane], this.info.lastX[area], this.info.lastY[area], (startX >> 4) - 3, (startY >> 4) - 3, sourceWidth, sourceHeight);
            this.scaled.predict(window.pixels, window.offset + (3 * window.stride) + 3, window.stride, this.filter, fractionX, stepX, fractionY, stepY, width, height);
            // Whole-pixel prediction does the rest
            int targetStride = this.picture.strides[plane];
            this.subpel.predict(this.scaled.pixels, 0, ScaledPredictor.STRIDE, this.filter, 0, 0, width, height, this.picture.planes[plane], Vp9Frame.ORIGIN + (y * targetStride) + x, targetStride, average);
        }
    }

    /**
     * startX and startY of the specification: the position in the reference frame, in units of 1/16 pixels.
     *
     * @param position Position in the plane in pixels.
     */
    private int scale(int position, int mv, int scale) {
        // The fraction of the position is the one of the luma position, also for chroma
        int fraction = scale(16 * (position << this.subsampling), scale) & 15;
        return (scale(position, scale) << 4) + scale(mv, scale) + fraction;
    }

    private static int scale(int value, int scale) {
        return (int) (((long) value * scale) >> 14);
    }

}
