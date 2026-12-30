package de.keksuccino.persephone.media.video.player;

import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.textures.GpuTexture;
import de.keksuccino.persephone.media.video.decoder.DecodedPicture;
import de.keksuccino.persephone.media.video.decoder.VideoColors;
import de.keksuccino.persephone.media.video.decoder.frame.PixelFormat;
import de.keksuccino.persephone.media.video.decoder.grain.FilmGrainSynthesizer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Memory for one picture. Normally, it has the YUV planes of the picture, see {@link StagingLayout}. Only if the GPU can't convert them, it has one plane with RGBA pixels instead, see {@link #writeConverted}.<br>
 * The thread of the video player writes most pictures, and only sometimes the render thread does, see {@link VideoTexture#uploadStaged(DecodedPicture)}.
 */
final class VideoStagingBuffer extends StagingBuffer {

    private static final int RGBA_BYTES = 4;

    @Nullable
    private StagingLayout layout;
    @Nullable
    private VideoColors colors;
    /** If the picture is there as RGBA pixels. */
    private boolean converted;

    /**
     * Creates a mapped buffer with the given number of bytes, see {@link #getRequiredSize(DecodedPicture, boolean)}.
     */
    VideoStagingBuffer(@NotNull String label, int size) {
        super(label, size);
    }

    /**
     * @param converted True for {@link #writeConverted}, false for {@link #write}.
     */
    static int getRequiredSize(@NotNull DecodedPicture picture, boolean converted) {
        return converted ? (picture.width * picture.height * RGBA_BYTES) : StagingLayout.of(picture).getSize();
    }

    /**
     * Copies the pixels of a picture into the buffer and adds its film grain, on any thread. The buffer has to be mapped, and must have exactly the size the picture needs.
     *
     * @param synthesizer See {@link StagingLayout#write}.
     */
    void write(@NotNull DecodedPicture picture, @NotNull FilmGrainSynthesizer synthesizer) {
        this.start(picture, false);
        this.layout.write(picture, this.getMemory(), synthesizer);
    }

    /**
     * Copies RGBA pixels into the buffer instead of the planes. Everything else is the same as in {@link #write}.
     *
     * @param pixels {@code 0xAABBGGRR}, row by row from the top. The array can be larger than the picture.
     */
    void writeConverted(@NotNull DecodedPicture picture, int @NotNull [] pixels) {
        this.start(picture, true);
        this.getMemory().asIntBuffer().put(0, pixels, 0, picture.width * picture.height);
    }

    private void start(DecodedPicture picture, boolean converted) {
        this.layout = StagingLayout.of(picture);
        this.colors = picture.colors;
        this.converted = converted;
    }

    /**
     * Tells the GPU to copy a plane into a texture of the same size. The buffer must not be mapped.
     */
    void copyPlane(@NotNull CommandEncoder encoder, int plane, @NotNull GpuTexture texture) {
        int planeWidth = this.getPlaneWidth(plane);
        int planeHeight = this.getPlaneHeight(plane);
        int rowBytes = this.converted ? (planeWidth * RGBA_BYTES) : this.layout.getRowBytes(plane);
        GpuBufferSlice slice = this.slice(this.converted ? 0 : this.layout.getOffset(plane), (long) rowBytes * planeHeight);
        encoder.copyBufferToTexture(slice, 0, 0, rowBytes / texture.getFormat().blockSize(), planeHeight, texture, 0, 0, planeWidth, planeHeight, 0, 0);
    }

    int getPlaneWidth(int plane) {
        return this.layout.getWidth(plane);
    }

    int getPlaneHeight(int plane) {
        return this.layout.getHeight(plane);
    }

    int getWidth() {
        return this.layout.width();
    }

    int getHeight() {
        return this.layout.height();
    }

    @NotNull
    VideoColors getColors() {
        return this.colors;
    }

    /**
     * The format of the pixels in the video, also if they are converted already.
     */
    @NotNull
    PixelFormat getFormat() {
        return this.layout.format();
    }

    boolean isConverted() {
        return this.converted;
    }

}
