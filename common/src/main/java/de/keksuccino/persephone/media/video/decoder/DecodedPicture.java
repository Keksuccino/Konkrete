package de.keksuccino.persephone.media.video.decoder;

import de.keksuccino.persephone.media.video.decoder.color.PictureConverter;
import de.keksuccino.persephone.media.video.decoder.frame.PixelFormat;
import de.keksuccino.persephone.media.video.decoder.frame.VideoFrame;
import de.keksuccino.persephone.media.video.decoder.grain.FilmGrainParams;
import de.keksuccino.persephone.media.video.decoder.grain.FilmGrainSynthesizer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A finished picture of a video, with its pixels in YUV. {@link #toArgb()} turns them into RGB, and {@link #copyPlane} returns them as they are.<br><br>
 *
 * <b>{@link #release()} has to get called exactly once</b> as soon as nobody needs the pixels anymore, also for pictures that never get shown. The pixels stay valid until then, even if the decoder
 * gets reset or closed in the meantime.<br><br>
 *
 * <b>Never change the pixels.</b> They aren't a copy, the decoder still uses them for the next pictures of the video.
 */
public final class DecodedPicture {

    /**
     * The planes with the YUV pixels, see {@link VideoFrame} for the memory layout and an example. Only for reading, because the decoder uses the same memory for the next pictures. Copy the pixels to change
     * something.<br>
     * <b>They don't have the film grain of the picture yet</b>, if there is some, see {@link #grain}.
     */
    @NotNull
    public final VideoFrame frame;
    /** Width of the visible part in luma pixels. The chroma planes can be smaller, see {@link de.keksuccino.persephone.media.video.decoder.frame.PixelFormat}. */
    public final int width;
    /** Height of the visible part in luma pixels. The chroma planes can be smaller, see {@link de.keksuccino.persephone.media.video.decoder.frame.PixelFormat}. */
    public final int height;
    /** The timestamp that got passed to the decoder together with the data of the picture, in the same unit. */
    public final long timestamp;
    /** What the YUV pixels mean, for turning them into RGB. */
    @NotNull
    public final VideoColors colors;
    /**
     * The film grain that belongs to the picture, or NULL if there is none. Some AV1 videos of films have it: the encoder removed the noise of the film, and only describes how it looks. The picture has to get
     * shown with similar noise, but the {@link #frame} doesn't have it, because the decoder still needs the pixels without it. Adding it takes some time and memory, so that only happens for pictures that
     * somebody really looks at. {@link #toArgb()} and {@link #copyPlane} do it on their own, with exactly the same noise every time.<br>
     * The object never changes and doesn't belong to the {@link #frame}, so it can be used longer than the picture.
     */
    @Nullable
    public final FilmGrainParams grain;

    /**
     * Only for decoders.
     *
     * @param frame The picture takes over one reference to it.
     */
    public DecodedPicture(@NotNull VideoFrame frame, int width, int height, long timestamp, @NotNull VideoColors colors, @Nullable FilmGrainParams grain) {
        this.frame = frame;
        this.width = width;
        this.height = height;
        this.timestamp = timestamp;
        this.colors = colors;
        this.grain = grain;
    }

    /**
     * Converts the picture to RGB for a normal screen (sRGB), for saving or showing it like any other image. The colors are the same as in the video player, also for HDR videos. That takes a while for large pictures,
     * so it's not made for every picture of a video that plays. Only works before {@link #release()}, but the result is a copy that can be used after it.
     *
     * @return The pixels as {@code 0xAARRGGBB}, row by row from the top. All of them are opaque.
     */
    public int @NotNull [] toArgb() {
        int[] pixels = new int[this.width * this.height];
        new PictureConverter(this).convert(this, pixels);
        return pixels;
    }

    /**
     * Copies a plane with the YUV pixels, like they should get shown. So unlike in the {@link #frame}, the pixels have the film grain of the picture, if there is some. Only works before {@link #release()}, but the
     * result can be used after it.
     *
     * @param plane 0 for Y, 1 for U and 2 for V. Monochrome video only has the first one.
     * @return All rows of the plane from the top, without gaps between them. {@link PixelFormat} explains how large they are, and that pixels with more than 8 bits have two bytes.
     */
    public byte @NotNull [] copyPlane(int plane) {
        PixelFormat format = this.frame.format;
        int rowBytes = format.planeWidth(plane, this.width) << format.pixelShift();
        byte[] pixels = new byte[rowBytes * format.planeHeight(plane, this.height)];
        if (this.grain != null) {
            FilmGrainSynthesizer synthesizer = new FilmGrainSynthesizer();
            synthesizer.prepare(this);
            synthesizer.writePlane(this, plane, pixels, 0, rowBytes);
        } else {
            for (int start = 0, row = VideoFrame.ORIGIN; start < pixels.length; start += rowBytes, row += this.frame.strides[plane]) System.arraycopy(this.frame.planes[plane], row, pixels, start, rowBytes);
        }
        return pixels;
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
