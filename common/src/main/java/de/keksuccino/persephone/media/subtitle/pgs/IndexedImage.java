package de.keksuccino.persephone.media.subtitle.pgs;

import org.jetbrains.annotations.NotNull;
import java.util.List;

/**
 * A decoded image. Its pixels are numbers of a palette, so it stays the same when only the colors change.
 */
final class IndexedImage {

    /** For pixels that are missing in broken images. This entry of the palette is always transparent in valid tracks. */
    private static final int TRANSPARENT = 0xFF;
    /** Larger images aren't possible on a disc. */
    private static final int MAX_PIXELS = 4096 * 4096;
    /** The two bytes that end a row. */
    private static final int ROW_END_SIZE = 2;
    /** This many empty rows split an image into independent parts. The distance between two lines of text is much smaller. */
    private static final int MIN_GAP = 64;

    final GraphicsObject object;
    final int width;
    final int height;
    /** Row by row without gaps. Can be longer than needed. */
    final byte[] pixels;
    /** Which entries of the palette the image uses. */
    private final boolean[] used = new boolean[256];

    /**
     * Decodes an image. Broken data never fails, it only gives an image that isn't complete.
     *
     * @param memory Gets used for the pixels if it's large enough.
     */
    IndexedImage(@NotNull GraphicsObject object, byte @NotNull [] memory) {
        this.object = object;
        this.width = object.width;
        // Every row but the last one needs its end, so a small amount of data can't make large images
        int rows = Math.min(object.height, (object.end - object.offset) / ROW_END_SIZE + 1);
        this.height = ((long) this.width * rows <= MAX_PIXELS) ? rows : 0;
        int size = this.width * this.height;
        this.pixels = (memory.length >= size) ? memory : new byte[size];
        this.decode();
    }

    /**
     * The codes of the run length encoding, with the length L and the color C:
     * <pre>
     * CCCCCCCC                             one pixel, C isn't 0
     * 00000000 00000000                    end of the row
     * 00000000 00LLLLLL                    L pixels of the color 0
     * 00000000 01LLLLLL LLLLLLLL           L pixels of the color 0
     * 00000000 10LLLLLL CCCCCCCC           L pixels of the color C
     * 00000000 11LLLLLL LLLLLLLL CCCCCCCC  L pixels of the color C
     * </pre>
     * A code that goes over the end of its row gets cut off. A complete row doesn't need its end.
     */
    private void decode() {
        byte[] data = this.object.data;
        int position = this.object.offset;
        int end = this.object.end;
        int target = 0;
        for (int row = 0; row < this.height; row++) {
            int rowEnd = target + this.width;
            while (target < rowEnd && position < end) {
                int color = data[position++] & 0xFF;
                int length = 1;
                if (color == 0) {
                    if (position == end) break;
                    int code = data[position++] & 0xFF;
                    if (code == 0) break;
                    length = code & 0x3F;
                    if ((code & 0x40) != 0) {
                        if (position == end) break;
                        length = (length << 8) | (data[position++] & 0xFF);
                    }
                    if ((code & 0x80) != 0) {
                        if (position == end) break;
                        color = data[position++] & 0xFF;
                    }
                }
                target = this.fill(target, Math.min(length, rowEnd - target), color);
            }
            if (target < rowEnd) {
                target = this.fill(target, rowEnd - target, TRANSPARENT);
            } else if (end - position >= ROW_END_SIZE && data[position] == 0 && data[position + 1] == 0) {
                position += ROW_END_SIZE;
            }
        }
    }

    private int fill(int target, int length, int color) {
        if (length <= 0) return target;
        this.used[color] = true;
        int end = target + length;
        for (int i = target; i < end; i++) this.pixels[i] = (byte) color;
        return end;
    }

    /**
     * Adds everything visible of a part of the image as layers that are as small as possible. That's normally one, but an image can contain a sign at the top and text at the bottom, which are independent of each other. The part must
     * not go over the edges of the image.
     *
     * @param colors The colors of the palette. 0 is transparent.
     */
    void addLayers(@NotNull List<Layer> target, int sourceX, int sourceY, int x, int y, int width, int height, int @NotNull [] colors) {
        // The visible rectangle since the last large gap
        int left = width;
        int right = 0;
        int top = 0;
        int bottom = 0;
        for (int row = 0; row < height; row++) {
            int start = (sourceY + row) * this.width + sourceX;
            int first = 0;
            while (first < width && colors[this.pixels[start + first] & 0xFF] == 0) first++;
            if (first == width) continue;
            if (right == 0) {
                top = row;
            } else if (row - bottom >= MIN_GAP) {
                target.add(new Layer(this, sourceX + left, sourceY + top, x + left, y + top, right - left, bottom - top));
                left = width;
                right = 0;
                top = row;
            }
            left = Math.min(left, first);
            int end = width;
            while (end > right && colors[this.pixels[start + end - 1] & 0xFF] == 0) end--;
            right = Math.max(right, end);
            bottom = row + 1;
        }
        if (right > 0) target.add(new Layer(this, sourceX + left, sourceY + top, x + left, y + top, right - left, bottom - top));
    }

    /**
     * If the image looks the same with both palettes.
     */
    boolean isSame(int @NotNull [] colors, int @NotNull [] otherColors) {
        for (int i = 0; i < 256; i++) {
            if (this.used[i] && colors[i] != otherColors[i]) return false;
        }
        return true;
    }

}
