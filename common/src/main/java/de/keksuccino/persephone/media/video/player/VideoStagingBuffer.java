package de.keksuccino.persephone.media.video.player;

import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.textures.GpuTexture;
import de.keksuccino.persephone.media.video.decoder.DecodedPicture;
import de.keksuccino.persephone.media.video.decoder.VideoColors;
import de.keksuccino.persephone.media.video.decoder.frame.VideoFrame;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.nio.ByteBuffer;

/**
 * Memory for one picture. The planes come one after the other, and every one starts at a multiple of 256 bytes. Inside of a plane, there are no gaps between the rows. Monochrome pictures have one
 * plane, all others have three. Normally, the thread of the video player copies the pixels with {@link #write(DecodedPicture)}, and only sometimes the render thread, see
 * {@link VideoTexture#uploadStaged()}.
 */
final class VideoStagingBuffer extends StagingBuffer {

    /** Where planes start. GPUs copy fastest from aligned offsets. */
    private static final int PLANE_ALIGNMENT = 256;

    private int width;
    private int height;
    @Nullable
    private VideoColors colors;

    /**
     * Creates a mapped buffer with the given number of bytes, see {@link #getRequiredSize(DecodedPicture)}.
     */
    VideoStagingBuffer(@NotNull String label, int size) {
        super(label, size);
    }

    static int getRequiredSize(@NotNull DecodedPicture picture) {
        int size = align(picture.width * picture.height);
        if (!picture.colors.monochrome()) size += 2 * align(chromaSize(picture.width) * chromaSize(picture.height));
        return size;
    }

    private static int align(int offset) {
        return (offset + PLANE_ALIGNMENT - 1) & -PLANE_ALIGNMENT;
    }

    static int chromaSize(int lumaSize) {
        return (lumaSize + 1) >> 1;
    }

    /**
     * Copies the pixels of a picture into the buffer, on any thread. The buffer has to be mapped, and must have exactly the size the picture needs.
     */
    void write(@NotNull DecodedPicture picture) {
        ByteBuffer memory = this.getMemory();
        this.width = picture.width;
        this.height = picture.height;
        this.colors = picture.colors;
        int planes = picture.colors.monochrome() ? 1 : 3;
        for (int plane = 0; plane < planes; plane++) {
            byte[] pixels = picture.frame.planes[plane];
            int stride = picture.frame.strides[plane];
            int planeWidth = this.getPlaneWidth(plane);
            int planeHeight = this.getPlaneHeight(plane);
            int target = this.getPlaneOffset(plane);
            for (int y = 0; y < planeHeight; y++) {
                memory.put(target + (y * planeWidth), pixels, VideoFrame.ORIGIN + (y * stride), planeWidth);
            }
        }
    }

    /**
     * Tells the GPU to copy a plane into a texture of the same size. The buffer must not be mapped.
     */
    void copyPlane(@NotNull CommandEncoder encoder, int plane, @NotNull GpuTexture texture) {
        int planeWidth = this.getPlaneWidth(plane);
        int planeHeight = this.getPlaneHeight(plane);
        GpuBufferSlice slice = this.slice(this.getPlaneOffset(plane), (long) planeWidth * planeHeight);
        encoder.copyBufferToTexture(slice, 0, 0, planeWidth, planeHeight, texture, 0, 0, planeWidth, planeHeight, 0, 0);
    }

    private int getPlaneOffset(int plane) {
        if (plane == 0) return 0;
        return align(this.width * this.height) + ((plane - 1) * align(chromaSize(this.width) * chromaSize(this.height)));
    }

    int getPlaneWidth(int plane) {
        return (plane == 0) ? this.width : chromaSize(this.width);
    }

    int getPlaneHeight(int plane) {
        return (plane == 0) ? this.height : chromaSize(this.height);
    }

    int getWidth() {
        return this.width;
    }

    int getHeight() {
        return this.height;
    }

    @NotNull
    VideoColors getColors() {
        return this.colors;
    }

}
