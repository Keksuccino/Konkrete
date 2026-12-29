package de.keksuccino.persephone.media.subtitle.raster;

import de.keksuccino.persephone.media.video.decoder.pixel.ByteAccess;
import org.jetbrains.annotations.NotNull;

/**
 * Combines and moves masks.
 */
public final class MaskOperations {

    private MaskOperations() {
    }

    /**
     * Adds a mask to another one, for the glyphs of a line. Sums above 255 become 255. The rectangle of the target stays the same, everything outside of it gets ignored.
     *
     * @param offsetX Moves the source before it gets added.
     */
    public static void add(@NotNull Mask target, @NotNull Mask source, int offsetX, int offsetY) {
        combine(target, source, offsetX, offsetY, false);
    }

    /**
     * Removes the inside of a shape from its border: pixels that are covered more by the inside than by the border become 0, all others lose half of what the inside covers. That's how ASS hides the border behind text that isn't
     * opaque, without a visible gap between both.
     */
    public static void subtract(@NotNull Mask border, @NotNull Mask inside) {
        combine(border, inside, 0, 0, true);
    }

    /**
     * Changes all pixels of a mask that are inside of another one.
     */
    private static void combine(Mask target, Mask source, int offsetX, int offsetY, boolean subtract) {
        int x = source.x + offsetX;
        int y = source.y + offsetY;
        int left = Math.max(target.x, x);
        int top = Math.max(target.y, y);
        int right = Math.min(target.x + target.width, x + source.width);
        int bottom = Math.min(target.y + target.height, y + source.height);
        target.version++;
        if (left >= right) return;
        for (int row = top; row < bottom; row++) {
            combineRow(target.data, ((row - target.y) * target.stride) + left - target.x, source.data, ((row - y) * source.stride) + left - x, right - left, subtract);
        }
    }

    private static void combineRow(byte[] targets, int target, byte[] sources, int source, int width, boolean subtract) {
        for (int x = 0; x < width; x += 8) {
            long before = (long) ByteAccess.LONGS.get(targets, target + x);
            long pixels = (long) ByteAccess.LONGS.get(sources, source + x);
            long result = subtract ? PixelLanes.subtractHalf(before, pixels) : PixelLanes.add(before, pixels);
            if ((x + 8) > width) {
                // The pixels behind the end stay the same
                long selection = (1L << ((width - x) << 3)) - 1L;
                result = (result & selection) | (before & ~selection);
            }
            ByteAccess.LONGS.set(targets, target + x, result);
        }
    }

    /**
     * Moves a mask by a fraction of a pixel, for shadows. That makes it a tiny bit softer.
     *
     * @param x In 1/64 pixels. Can also be negative or more than a pixel.
     */
    public static void shift(@NotNull Mask mask, int x, int y) {
        mask.move(x >> 6, y >> 6);
        int fractionX = x & 63;
        int fractionY = y & 63;
        if (mask.isEmpty() || ((fractionX | fractionY) == 0)) return;
        mask.grow(0, 0, (fractionX != 0) ? 1 : 0, (fractionY != 0) ? 1 : 0);
        byte[] data = mask.data;
        int stride = mask.stride;
        // Every pixel gives a part of itself to the next one. Going backwards leaves the pixels alone that are still needed.
        if (fractionX != 0) {
            for (int position = (mask.height * stride) - 8; position >= 0; position -= 8) {
                long pixels = (long) ByteAccess.LONGS.get(data, position);
                // At the start of a row, this reads the last pixel of the row above, which is always the empty one that got added
                long previous = (position > 0) ? (long) ByteAccess.LONGS.get(data, position - 1) : (pixels << 8);
                ByteAccess.LONGS.set(data, position, pixels - PixelLanes.scale(pixels, fractionX) + PixelLanes.scale(previous, fractionX));
            }
        }
        if (fractionY != 0) {
            for (int position = (mask.height * stride) - 8; position >= 0; position -= 8) {
                long pixels = (long) ByteAccess.LONGS.get(data, position);
                long previous = (position >= stride) ? (long) ByteAccess.LONGS.get(data, position - stride) : 0L;
                ByteAccess.LONGS.set(data, position, pixels - PixelLanes.scale(pixels, fractionY) + PixelLanes.scale(previous, fractionY));
            }
        }
    }

}
