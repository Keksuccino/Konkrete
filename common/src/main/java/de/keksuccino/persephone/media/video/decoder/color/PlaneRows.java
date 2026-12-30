package de.keksuccino.persephone.media.video.decoder.color;

import de.keksuccino.persephone.media.util.ByteAccess;
import de.keksuccino.persephone.media.video.container.ChromaPosition;
import de.keksuccino.persephone.media.video.decoder.DecodedPicture;
import de.keksuccino.persephone.media.video.decoder.VideoColors;
import de.keksuccino.persephone.media.video.decoder.frame.PixelFormat;
import de.keksuccino.persephone.media.video.decoder.frame.VideoFrame;
import org.jetbrains.annotations.NotNull;

/**
 * Reads the rows of a picture, with one value of every plane for every pixel. If the chroma planes are smaller, their pixels get mixed (bilinear filter). A GPU does the same when it reads a texture between two
 * pixels, see {@link VideoColors#findChromaPosition()}.
 */
final class PlaneRows {

    /** Chroma values are this much larger than the ones of the plane, so that mixing them is exact. */
    static final int CHROMA_SCALE = 16;

    private final VideoFrame frame;
    private final PixelFormat format;
    private final int width;
    private final int chromaWidth;
    private final int chromaHeight;
    /** Twice the distance from a luma pixel to its chroma pixel, 0 or 1. */
    private final int offsetX;
    private final int offsetY;
    /** Two rows of a chroma plane mixed together, 4 times larger. The first and the last pixel are there twice, so there is always a neighbor to mix with. */
    private final int[] mixedRow;

    /**
     * @param frame Has the pixels of the picture, either its own frame or a copy with film grain.
     */
    PlaneRows(@NotNull DecodedPicture picture, @NotNull VideoFrame frame) {
        this.frame = frame;
        this.format = frame.format;
        this.width = picture.width;
        this.chromaWidth = this.format.planeWidth(1, picture.width);
        this.chromaHeight = this.format.planeHeight(1, picture.height);
        ChromaPosition position = picture.colors.findChromaPosition();
        this.offsetX = Math.round(position.x * 2.0F);
        this.offsetY = Math.round(position.y * 2.0F);
        this.mixedRow = new int[this.chromaWidth + 2];
    }

    void readLuma(int y, int @NotNull [] target) {
        byte[] pixels = this.frame.planes[0];
        int row = VideoFrame.ORIGIN + (y * this.frame.strides[0]);
        if (this.format.pixelShift() == 0) {
            for (int x = 0; x < this.width; x++) target[x] = pixels[row + x] & 0xFF;
        } else {
            for (int x = 0; x < this.width; x++) target[x] = (short) ByteAccess.SHORTS.get(pixels, row + (2 * x));
        }
    }

    /**
     * The values are {@link #CHROMA_SCALE} times larger than normal.
     */
    void readChroma(int plane, int y, int @NotNull [] target) {
        int[] row = this.mixedRow;
        if (this.format.chromaShiftY() == 0) {
            this.mixRows(plane, y, y, 0);
        } else {
            // In quarters of a chroma pixel
            int position = (2 * y) - this.offsetY;
            int upper = position >> 2;
            this.mixRows(plane, Math.max(0, upper), Math.min(this.chromaHeight - 1, upper + 1), position & 3);
        }
        int width = this.width;
        if (this.format.chromaShiftX() == 0) {
            for (int x = 0; x < width; x++) target[x] = row[x + 1] * 4;
            return;
        }
        // Even pixels are between the chroma pixels i - 1 and i, or exactly at i, and odd ones between i and i + 1
        int side = this.offsetX;
        for (int i = 0; i < (width >> 1); i++) {
            int middle = row[i + 1];
            target[2 * i] = (middle * (4 - side)) + (row[i] * side);
            target[(2 * i) + 1] = (middle * (2 + side)) + (row[i + 2] * (2 - side));
        }
        if ((width & 1) != 0) target[width - 1] = (row[this.chromaWidth] * (4 - side)) + (row[this.chromaWidth - 1] * side);
    }

    private void mixRows(int plane, int upper, int lower, int lowerWeight) {
        byte[] pixels = this.frame.planes[plane];
        int[] target = this.mixedRow;
        int upperRow = VideoFrame.ORIGIN + (upper * this.frame.strides[plane]);
        int lowerRow = VideoFrame.ORIGIN + (lower * this.frame.strides[plane]);
        int upperWeight = 4 - lowerWeight;
        int count = this.chromaWidth;
        if (this.format.pixelShift() == 0) {
            for (int x = 0; x < count; x++) target[x + 1] = ((pixels[upperRow + x] & 0xFF) * upperWeight) + ((pixels[lowerRow + x] & 0xFF) * lowerWeight);
        } else {
            for (int x = 0; x < count; x++) {
                target[x + 1] = ((short) ByteAccess.SHORTS.get(pixels, upperRow + (2 * x)) * upperWeight) + ((short) ByteAccess.SHORTS.get(pixels, lowerRow + (2 * x)) * lowerWeight);
            }
        }
        target[0] = target[1];
        target[count + 1] = target[count];
    }

}
