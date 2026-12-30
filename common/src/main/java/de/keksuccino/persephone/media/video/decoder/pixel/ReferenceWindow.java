package de.keksuccino.persephone.media.video.decoder.pixel;

import java.util.Arrays;

/**
 * The part of a reference frame that a prediction reads. Reference frames have no border, but motion vectors can point far outside of them, where the specification repeats the pixels at the edge. So
 * areas inside of the frame get read directly, and all others from a copy with repeated edges.<br><br>
 *
 * Every thread needs its own object. When a thread is done with a frame, it has to set {@link #pixels} to NULL, because the object would keep the memory of the frame alive otherwise.
 */
public final class ReferenceWindow {

    /** The largest area is the one of a block with 128x128 pixels from a reference frame with twice the size of the current frame. */
    private static final int MAX_SIZE = (2 * 128) + 8;
    /** Pixels behind every row of the copy, because filters read 8 pixels at once and only use the ones they need. */
    private static final int COPY_PADDING = 24;
    /** Filters can also read a few pixels in front of the first row. */
    private static final int COPY_START = 8;

    /** The array with the pixels of the area. Never write into it, because it can be the one of the reference frame. */
    public byte[] pixels;
    /** Distance between two rows in {@link #pixels}, in bytes. */
    public int stride;
    /** Index of the first pixel of the area in {@link #pixels}. */
    public int offset;
    /** Turns a number of pixels into a number of bytes. */
    private final int pixelShift;
    /** Distance between two rows in {@link #copy}, in bytes. */
    private final int copyStride;
    private final byte[] copy;

    /**
     * @param pixelShift {@link de.keksuccino.persephone.media.video.decoder.frame.PixelFormat#pixelShift()} of the reference frames: 0 for one byte per pixel, 1 for two.
     */
    public ReferenceWindow(int pixelShift) {
        this.pixelShift = pixelShift;
        this.copyStride = (MAX_SIZE + COPY_PADDING) << pixelShift;
        this.copy = new byte[(COPY_START << pixelShift) + (this.copyStride * MAX_SIZE)];
    }

    /**
     * If all pixels of an area exist, so it can be read directly. The parameters are the ones of {@link #select}.
     */
    public static boolean isInside(int lastX, int lastY, int x, int y, int width, int height) {
        return (x >= 0) && (y >= 0) && ((x + width - 1) <= lastX) && ((y + height - 1) <= lastY);
    }

    /**
     * Makes an area of a plane available. Afterwards, {@link #pixels}, {@link #stride} and {@link #offset} tell where it is, until the next call.<br>
     * <b>Only read these pixels.</b> If the area is inside of the frame, they are the ones of the reference frame itself, which other threads and later frames need too.<br>
     * All positions and sizes count pixels, only the origin and the stride count bytes.
     *
     * @param origin Index of the first pixel of the plane.
     * @param lastX Position of the last column of the plane that exists. The pixels after it are copies of it.
     * @param lastY Position of the last row of the plane that exists.
     * @param x Position of the area, can be anywhere.
     * @param y Position of the area, can be anywhere.
     * @param width Up to 264, including the additional pixels that filters read.
     * @param height Up to 264, including the additional pixels that filters read.
     */
    public void select(byte[] plane, int origin, int planeStride, int lastX, int lastY, int x, int y, int width, int height) {
        if (isInside(lastX, lastY, x, y, width, height)) {
            this.pixels = plane;
            this.stride = planeStride;
            this.offset = origin + (y * planeStride) + (x << this.pixelShift);
        } else {
            this.copyWithEdges(plane, origin, planeStride, lastX, lastY, x, y, width, height);
        }
    }

    private void copyWithEdges(byte[] plane, int origin, int planeStride, int lastX, int lastY, int x, int y, int width, int height) {
        byte[] copy = this.copy;
        int shift = this.pixelShift;
        int copyStride = this.copyStride;
        this.pixels = copy;
        this.stride = copyStride;
        this.offset = COPY_START << shift;
        int left = Math.max(0, Math.min(width, -x));
        int right = Math.max(0, Math.min(width, x + width - 1 - lastX));
        // Not above 0 if the whole area is on the left or on the right of the frame. Tiny frames can have pixels missing on both sides.
        int middle = width - left - right;
        int previousRow = -1;
        int target = COPY_START << shift;
        for (int i = 0; i < height; i++) {
            int row = Math.max(0, Math.min(lastY, y + i));
            if (row == previousRow) {
                System.arraycopy(copy, target - copyStride, copy, target, width << shift);
            } else {
                int start = origin + (row * planeStride);
                if (middle > 0) System.arraycopy(plane, start + ((x + left) << shift), copy, target + (left << shift), middle << shift);
                if (left > 0) repeat(plane, start, copy, target, left, shift);
                if (right > 0) repeat(plane, start + (lastX << shift), copy, target + ((width - right) << shift), right, shift);
                previousRow = row;
            }
            target += copyStride;
        }
    }

    /** Writes the pixel at {@code position} several times into the target. */
    private static void repeat(byte[] plane, int position, byte[] target, int start, int count, int pixelShift) {
        if (pixelShift == 0) {
            Arrays.fill(target, start, start + count, plane[position]);
            return;
        }
        byte low = plane[position];
        byte high = plane[position + 1];
        for (int i = start; i < (start + (count * 2)); i += 2) {
            target[i] = low;
            target[i + 1] = high;
        }
    }

}
