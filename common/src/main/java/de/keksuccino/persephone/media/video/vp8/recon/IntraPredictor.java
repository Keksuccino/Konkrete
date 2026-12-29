package de.keksuccino.persephone.media.video.vp8.recon;

import de.keksuccino.persephone.media.video.decoder.pixel.BasicIntraPredictor;
import de.keksuccino.persephone.media.video.vp8.Vp8Constants;
import de.keksuccino.persephone.media.video.vp8.frame.DecodingFrame;
import de.keksuccino.persephone.media.video.vp8.frame.Vp8Frame;
import de.keksuccino.persephone.media.video.vpx.TrueMotionPredictor;
import java.util.Arrays;

/**
 * Intra prediction of whole macroblocks (sections 12.2 and 12.3 of RFC 6386). The subblocks of macroblocks with B_PRED are the job of the {@link SubblockReconstructor}.
 */
final class IntraPredictor {

    /** The pixels on the left of the frame. */
    private static final byte[] LEFT_OF_FRAME = new byte[16];

    static {
        Arrays.fill(LEFT_OF_FRAME, DecodingFrame.LEFT_OF_FRAME);
    }

    private IntraPredictor() {
    }

    static void predictLuma(ReconstructionContext context, int mode, int mbRow, int mbCol) {
        predict(context, mode, 0, 16, mbRow, mbCol);
    }

    static void predictChroma(ReconstructionContext context, int mode, int mbRow, int mbCol) {
        predict(context, mode, 1, 8, mbRow, mbCol);
        predict(context, mode, 2, 8, mbRow, mbCol);
    }

    private static void predict(ReconstructionContext context, int mode, int plane, int size, int mbRow, int mbCol) {
        Vp8Frame picture = context.picture;
        byte[] pixels = picture.planes[plane];
        int stride = picture.strides[plane];
        int offset = Vp8Frame.ORIGIN + (((mbRow * stride) + mbCol) * size);
        byte[] above = context.frame.aboveLines[plane];
        int aboveOffset = context.frame.aboveOffset(plane, mbRow) + (mbCol * size);
        boolean haveLeft = mbCol > 0;
        byte[] left = haveLeft ? pixels : LEFT_OF_FRAME;
        int leftOffset = haveLeft ? (offset - 1) : 0;
        int leftStep = haveLeft ? stride : 1;
        switch (mode) {
            // The only mode that ignores the pixels outside of the frame
            case Vp8Constants.DC_PRED -> BasicIntraPredictor.fill(pixels, offset, stride, size, size, BasicIntraPredictor.dc(size, size, above, aboveOffset, left, leftOffset, leftStep, mbRow > 0, haveLeft));
            case Vp8Constants.V_PRED -> BasicIntraPredictor.vertical(pixels, offset, stride, size, size, above, aboveOffset);
            case Vp8Constants.H_PRED -> BasicIntraPredictor.horizontal(pixels, offset, stride, size, size, left, leftOffset, leftStep);
            default -> TrueMotionPredictor.predict(pixels, offset, stride, size, size, above, aboveOffset, left, leftOffset, leftStep, above[aboveOffset - 1] & 0xFF);
        }
    }

}
