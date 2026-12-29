package de.keksuccino.persephone.media.video.vp9.recon;

import de.keksuccino.persephone.media.video.decoder.pixel.BasicIntraPredictor;
import de.keksuccino.persephone.media.video.vp9.Vp9Constants;
import de.keksuccino.persephone.media.video.vp9.Vp9Tables;
import de.keksuccino.persephone.media.video.vp9.frame.Vp9Frame;
import de.keksuccino.persephone.media.video.vp9.header.FrameHeader;
import de.keksuccino.persephone.media.video.vp9.parse.BlockCommands;
import de.keksuccino.persephone.media.video.vpx.TrueMotionPredictor;
import java.util.Arrays;

/**
 * Reconstructs intra blocks: predicts every transform block (section 8.5.1 of the specification) and adds its residual. One object per thread, because it has scratch memory.
 */
final class IntraReconstructor {

    // What replaces pixels that don't exist
    private static final int MISSING_ABOVE = 127;
    private static final int MISSING_LEFT = 129;
    /** The modes that need the row above and the column on the left, one bit per mode. DC_PRED isn't in there, because it only uses the edges that exist. */
    private static final int NEEDS_ABOVE = (1 << Vp9Constants.V_PRED) | (1 << Vp9Constants.D45_PRED) | (1 << Vp9Constants.D135_PRED) | (1 << Vp9Constants.D117_PRED) | (1 << Vp9Constants.D153_PRED) | (1 << Vp9Constants.D63_PRED) | (1 << Vp9Constants.TM_PRED);
    private static final int NEEDS_LEFT = (1 << Vp9Constants.H_PRED) | (1 << Vp9Constants.D135_PRED) | (1 << Vp9Constants.D117_PRED) | (1 << Vp9Constants.D153_PRED) | (1 << Vp9Constants.D207_PRED) | (1 << Vp9Constants.TM_PRED);
    private static final int NEEDS_ABOVE_RIGHT = (1 << Vp9Constants.D45_PRED) | (1 << Vp9Constants.D63_PRED);

    private final DirectionalIntraPredictor directional = new DirectionalIntraPredictor();
    // Edges of blocks that don't have all of their neighbor pixels
    private final byte[] aboveScratch = new byte[32];
    private final byte[] leftScratch = new byte[32];

    /**
     * Reconstructs an intra block.
     *
     * @param position Index of the intra int of the block, see {@link BlockCommands}.
     * @return Index of the first int after the block.
     */
    int reconstruct(ReconstructionContext context, int[] commands, int position, int header, int miRow, int miCol) {
        int intra = commands[position++];
        boolean residual = (header & BlockCommands.HEADER_SKIP) == 0;
        // The number of transform blocks isn't needed, it follows from the sizes
        if (residual) position++;
        for (int plane = 0; plane < 3; plane++) {
            position = this.reconstructPlane(context, plane, commands, position, header, intra, residual, miRow, miCol);
        }
        return position;
    }

    private int reconstructPlane(ReconstructionContext context, int plane, int[] commands, int position, int header, int intra, boolean residual, int miRow, int miCol) {
        FrameHeader frameHeader = context.frame.header;
        byte[] pixels = context.picture.planes[plane];
        int stride = context.picture.strides[plane];
        int blockSize = header & BlockCommands.HEADER_SIZE_MASK;
        // Everything is in units of 4 pixels of the plane, and 8 luma pixels are 2 or 1 of them
        int shift = (plane == 0) ? 1 : 0;
        int startX4 = miCol << shift;
        int startY4 = miRow << shift;
        int width4 = Vp9Tables.BLOCK_WIDTH_8[blockSize] << shift;
        // Transform blocks that start outside of the frame don't exist
        int leftoverX4 = (frameHeader.miCols << shift) - startX4;
        int leftoverY4 = (frameHeader.miRows << shift) - startY4;
        int endX4 = Math.min(width4, leftoverX4);
        int endY4 = Math.min(Vp9Tables.BLOCK_HEIGHT_8[blockSize] << shift, leftoverY4);
        int txSize = (header >> ((plane == 0) ? BlockCommands.HEADER_TX_SIZE_SHIFT : BlockCommands.HEADER_CHROMA_TX_SIZE_SHIFT)) & 3;
        int step = 1 << txSize;
        int mode = (intra >> BlockCommands.INTRA_CHROMA_MODE_SHIFT) & BlockCommands.INTRA_MODE_MASK;
        boolean leftExists = miCol > context.tileMiColStart;
        for (int y4 = 0; y4 < endY4; y4 += step) {
            byte[] above = pixels;
            int offset = Vp9Frame.ORIGIN + ((startY4 + y4) * 4 * stride) + (startX4 * 4);
            int aboveOffset = offset - stride;
            boolean haveAbove = (miRow > 0) || (y4 > 0);
            if (haveAbove && (y4 == 0) && (miRow == context.superblockMiRow)) {
                // The loop filter may already have changed the superblock above
                above = context.frame.bottomLines[plane];
                aboveOffset = context.frame.bottomLineOffset(plane, (miRow >> 3) - 1) + (startX4 * 4);
            }
            for (int x4 = 0; x4 < endX4; x4 += step, offset += 4 * step, aboveOffset += 4 * step) {
                if (plane == 0) mode = (intra >> (BlockCommands.INTRA_MODE_BITS * (((y4 & 1) * 2) + (x4 & 1)))) & BlockCommands.INTRA_MODE_MASK;
                // Only pixels above the block itself count as above right
                boolean haveAboveRight = (x4 + 1) < endX4;
                this.predict(pixels, offset, stride, 4 << txSize, mode, above, aboveOffset, haveAbove, leftExists || (x4 > 0), haveAboveRight, (leftoverX4 - x4) * 4, (leftoverY4 - y4) * 4);
                if (!residual) continue;
                int command = commands[position++];
                int count = command & BlockCommands.TX_COUNT_MASK;
                if (count > 0) {
                    context.transform.add(commands, position, count, txSize, (command >> BlockCommands.TX_TYPE_SHIFT) & 3, frameHeader.lossless, pixels, offset, stride);
                    position += count;
                }
            }
        }
        return position;
    }

