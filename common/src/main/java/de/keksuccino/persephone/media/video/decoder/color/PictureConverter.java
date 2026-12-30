package de.keksuccino.persephone.media.video.decoder.color;

import de.keksuccino.persephone.media.video.decoder.DecodedPicture;
import de.keksuccino.persephone.media.video.decoder.VideoColors;
import de.keksuccino.persephone.media.video.decoder.YuvMatrix;
import de.keksuccino.persephone.media.video.decoder.frame.FramePool;
import de.keksuccino.persephone.media.video.decoder.frame.PixelFormat;
import de.keksuccino.persephone.media.video.decoder.frame.VideoFrame;
import de.keksuccino.persephone.media.video.decoder.grain.FilmGrainSynthesizer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.stream.IntStream;

/**
 * Turns whole pictures into RGB on the CPU, with the same colors as the shader of the video player, and with their film grain. Creating one takes a few milliseconds for some videos, so use the same one for all pictures
 * with the same colors. Only one thread can use it at a time.
 */
public final class PictureConverter {

    /** Threads take this many rows at once. */
    private static final int BAND_HEIGHT = 64;

    private final VideoColors colors;
    private final PixelFormat format;
    private final int width;
    private final int height;
    private final RowConverter rows;
    /** For pictures with film grain, NULL before the first one. */
    @Nullable
    private FilmGrainSynthesizer synthesizer;
    /** Has a single frame, for the copy of a picture that gets the film grain. */
    @Nullable
    private FramePool<VideoFrame> grainFrames;

    /**
     * @param picture The converter works for all pictures that {@link #fits} says yes to.
     */
    public PictureConverter(@NotNull DecodedPicture picture) {
        this.colors = picture.colors;
        this.format = picture.frame.format;
        this.width = picture.width;
        this.height = picture.height;
        float[] matrix = YuvMatrix.create(this.colors, this.format.bitDepth(), this.width, this.height);
        LightMapping mapping = LightMapping.create(this.colors);
        this.rows = (mapping == null) ? new MatrixRowConverter(matrix, this.format.maxValue(), this.format.bitDepth() > 8) : new LightRowConverter(mapping, matrix, this.format.maxValue());
    }

    public boolean fits(@NotNull DecodedPicture picture) {
        return (picture.width == this.width) && (picture.height == this.height) && picture.frame.format.equals(this.format) && picture.colors.equals(this.colors);
    }

    /**
     * Large pictures get converted by several threads. The method returns when all of them are done.
     *
     * @param pixels Gets the pixels as {@code 0xAARRGGBB}, row by row from the top. All of them are opaque.
     */
    public void convert(@NotNull DecodedPicture picture, int @NotNull [] pixels) {
        if (picture.grain == null) {
            this.convert(picture, picture.frame, pixels);
            return;
        }
        // Reading a pixel can need the chroma pixels of two rows, so it's much easier if all of them have their grain already
        VideoFrame frame = this.addGrain(picture);
        this.convert(picture, frame, pixels);
        frame.release();
    }

    private VideoFrame addGrain(DecodedPicture picture) {
        if ((this.synthesizer == null) || (this.grainFrames == null)) {
            this.synthesizer = new FilmGrainSynthesizer();
            this.grainFrames = new FramePool<>(VideoFrame::new, 16);
        }
        VideoFrame frame = this.grainFrames.acquire(picture.width, picture.height, this.format);
        this.synthesizer.prepare(picture);
        for (int plane = 0; plane < frame.numPlanes; plane++) this.synthesizer.writePlane(picture, plane, frame.planes[plane], VideoFrame.ORIGIN, frame.strides[plane]);
        return frame;
    }

    private void convert(DecodedPicture picture, VideoFrame frame, int[] pixels) {
        int bands = (picture.height + BAND_HEIGHT - 1) / BAND_HEIGHT;
        IntStream.range(0, bands).parallel().forEach(band -> this.convertBand(picture, frame, band * BAND_HEIGHT, pixels));
    }

    private void convertBand(DecodedPicture picture, VideoFrame frame, int start, int[] pixels) {
        int width = picture.width;
        PlaneRows planes = new PlaneRows(picture, frame);
        int[] luma = new int[width];
        int[] u = new int[width];
        int[] v = new int[width];
        int end = Math.min(picture.height, start + BAND_HEIGHT);
        for (int y = start; y < end; y++) {
            planes.readLuma(y, luma);
            if (frame.numPlanes > 1) {
                planes.readChroma(1, y, u);
                planes.readChroma(2, y, v);
            }
            this.rows.convert(luma, u, v, y, pixels, y * width, width);
        }
    }

}
