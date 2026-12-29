package de.keksuccino.persephone.media.subtitle.raster;

import org.jetbrains.annotations.NotNull;
import java.util.Arrays;

/**
 * How much of every pixel of a rectangle is covered by something, from 0 to 255. The rectangle can be anywhere on the canvas, also outside of it. Gets reused, so its memory only grows.
 */
public final class Mask {

    /** Nothing that belongs on a screen is larger than this. */
    static final long MAX_PIXELS = 1L << 26;

    /** How many bytes there are at least after the last row, so loops can work with many pixels at once and read a bit too far. */
    static final int SPARE_BYTES = 32;

    private static final byte[] NOTHING = new byte[SPARE_BYTES];

    int x;
    int y;
    int width;
    int height;
    /**
     * Always a multiple of 8, and the bytes between the width and the stride are always 0. That's why everything can work with 8 pixels at once, also at the edges. {@link #getStride()} promises this
     * to others too.
     */
    int stride;
    byte[] data = NOTHING;
    /** Goes up with every change of the pixels, so {@link Canvas} can tell that a mask still looks the same without comparing them. */
    int version;

    /**
     * Makes the mask empty, but keeps its memory.
     */
    public void clear() {
        this.x = 0;
        this.y = 0;
        this.width = 0;
        this.height = 0;
        this.stride = 0;
        this.version++;
    }

    /**
     * Gives the mask a new rectangle with nothing in it.
     */
    public void reset(int x, int y, int width, int height) {
        this.resize(x, y, width, height);
        Arrays.fill(this.data, 0, this.stride * this.height, (byte) 0);
    }

    /**
     * Gives the mask a new rectangle. Its pixels are leftovers, so the caller has to write all of them, including the ones between the width and the stride.
     */
    void resize(int x, int y, int width, int height) {
        this.x = x;
        this.y = y;
        this.width = Math.max(0, width);
        this.height = Math.max(0, height);
        this.stride = (this.width + 7) & ~7;
        int size = Math.addExact(Math.multiplyExact(this.stride, this.height), SPARE_BYTES);
        if (this.data.length < size) this.data = new byte[size];
        this.version++;
    }

    /**
     * Adds empty pixels at the sides.
     */
    void grow(int left, int top, int right, int bottom) {
        byte[] source = this.data;
        int sourceStride = this.stride;
        int copiedWidth = this.width;
        int copiedHeight = this.height;
        this.resize(this.x - left, this.y - top, this.width + left + right, this.height + top + bottom);
        // Rows only move to higher positions, so starting with the last one never overwrites one that is still needed
        for (int row = copiedHeight - 1; row >= 0; row--) {
            int target = (top + row) * this.stride;
            System.arraycopy(source, row * sourceStride, this.data, target + left, copiedWidth);
            Arrays.fill(this.data, target, target + left, (byte) 0);
            Arrays.fill(this.data, target + left + copiedWidth, target + this.stride, (byte) 0);
        }
        Arrays.fill(this.data, 0, top * this.stride, (byte) 0);
        Arrays.fill(this.data, (top + copiedHeight) * this.stride, this.height * this.stride, (byte) 0);
    }

    /**
     * Makes this mask an exact copy of another one.
     */
    public void copyFrom(@NotNull Mask other) {
        this.resize(other.x, other.y, other.width, other.height);
        System.arraycopy(other.data, 0, this.data, 0, this.stride * this.height);
    }

    /**
     * Moves the rectangle by whole pixels, which costs nothing.
     */
    public void move(int offsetX, int offsetY) {
        this.x += offsetX;
        this.y += offsetY;
    }

    /**
     * If the rectangle has no pixels at all. A mask with pixels isn't empty, also if all of them are 0.
     */
    public boolean isEmpty() {
        return (this.width == 0) || (this.height == 0);
    }

    public int getX() {
        return this.x;
    }

    public int getY() {
        return this.y;
    }

    public int getWidth() {
        return this.width;
    }

    public int getHeight() {
        return this.height;
    }

    /**
     * The coverage of a pixel of the canvas. 0 outside of the rectangle.
     */
    public int get(int x, int y) {
        int column = x - this.x;
        int row = y - this.y;
        if ((column < 0) || (row < 0) || (column >= this.width) || (row >= this.height)) return 0;
        return this.data[(row * this.stride) + column] & 0xFF;
    }

    /**
     * The coverage of all pixels row by row, for reading many of them. The first byte is the top left pixel, and the next row starts {@link #getStride()} bytes later. The numbers go from 0 to 255, so
     * read them with {@code data[i] & 0xFF}. There can be leftovers behind the last row.<br><br>
     *
     * It's not a copy, so nobody else is allowed to change it, and it can be another array after the next change of the mask.
     */
    public byte @NotNull [] getData() {
        return this.data;
    }

    /**
     * How many bytes the start of a row in {@link #getData()} is away from the start of the next one. It's at least the width, and always a multiple of 8. The bytes behind the width are always 0, so
     * every row can be read in steps of 8 pixels, also at its end.
     */
    public int getStride() {
        return this.stride;
    }

    /**
     * How many bytes of memory the pixels need, for caches.
     */
    public int getMemorySize() {
        return this.data.length;
    }

}
