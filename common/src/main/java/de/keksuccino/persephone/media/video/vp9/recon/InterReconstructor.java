package de.keksuccino.persephone.media.video.vp9.recon;

import de.keksuccino.persephone.media.video.decoder.frame.PixelFormat;
import de.keksuccino.persephone.media.video.decoder.pixel.ReferenceWindow;
import de.keksuccino.persephone.media.video.vp9.Vp9Constants;
import de.keksuccino.persephone.media.video.vp9.Vp9Tables;
import de.keksuccino.persephone.media.video.vp9.frame.Vp9Frame;
import de.keksuccino.persephone.media.video.vp9.header.FrameHeader;
import de.keksuccino.persephone.media.video.vp9.parse.BlockCommands;

/**
 * Predicts inter blocks (section 8.5.2 of the specification). This class finds the pixels in the reference frames, {@link InterKernels} calculates the prediction. One object per thread, because it
 * has scratch memory.<br><br>
 *
 * Blocks can reach over the right and the bottom edge of the frame. Only the part inside of the frame gets predicted, up to the last block of 8x8 luma pixels. Nothing reads the pixels after it.
 */
final class InterReconstructor {

    /** How far a clamped motion vector can point outside of the frame, in pixels, additional to the size of the block. */
    private static final int INTERP_EXTEND = 4;

    private final InterKernels kernels;
    private final int pixelShift;
    private final ReferenceWindow window;

    // The current block
    private InterFrameInfo info;
    private Vp9Frame picture;
    private int filter;
    private int reference0;
    /** 0 if there is no second reference frame. */
    private int reference1;

    // The luma plane or both chroma planes of the block, everything in pixels of the plane
    /** 0 for luma and 1 for chroma. */
    private int chroma;
    /** How often the width and height of the luma plane get halved for the plane, 0 or 1. */
    private int shiftX;
    private int shiftY;
    /** Position and size of the whole block. */
    private int x;
    private int y;
    private int width;
    private int height;
    /** Size of the frame, rounded up to a multiple of 8 luma pixels. */
    private int frameWidth;
    private int frameHeight;

    /**
     * @param pixelShift See {@link PixelFormat#pixelShift()}.
     */
    InterReconstructor(InterKernels kernels, int pixelShift) {
        this.kernels = kernels;
        this.pixelShift = pixelShift;
        this.window = new ReferenceWindow(pixelShift);
    }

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
        for (int chroma = 0; chroma < 2; chroma++) {
            this.startPlanes(frameHeader, chroma, blockSize, miRow, miCol);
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
        this.predictFullParts(commands, position, references, blockSize);
        this.startPlanes(frameHeader, 1, blockSize, miRow, miCol);
        if ((this.shiftX | this.shiftY) == 0) {
            this.predictFullParts(commands, position, references, blockSize);
        } else {
            this.predictHalvedParts(commands, position, references);
        }
        return position + (4 * references);
    }

    /**
     * Predicts the parts of a small block in planes with the size of the luma plane.
     *
     * @param references Number of reference frames, 1 or 2.
     */
    private void predictFullParts(int[] commands, int position, int references, int blockSize) {
        // There are always 4 blocks of 4x4 pixels. The ones with the same motion vectors can get predicted together, but not with scaling, because the start position of every block gets rounded.
        boolean scaled = this.info.isScaled(this.reference0) || ((this.reference1 != 0) && this.info.isScaled(this.reference1));
        int partWidth = scaled ? 4 : (4 * Vp9Tables.BLOCK_WIDTH_4[blockSize]);
        int partHeight = scaled ? 4 : (4 * Vp9Tables.BLOCK_HEIGHT_4[blockSize]);
        for (int partY = 0; partY < 8; partY += partHeight) {
            for (int partX = 0; partX < 8; partX += partWidth) {
                int mv = position + (((partY >> 1) + (partX >> 2)) * references);
                this.predictPart(partX, partY, partWidth, partHeight, commands[mv], commands[mv + references - 1]);
            }
        }
    }

    /**
     * Predicts the chroma planes of a small block if they have fewer pixels than the luma plane: one block of 4x4 pixels for 4:2:0, otherwise two of them. Each one uses the average of the motion
     * vectors of several parts (section 8.5.2.1 of the specification).
     */
    private void predictHalvedParts(int[] commands, int position, int references) {
        int count = ((this.shiftX & this.shiftY) != 0) ? 4 : 2;
        // The parts below each other are 2 apart
        int step = ((this.shiftX != 0) ? 1 : 2) * references;
        for (int partY = 0; partY < this.height; partY += 4) {
            for (int partX = 0; partX < this.width; partX += 4) {
                this.predictPart(partX, partY, 4, 4, averageMv(commands, position, step, count), averageMv(commands, position + references - 1, step, count));
                // This looks wrong for the lower block of 4:2:2, because it gets the average of the parts at the top right and at the bottom left. But the format numbers the blocks of the chroma
                // plane, and then uses the parts with the same number and the one after it.
                position += references;
            }
        }
    }