    /**
     * Predicts a transform block. The pixels on its left are always the ones in the picture.
     *
     * @param haveAboveRight Only matters for 4x4 pixels. Larger blocks never use pixels above right of them.
     * @param leftoverWidth Number of pixels up to the end of the frame, can be larger than the size.
     */
    private void predict(byte[] pixels, int offset, int stride, int size, int mode, byte[] above, int aboveOffset, boolean haveAbove, boolean haveLeft, boolean haveAboveRight, int leftoverWidth, int leftoverHeight) {
        byte[] left = pixels;
        int leftOffset = offset - 1;
        int leftStep = stride;
        int corner = MISSING_ABOVE;
        if (haveAbove) corner = haveLeft ? (above[aboveOffset - 1] & 255) : MISSING_LEFT;
        boolean needsAbove = ((NEEDS_ABOVE >> mode) & 1) != 0;
        boolean needsLeft = ((NEEDS_LEFT >> mode) & 1) != 0;
        if (mode == Vp9Constants.DC_PRED) {
            needsAbove = haveAbove;
            needsLeft = haveLeft;
        }
        // Only the modes that need them can miss the pixels above right
        boolean missesAboveRight = (size == 4) && !haveAboveRight && (((NEEDS_ABOVE_RIGHT >> mode) & 1) != 0);
        if (needsAbove && (!haveAbove || (leftoverWidth < size) || missesAboveRight)) {
            this.completeAbove(above, aboveOffset, haveAbove, size, Math.min(size, leftoverWidth));
            above = this.aboveScratch;
            aboveOffset = 0;
        }
        if (needsLeft && (!haveLeft || (leftoverHeight < size))) {
            this.completeLeft(left, leftOffset, stride, haveLeft, size, Math.min(size, leftoverHeight));
            left = this.leftScratch;
            leftOffset = 0;
            leftStep = 1;
        }
        switch (mode) {
            case Vp9Constants.DC_PRED -> BasicIntraPredictor.fill(pixels, offset, stride, size, size, BasicIntraPredictor.dc(size, size, above, aboveOffset, left, leftOffset, leftStep, haveAbove, haveLeft));
            case Vp9Constants.V_PRED -> BasicIntraPredictor.vertical(pixels, offset, stride, size, size, above, aboveOffset);
            case Vp9Constants.H_PRED -> BasicIntraPredictor.horizontal(pixels, offset, stride, size, size, left, leftOffset, leftStep);
            case Vp9Constants.TM_PRED -> TrueMotionPredictor.predict(pixels, offset, stride, size, size, above, aboveOffset, left, leftOffset, leftStep, corner);
            default -> this.directional.predict(pixels, offset, stride, size, mode, above, aboveOffset, left, leftOffset, leftStep, corner);
        }
    }

    /**
     * Writes the row above a block into the scratch edge, for 4x4 pixels together with the 4 pixels after it. Everything after the available pixels gets the value of the last one of them.
     */
    private void completeAbove(byte[] above, int aboveOffset, boolean haveAbove, int size, int available) {
        byte[] scratch = this.aboveScratch;
        int length = Math.max(size, 8);
        if (haveAbove) {
            System.arraycopy(above, aboveOffset, scratch, 0, available);
            Arrays.fill(scratch, available, length, above[aboveOffset + available - 1]);
        } else {
            Arrays.fill(scratch, 0, length, (byte) MISSING_ABOVE);
        }
    }

    private void completeLeft(byte[] left, int leftOffset, int stride, boolean haveLeft, int size, int available) {
        byte[] scratch = this.leftScratch;
        if (haveLeft) {
            for (int y = 0; y < size; y++) scratch[y] = left[leftOffset + (Math.min(y, available - 1) * stride)];
        } else {
            Arrays.fill(scratch, 0, size, (byte) MISSING_LEFT);
        }
    }

}
