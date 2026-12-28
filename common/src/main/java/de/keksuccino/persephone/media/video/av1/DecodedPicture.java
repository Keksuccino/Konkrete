package de.keksuccino.persephone.media.video.av1;

import de.keksuccino.persephone.media.video.av1.frame.Av1Frame;
import de.keksuccino.persephone.media.video.av1.header.SequenceHeader;
import org.jetbrains.annotations.NotNull;

/**
 * A finished picture of a video. The pixels stay valid until {@link #release()} gets called, which has to happen exactly once, because the memory gets reused.
 */
public final class DecodedPicture {

    /** {@link #toArgb()} calculates with integers, this many of their bits are behind the decimal point. */
    private static final int FRACTION_BITS = 16;

    /** The planes with 8-bit YUV 4:2:0 pixels, see {@link Av1Frame} for the memory layout. */
    @NotNull
    public final Av1Frame frame;
    /** Size of the visible part in luma pixels. The chroma planes have half the size, rounded up. */
    public final int width;
    public final int height;
    /** The timestamp that got passed to the decoder together with the data of the picture. */
    public final long timestamp;
    @NotNull
    public final SequenceHeader sequence;

    public DecodedPicture(@NotNull Av1Frame frame, int width, int height, long timestamp, @NotNull SequenceHeader sequence) {
        this.frame = frame;
        this.width = width;
        this.height = height;
        this.timestamp = timestamp;
        this.sequence = sequence;
    }

    /**
     * Converts the picture to RGB, for saving or showing it like any other image. That takes a while for large pictures, so it's not made for every picture of a video that plays.
     *
     * @return The pixels as {@code 0xAARRGGBB}, row by row from the top. All of them are opaque.
     */
    public int @NotNull [] toArgb() {
        int[] matrix = new int[YuvMatrix.VALUES];
        float[] exactMatrix = YuvMatrix.create(this.sequence, this.height);
        for (int i = 0; i < matrix.length; i++) {
            // The offsets are for colors from 0 to 1, but the pixels go from 0 to 255. Adding half a step rounds the results.
            boolean offset = (i & 3) == 3;
            matrix[i] = Math.round(exactMatrix[i] * (offset ? 255.0F : 1.0F) * (1 << FRACTION_BITS)) + (offset ? (1 << (FRACTION_BITS - 1)) : 0);
        }
        boolean monochrome = this.frame.numPlanes == 1;
        byte[] lumas = this.frame.planes[0];
        byte[] us = this.frame.planes[1];
        byte[] vs = this.frame.planes[2];
        int[] pixels = new int[this.width * this.height];
        int target = 0;
        for (int y = 0; y < this.height; y++) {
            int lumaRow = Av1Frame.ORIGIN + (y * this.frame.strides[0]);
            int chromaRow = Av1Frame.ORIGIN + ((y >> 1) * this.frame.strides[1]);
            for (int x = 0; x < this.width; x++) {
                int luma = lumas[lumaRow + x] & 0xFF;
                int u = monochrome ? 0 : (us[chromaRow + (x >> 1)] & 0xFF);
                int v = monochrome ? 0 : (vs[chromaRow + (x >> 1)] & 0xFF);
                pixels[target++] = 0xFF000000 | (convert(matrix, 0, luma, u, v) << 16) | (convert(matrix, 4, luma, u, v) << 8) | convert(matrix, 8, luma, u, v);
            }
        }
        return pixels;
    }

    private static int convert(int[] matrix, int row, int luma, int u, int v) {
        int value = ((matrix[row] * luma) + (matrix[row + 1] * u) + (matrix[row + 2] * v) + matrix[row + 3]) >> FRACTION_BITS;
        return Math.max(0, Math.min(255, value));
    }

    public void release() {
        this.frame.release();
    }

}
