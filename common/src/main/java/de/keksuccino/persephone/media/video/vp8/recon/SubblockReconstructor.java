package de.keksuccino.persephone.media.video.vp8.recon;

import de.keksuccino.persephone.media.video.decoder.pixel.IntraLanes;
import de.keksuccino.persephone.media.video.vp8.frame.DecodingFrame;
import de.keksuccino.persephone.media.video.vp8.frame.Vp8Frame;

/**
 * Reconstructs the luma subblocks of macroblocks with B_PRED (section 12.3 of RFC 6386): every subblock gets predicted from the finished pixels of the ones before it.
 */
final class SubblockReconstructor {

    private static final int LEFT_OF_FRAME = (DecodingFrame.LEFT_OF_FRAME & 0xFF) * 0x01010101;

    private SubblockReconstructor() {
    }

    /**
     * @param position Index of the modes, see {@link de.keksuccino.persephone.media.video.vp8.parse.MacroblockCommands}.
     * @param hasCoefficients If the macroblock has coefficients. Not all of its blocks need to have some.
     * @return Index of the first int after the luma coefficients.
     */
    static int reconstruct(ReconstructionContext context, int[] data, int position, boolean hasCoefficients, int mbRow, int mbCol) {
        MacroblockResidual residual = context.residual;
        byte[] pixels = context.picture.planes[0];
        int stride = context.picture.strides[0];
        int offset = Vp8Frame.ORIGIN + (((mbRow * stride) + mbCol) << 4);
        byte[] aboveLine = context.frame.aboveLines[0];
        int aboveOffset = context.frame.aboveOffset(0, mbRow) + (mbCol << 4);
        // All subblocks at the right edge use the pixels from the macroblock above and to the right, because the ones next to them don't exist yet
        int aboveRight = IntraLanes.getInt(aboveLine, aboveOffset + 16);
        long modes = (data[position] & 0xFFFFFFFFL) | ((long) data[position + 1] << 32);
        position += 2;
        int blocks = 0;
        if (hasCoefficients) {
            blocks = data[position++];
            residual.start(blocks);
        }
        byte[] above = aboveLine;
        for (int y = 0; y < 4; y++) {
            for (int x = 0; x < 4; x++) {
                int target = offset + (x * 4);
                int aboveTarget = aboveOffset + (x * 4);
                int corner = above[aboveTarget - 1] & 0xFF;
                int left = LEFT_OF_FRAME;
                if ((mbCol | x) != 0) {
                    left = IntraLanes.getColumn4(pixels, target - 1, stride);
                } else if (y > 0) {
                    corner = LEFT_OF_FRAME & 0xFF;
                }
                int right = (x == 3) ? aboveRight : IntraLanes.getInt(above, aboveTarget + 4);
                SubblockPredictor.predict((int) modes & 15, IntraLanes.getInt(above, aboveTarget), right, left, corner, pixels, target, stride);
                if ((blocks & 1) != 0) position = residual.addBlock(data, position, 0, pixels, target, stride);
                modes >>>= 4;
                blocks >>>= 1;
            }
            offset += stride * 4;
            above = pixels;
            aboveOffset = offset - stride;
        }
        return position;
    }

}
