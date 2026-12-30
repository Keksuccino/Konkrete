package de.keksuccino.persephone.media.video.av1.filter;

import de.keksuccino.persephone.media.video.av1.frame.Av1Frame;
import de.keksuccino.persephone.media.video.av1.frame.DecodingFrame;
import de.keksuccino.persephone.media.video.av1.header.FrameHeader;
import org.jetbrains.annotations.NotNull;

/**
 * Super resolution (section 7.16 of the specification): stretches the rows of a frame to their final width. That's for frames that the encoder made smaller to save data, see
 * {@link de.keksuccino.persephone.media.video.av1.Av1Constants#SUPERRES_NUM}. This class knows which rows get stretched and by how much, and the {@link UpscaleKernels} calculate the pixels.<br><br>
 *
 * The object is only for frames with one bit depth. One object per thread, because it has scratch memory.
 */
public final class SuperResolution {

    private final UpscaleKernels kernels;

    /**
     * @param bitDepth Bits per pixel of all frames that the object gets used for.
     */
    public SuperResolution(int bitDepth) {
        this.kernels = (bitDepth == 8) ? new ByteUpscaleKernels() : new ShortUpscaleKernels(bitDepth);
    }

    /** Stretches all rows of a stripe in place, after CDEF. */
    public void upscaleStripe(@NotNull DecodingFrame frame, int stripe) {
        for (int plane = 0; plane < frame.sequence.numPlanes; plane++) {
            int shiftY = frame.picture.format.shiftY(plane);
            int startY = Math.max(0, ((64 * stripe) - 8) >> shiftY);
            int endY = Math.min((frame.header.frameHeight + shiftY) >> shiftY, ((64 * stripe) + 56) >> shiftY);
            byte[] pixels = frame.picture.planes[plane];
            int offset = Av1Frame.ORIGIN + (startY * frame.picture.strides[plane]);
            this.upscaleRows(frame, plane, pixels, offset, pixels, offset, endY - startY);
        }
    }

    /**
     * Stretches neighbor rows of a plane into another array, or in place. It reads the whole coded width of the source (miCols * 4 luma pixels), which can be a few pixels more than the width of the frame.
     *
     * @param source Has the same distance between two rows as the plane of the picture. The same goes for the target.
     */
    void upscaleRows(@NotNull DecodingFrame frame, int plane, byte @NotNull [] source, int sourceOffset, byte @NotNull [] target, int targetOffset, int rows) {
        FrameHeader header = frame.header;
        int shift = frame.picture.format.shiftX(plane);
        int stride = frame.picture.strides[plane];
        int codedWidth = (header.miCols >> shift) * 4;
        int width = (header.frameWidth + shift) >> shift;
        int upscaledWidth = (header.upscaledWidth + shift) >> shift;
        int step = ((width << 14) + (upscaledWidth / 2)) / upscaledWidth;
        int error = (upscaledWidth * step) - (width << 14);
        int position = ((-((upscaledWidth - width) << 13) + (upscaledWidth / 2)) / upscaledWidth) + 128 - (error / 2);
        position &= (1 << 14) - 1;
        this.kernels.upscale(source, sourceOffset, stride, target, targetOffset, stride, rows, codedWidth, upscaledWidth, position, step);
    }

}