    private static int averageMv(int[] commands, int position, int step, int count) {
        int row = 0;
        int column = 0;
        for (int i = 0; i < count; i++, position += step) {
            row += BlockCommands.mvRow(commands[position]);
            column += BlockCommands.mvColumn(commands[position]);
        }
        return BlockCommands.packMv(divide(row, count), divide(column, count));
    }

    /** Rounds to the nearest number, and away from zero if there are two of them. */
    private static int divide(int sum, int count) {
        int half = count >> 1;
        return ((sum < 0) ? (sum - half) : (sum + half)) / count;
    }

    /**
     * @param chroma 0 to prepare the luma plane, 1 for both chroma planes.
     */
    private void startPlanes(FrameHeader frameHeader, int chroma, int blockSize, int miRow, int miCol) {
        PixelFormat format = this.picture.format;
        this.chroma = chroma;
        this.shiftX = format.shiftX(chroma);
        this.shiftY = format.shiftY(chroma);
        int unitShiftX = 3 - this.shiftX;
        int unitShiftY = 3 - this.shiftY;
        this.x = miCol << unitShiftX;
        this.y = miRow << unitShiftY;
        this.width = Vp9Tables.BLOCK_WIDTH_8[blockSize] << unitShiftX;
        this.height = Vp9Tables.BLOCK_HEIGHT_8[blockSize] << unitShiftY;
        this.frameWidth = frameHeader.miCols << unitShiftX;
        this.frameHeight = frameHeader.miRows << unitShiftY;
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
        // The motion vector clamping process (section 8.5.2.2 of the specification). Clamped motion vectors have units of 1/16 pixels of the plane.
        int mvX = clampMv((2 * BlockCommands.mvColumn(mv)) >> this.shiftX, this.x, this.width, this.frameWidth);
        int mvY = clampMv((2 * BlockCommands.mvRow(mv)) >> this.shiftY, this.y, this.height, this.frameHeight);
        int x = this.x + partX;
        int y = this.y + partY;
        // Blocks at the edge of the frame can have a width of 12, 20 or 28 pixels in chroma planes. There is space for 4 more pixels, because the memory ends at the edge of a superblock.
        if (width > 4) width = (width + 7) & ~7;
        if (this.info.isScaled(reference)) {
            this.predictScaled(reference, x, y, width, height, mvX, mvY, average);
            return;
        }
        Vp9Frame source = this.info.pictures[reference];
        int chroma = this.chroma;
        int area = (reference * 2) + chroma;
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
        for (int plane = chroma; plane <= (2 * chroma); plane++) {
            window.select(source.planes[plane], Vp9Frame.ORIGIN, source.strides[plane], lastX, lastY, sourceX, sourceY, sourceWidth, sourceHeight);
            int targetStride = this.picture.strides[plane];
            this.kernels.subpel(window.pixels, window.offset + (beforeY * window.stride) + (beforeX << this.pixelShift), window.stride, this.filter, fractionX, fractionY, width, height, this.picture.planes[plane], Vp9Frame.ORIGIN + (y * targetStride) + (x << this.pixelShift), targetStride, average);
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
        int area = (reference * 2) + this.chroma;
        int scaleX = this.info.scaleX[reference];
        int scaleY = this.info.scaleY[reference];
        int startX = scale(x, this.shiftX, mvX, scaleX);
        int startY = scale(y, this.shiftY, mvY, scaleY);
        int stepX = scale(16, scaleX);
        int stepY = scale(16, scaleY);
        int fractionX = startX & 15;
        int fractionY = startY & 15;
        int sourceWidth = ((fractionX + (stepX * (width - 1))) >> 4) + 8;
        int sourceHeight = ((fractionY + (stepY * (height - 1))) >> 4) + 8;
        ReferenceWindow window = this.window;
        for (int plane = this.chroma; plane <= (2 * this.chroma); plane++) {
            window.select(source.planes[plane], Vp9Frame.ORIGIN, source.strides[plane], this.info.lastX[area], this.info.lastY[area], (startX >> 4) - 3, (startY >> 4) - 3, sourceWidth, sourceHeight);
            int targetStride = this.picture.strides[plane];
            this.kernels.scaled(window.pixels, window.offset + (3 * window.stride) + (3 << this.pixelShift), window.stride, this.filter, fractionX, stepX, fractionY, stepY, width, height, this.picture.planes[plane], Vp9Frame.ORIGIN + (y * targetStride) + (x << this.pixelShift), targetStride, average);
        }
    }

    /**
     * startX and startY of the specification: the position in the reference frame, in units of 1/16 pixels.
     *
     * @param position Position in the plane in pixels.
     * @param shift {@link #shiftX} or {@link #shiftY}.
     */
    private static int scale(int position, int shift, int mv, int scale) {
        // The fraction of the position is the one of the luma position, also for chroma
        int fraction = scale(16 * (position << shift), scale) & 15;
        return (scale(position, scale) << 4) + scale(mv, scale) + fraction;
    }

    private static int scale(int value, int scale) {
        return (int) (((long) value * scale) >> 14);
    }

}
