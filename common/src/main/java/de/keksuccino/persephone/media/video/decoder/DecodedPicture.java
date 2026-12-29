package de.keksuccino.persephone.media.video.decoder;

import de.keksuccino.persephone.media.video.decoder.frame.VideoFrame;
import org.jetbrains.annotations.NotNull;

/**
 * A finished picture of a video, with its pixels in YUV. {@link #toArgb()} turns them into RGB.<br><br>
 *
 * <b>{@link #release()} has to get called exactly once</b> as soon as nobody needs the pixels anymore, also for pictures that never get shown. The pixels stay valid until then, even if the decoder
 * gets reset or closed in the meantime.<br><br>
 *
 * <b>Never change the pixels.</b> They aren't a copy, the decoder still uses them for the next pictures of the video.
 */
public final class DecodedPicture {

    /** {@link #toArgb()} calculates with integers, this many of their bits are behind the decimal point. */
    private static final int FRACTION_BITS = 16;

    /**
     * The planes with 8-bit YUV 4:2:0 pixels, see {@link VideoFrame} for the memory layout and an example. Only for reading, because the decoder uses the same memory for the next pictures. Copy the
     * pixels to change something.
     */
    @NotNull
    public final VideoFrame frame;
    /** Width of the visible part in luma pixels. The chroma planes have half the size, rounded up. */
    public final int width;
    /** Height of the visible part in luma pixels. The chroma planes have half the size, rounded up. */
    public final int height;
    /** The timestamp that got passed to the decoder together with the data of the picture, in the same unit. */
    public final long timestamp;
    /** What the YUV pixels mean, for turning them into RGB. */
    @NotNull
    public final VideoColors colors;

    /**
     * Only for decoders.
     *
     * @param frame The picture takes over one reference to it.
     */
    public DecodedPicture(@NotNull VideoFrame frame, int width, int height, long timestamp, @NotNull VideoColors colors) {
        this.frame = frame;
        this.width = width;
        this.height = height;
        this.timestamp = timestamp;
        this.colors = colors;
    }

    /**
     * Converts the picture to RGB, for saving or showing it like any other image. That takes a while for large pictures, so it's not made for every picture of a video that plays. Only works before
     * {@link #release()}, but the result is a copy that can be used after it.
     *
     * @return The pixels as {@code 0xAARRGGBB}, row by row from the top. All of them are opaque.
     */
    public int @NotNull [] toArgb() {
        int[] matrix = new int[YuvMatrix.VALUES];
        float[] exactMatrix = YuvMatrix.create(this.colors, this.height);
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
            int lumaRow = VideoFrame.ORIGIN + (y * this.frame.strides[0]);
            int chromaRow = VideoFrame.ORIGIN + ((y >> 1) * this.frame.strides[1]);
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

    /**
     * Gives the pixels back to the decoder, which uses the memory for other pictures. Nobody may use them afterwards. Works on any thread, also after the decoder got closed.<br><br>
     *
     * Has to get called exactly once for every picture. Without it, the decoder has to allocate several megabytes for every new picture. Calling it twice is worse: the decoder can still need the
     * frame, and loses it with the second call. Then other pictures get broken, or there is an {@link IllegalStateException} somewhere else.<br><br>
     *
     * If something else needs the pixels for longer, it can call {@link VideoFrame#retain()} on the {@link #frame} before this method, and {@link VideoFrame#release()} when it's done.
     */
    public void release() {
        this.frame.release();
    }

}
