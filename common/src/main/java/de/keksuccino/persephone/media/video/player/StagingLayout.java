package de.keksuccino.persephone.media.video.player;

import de.keksuccino.persephone.media.video.decoder.DecodedPicture;
import de.keksuccino.persephone.media.video.decoder.frame.PixelFormat;
import de.keksuccino.persephone.media.video.decoder.frame.VideoFrame;
import de.keksuccino.persephone.media.video.decoder.grain.FilmGrainSynthesizer;
import org.jetbrains.annotations.NotNull;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;

/**
 * Where the YUV planes of a picture are in a {@link VideoStagingBuffer}, and how their pixels get there. The planes come one after the other, and every one starts at a multiple of 256 bytes. The rows of a plane
 * have up to 3 unused bytes at their end, so that all of them start at a multiple of 4 bytes. Pixels with more than 8 bits are {@link HalfFloatPixels}.<br>
 * If the picture has film grain, the pixels get it on the way. So the picture doesn't need any other memory for that.
 *
 * @param width Size of the picture in luma pixels.
 */
record StagingLayout(@NotNull PixelFormat format, int width, int height) {

    /** Where planes start. GPUs copy fastest from aligned offsets. */
    private static final int PLANE_ALIGNMENT = 256;

    @NotNull
    static StagingLayout of(@NotNull DecodedPicture picture) {
        return new StagingLayout(picture.frame.format, picture.width, picture.height);
    }

    /**
     * Bytes that all planes need together.
     */
    int getSize() {
        return this.getOffset(this.format.numPlanes());
    }

    /**
     * Where a plane starts, in bytes. The offset of the plane after the last one is the size.
     */
    int getOffset(int plane) {
        int offset = 0;
        for (int i = 0; i < plane; i++) offset += ((this.getRowBytes(i) * this.getHeight(i)) + PLANE_ALIGNMENT - 1) & -PLANE_ALIGNMENT;
        return offset;
    }

    /**
     * The distance between the starts of two rows.
     */
    int getRowBytes(int plane) {
        return ((this.getWidth(plane) << this.format.pixelShift()) + 3) & -4;
    }

    int getWidth(int plane) {
        return this.format.planeWidth(plane, this.width);
    }

    int getHeight(int plane) {
        return this.format.planeHeight(plane, this.height);
    }

    /**
     * Writes a picture with this layout into the memory. Takes much longer if the picture has film grain, 1 to 3 ms for 1920x1080 pixels.
     *
     * @param memory Has the byte order of the computer.
     * @param synthesizer Only gets used for pictures with film grain. Always pass the same one, so it doesn't have to allocate its memory again.
     */
    void write(@NotNull DecodedPicture picture, @NotNull ByteBuffer memory, @NotNull FilmGrainSynthesizer synthesizer) {
        boolean grain = picture.grain != null;
        if (grain) synthesizer.prepare(picture);
        int planes = this.format.numPlanes();
        for (int plane = 0; plane < planes; plane++) {
            if (!grain || !synthesizer.hasGrain(plane)) this.copyPlane(picture.frame, plane, memory);
        }
        if (!grain) return;
        this.writeGrainPlanes(picture.frame, 0, 0, memory, synthesizer);
        // Doing both chroma planes together is faster, see the synthesizer
        if (planes > 1) this.writeGrainPlanes(picture.frame, 1, 2, memory, synthesizer);
    }

    private void copyPlane(VideoFrame frame, int plane, ByteBuffer memory) {
        byte[] pixels = frame.planes[plane];
        int planeWidth = this.getWidth(plane);
        int rowBytes = this.getRowBytes(plane);
        int target = this.getOffset(plane);
        int source = VideoFrame.ORIGIN;
        for (int y = 0; y < this.getHeight(plane); y++, target += rowBytes, source += frame.strides[plane]) {
            if (this.format.bitDepth() == 8) {
                memory.put(target, pixels, source, planeWidth);
            } else {
                HalfFloatPixels.copyRow(this.format.bitDepth(), pixels, source, memory, target, planeWidth);
            }
        }
    }

    private void writeGrainPlanes(VideoFrame frame, int firstPlane, int lastPlane, ByteBuffer memory, FilmGrainSynthesizer synthesizer) {
        IntBuffer target = memory.asIntBuffer();
        int ints = this.getRowBytes(firstPlane) >> 2;
        // Only 10-bit pixels can turn into half floats on the way, because all they need is an addition
        int bias = (this.format.bitDepth() == 10) ? HalfFloatPixels.PAIR_BIAS_10_BIT : 0;
        for (int y = 0; y < this.getHeight(firstPlane); y++) {
            for (int plane = firstPlane; plane <= lastPlane; plane++) {
                if (!synthesizer.hasGrain(plane)) continue;
                int[] row = synthesizer.createRow(frame, plane, y, bias);
                if (this.format.bitDepth() == 12) HalfFloatPixels.convertPairs12Bit(row, ints);
                target.put((this.getOffset(plane) >> 2) + (y * ints), row, 0, ints);
            }
        }
    }

}
