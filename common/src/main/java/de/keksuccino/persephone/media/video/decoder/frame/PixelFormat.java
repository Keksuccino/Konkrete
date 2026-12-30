package de.keksuccino.persephone.media.video.decoder.frame;

/**
 * How the pixels of a frame are stored: how many bits they have, and how large the chroma planes are compared to the luma plane.<br><br>
 *
 * With 8 bits, every pixel is one unsigned byte. With more bits, every pixel has two bytes, the lower one first (little endian). They contain the plain number, so 0 to 1023 for 10 bits and 0 to 4095 for
 * 12 bits, and the unused upper bits are 0.<br><br>
 *
 * The chroma planes can have fewer pixels than the luma plane. A shift of 1 means half as many in that direction, rounded up:
 * <ul>
 *     <li>4:2:0: both shifts are 1. Nearly all videos use this.</li>
 *     <li>4:2:2: only {@code chromaShiftX} is 1.</li>
 *     <li>4:4:0: only {@code chromaShiftY} is 1.</li>
 *     <li>4:4:4: both are 0, so all planes have the same size.</li>
 * </ul>
 *
 * @param bitDepth Bits per pixel and plane: 8, 10 or 12.
 * @param numPlanes 1 for monochrome video, otherwise 3.
 * @param chromaShiftX How often the width of the luma plane gets halved for the chroma planes, 0 or 1. Always 1 for monochrome video.
 * @param chromaShiftY The same for the height.
 */
public record PixelFormat(int bitDepth, int numPlanes, int chromaShiftX, int chromaShiftY) {

    /** 4:2:0 with 8 bits, the format of nearly all videos. */
    public static final PixelFormat YUV_420_8 = new PixelFormat(8, 3, 1, 1);
    /** Only luma with 8 bits. */
    public static final PixelFormat MONOCHROME_8 = new PixelFormat(8, 1, 1, 1);

    /**
     * How often the number of pixels gets doubled to get the number of bytes: 0 for one byte per pixel, and 1 for two. So the pixel {@code x} of a row starts {@code x << pixelShift()} bytes behind the start of
     * the row.
     */
    public int pixelShift() {
        return (this.bitDepth > 8) ? 1 : 0;
    }

    /**
     * The largest value that a pixel can have, for example 255 with 8 bits.
     */
    public int maxValue() {
        return (1 << this.bitDepth) - 1;
    }

    /**
     * How often the width of the luma plane gets halved for a plane. 0 for luma itself.
     */
    public int shiftX(int plane) {
        return (plane == 0) ? 0 : this.chromaShiftX;
    }

    /**
     * How often the height of the luma plane gets halved for a plane. 0 for luma itself.
     */
    public int shiftY(int plane) {
        return (plane == 0) ? 0 : this.chromaShiftY;
    }

    /**
     * The width of a plane of a picture, in pixels.
     *
     * @param width The width of the picture.
     */
    public int planeWidth(int plane, int width) {
        int shift = this.shiftX(plane);
        return (width + shift) >> shift;
    }

    /**
     * The height of a plane of a picture, in pixels.
     *
     * @param height The height of the picture.
     */
    public int planeHeight(int plane, int height) {
        int shift = this.shiftY(plane);
        return (height + shift) >> shift;
    }

}
