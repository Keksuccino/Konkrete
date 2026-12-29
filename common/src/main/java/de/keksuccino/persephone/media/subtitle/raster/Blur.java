package de.keksuccino.persephone.media.subtitle.raster;

import de.keksuccino.persephone.media.util.ByteAccess;
import org.jetbrains.annotations.NotNull;
import java.util.Arrays;

/**
 * Blurs masks. Keeps memory for its calculations, so use one object for everything that happens on the same thread.<br><br>
 *
 * The gaussian blur first scales the height down, then it does everything for the width row by row, then the filter for the height, and scales the height up again at the end. See {@link BlurKernel} for the reason. That way, only the first and
 * the last step have to touch all pixels, and the strength of the blur doesn't matter much for the time.
 */
public final class Blur {

    /** The standard deviation of the gaussian blur in pixels for {@code \blur1}: 2 / sqrt(ln(256)). */
    public static final double DEVIATION_PER_BLUR = 2.0 / Math.sqrt(Math.log(256.0));

    /** Blurs with a smaller variance than this in both directions aren't visible. */
    private static final double MIN_VARIANCE = 0.001;
    /** Empty rows above and below the pixels of a plane, so filters don't need special cases for the edges. A filter can start one radius outside of the image, and reaches one radius farther from there. */
    private static final int MARGIN = 2 * BlurKernel.MAX_RADIUS;
    /** The same for single rows. The filters work with up to 8 pixels at once, so they read and write a bit behind the end. */
    private static final int ROW_MARGIN = MARGIN + 6;
    /** Every pixel of a plane has 16 bits. */
    private static final int PIXEL_BYTES = 2;

    private final BlurKernel horizontal = new BlurKernel();
    private final BlurKernel vertical = new BlurKernel();
    /** The planes with the pixels of the current and the next step. */
    private byte[] plane = new byte[0];
    private byte[] nextPlane = new byte[0];
    /** The same for the steps that only need one row. */
    private byte[] row = new byte[0];
    private byte[] nextRow = new byte[0];
    /** For every group of 4 pixels the weighted sum of the last row, and the sums of the last two rows. */
    private long[] boxRow = new long[0];
    private long[] boxRows = new long[0];

    /**
     * Applies a gaussian blur. The mask grows, so the soft edge fits into it. It stays sharp if nobody could see the blur, which means a deviation of less than about 0.03 pixels in both directions,
     * or if the result would have more than 67108864 pixels (8192 x 8192).
     *
     * @param deviationX The standard deviation in pixels, which is the blur of the script times its scale times {@link #DEVIATION_PER_BLUR}. X and Y can be different, also 0.
     */
    public void gaussian(@NotNull Mask mask, double deviationX, double deviationY) {
        double varianceX = deviationX * deviationX;
        double varianceY = deviationY * deviationY;
        if (mask.isEmpty() || !((varianceX > MIN_VARIANCE) || (varianceY > MIN_VARIANCE))) return;
        this.horizontal.set(varianceX);
        this.vertical.set(varianceY);
        int width = mask.width;
        int height = mask.height;
        int blurredWidth = this.horizontal.getBlurredSize(width);
        int blurredHeight = this.vertical.getBlurredSize(height);
        if (((long) blurredWidth * blurredHeight) > Mask.MAX_PIXELS) return;
        int left = this.horizontal.getPadding();
        int top = this.vertical.getPadding();
        mask.grow(left, top, blurredWidth - width - left, blurredHeight - height - top);

        int stride = mask.stride * PIXEL_BYTES;
        int rows = this.vertical.getMaxRows(height) + (2 * MARGIN);
        int size = stride * rows;
        if (this.plane.length < size) {
            this.plane = new byte[size];
            this.nextPlane = new byte[size];
        }
        int rowSize = (Math.max(mask.stride, this.horizontal.getMaxRows(width)) + (3 * ROW_MARGIN)) * PIXEL_BYTES;
        if (this.row.length < rowSize) {
            this.row = new byte[rowSize];
            this.nextRow = new byte[rowSize];
        }

        int source = (top * mask.stride) + left;
        if (this.vertical.level == 0) {
            for (int y = 0; y < height; y++) {
                BlurRows.unpack(mask.data, source + (y * mask.stride), this.row, ROW_MARGIN * PIXEL_BYTES, width);
                this.blurRow(width, blurredWidth, (MARGIN + y) * stride, stride);
            }
        } else {
            int alignedWidth = (width + 7) & ~7;
            height = this.shrinkHeight(mask, source, stride, alignedWidth, height);
            for (int y = 0; y < height; y++) {
                System.arraycopy(this.plane, (MARGIN + y) * stride, this.row, ROW_MARGIN * PIXEL_BYTES, alignedWidth * PIXEL_BYTES);
                this.blurRow(width, blurredWidth, (MARGIN + y) * stride, stride);
            }
        }
        this.clearMargins(this.plane, stride, height);
        this.blurHeight(mask, stride, height);
    }

    /**
     * Scales the height down and stores the result in {@link #plane}.
     *
     * @param width A multiple of 8.
     * @return The new height.
     */
    private int shrinkHeight(Mask mask, int source, int stride, int width, int height) {
        height = (height + 5) >> 1;
        for (int y = 0; y < height; y++) BlurRows.shrinkMask(mask.data, source + (((2 * y) - 4) * mask.stride), mask.stride, this.plane, (MARGIN + y) * stride, width);
        for (int level = 1; level < this.vertical.level; level++) {
            this.clearMargins(this.plane, stride, height);
            height = (height + 5) >> 1;
            for (int y = 0; y < height; y++) BlurRows.shrinkRows(this.plane, (MARGIN + (2 * y) - 4) * stride, stride, this.nextPlane, (MARGIN + y) * stride, width);
            this.swapPlanes();
        }
        return height;
    }

    /**
     * Does everything for the width of the row in {@link #row}, and writes it into the plane.
     */
    private void blurRow(int width, int blurredWidth, int target, int stride) {
        int start = ROW_MARGIN * PIXEL_BYTES;
        for (int level = 0; level < this.horizontal.level; level++) {
            this.clearEnds(width);
            width = (width + 5) >> 1;
            BlurRows.shrinkRow(this.row, start, this.nextRow, start, width);
            this.swapRows();
        }
        this.clearEnds(width);
        int radius = this.horizontal.radius;
        width += 2 * radius;
        // The last step writes into the plane
        int level = this.horizontal.level;
        BlurRows.filter(this.row, start - (radius * PIXEL_BYTES), PIXEL_BYTES, this.horizontal, (level == 0) ? this.plane : this.nextRow, (level == 0) ? target : start, width);
        while (level > 0) {
            this.swapRows();
            this.clearEnds(width);
            level--;
            if (level == 0) {
                width = blurredWidth;
                BlurRows.expandRow(this.row, start + ((this.horizontal.getCut() / 2) * PIXEL_BYTES), this.plane, target, width);
            } else {
                width = (2 * width) + 4;
                BlurRows.expandRow(this.row, start, this.nextRow, start, width);
            }
        }
        Arrays.fill(this.plane, target + (width * PIXEL_BYTES), target + stride, (byte) 0);
    }

    /**
     * Applies the filter for the height, scales it up again, and writes everything into the mask.
     */
    private void blurHeight(Mask mask, int stride, int height) {
        // All rows are as long as the ones of the mask, with empty pixels at the end
        int width = mask.stride;
        int radius = this.vertical.radius;
        height += 2 * radius;
        if (this.vertical.level == 0) {
            for (int y = 0; y < height; y++) {
                BlurRows.filter(this.plane, (MARGIN + y - radius) * stride, stride, this.vertical, this.row, 0, width);
                BlurRows.pack(this.row, 0, mask.data, y * mask.stride, width, y);
            }
            return;
        }
        for (int y = 0; y < height; y++) BlurRows.filter(this.plane, (MARGIN + y - radius) * stride, stride, this.vertical, this.nextPlane, (MARGIN + y) * stride, width);
        this.swapPlanes();
        for (int level = 1; level < this.vertical.level; level++) {
            this.clearMargins(this.plane, stride, height);
            for (int y = 0; y < (height + 2); y++) BlurRows.expandRows(this.plane, (MARGIN + y - 2) * stride, stride, this.nextPlane, (MARGIN + (2 * y)) * stride, stride, width);
            height = (2 * height) + 4;
            this.swapPlanes();
        }
        this.clearMargins(this.plane, stride, height);
        int first = MARGIN + (this.vertical.getCut() / 2) - 2;
        for (int y = 0; y < (mask.height / 2); y++) BlurRows.expandToMask(this.plane, (first + y) * stride, stride, mask.data, 2 * y * mask.stride, mask.stride, width);
    }

    private void clearMargins(byte[] plane, int stride, int height) {
        Arrays.fill(plane, 0, MARGIN * stride, (byte) 0);
        Arrays.fill(plane, (MARGIN + height) * stride, ((2 * MARGIN) + height) * stride, (byte) 0);
    }

    private void clearEnds(int width) {
        Arrays.fill(this.row, 0, ROW_MARGIN * PIXEL_BYTES, (byte) 0);
        Arrays.fill(this.row, (ROW_MARGIN + width) * PIXEL_BYTES, Math.min(this.row.length, (ROW_MARGIN + width + ROW_MARGIN) * PIXEL_BYTES), (byte) 0);
    }

    private void swapPlanes() {
        byte[] plane = this.plane;
        this.plane = this.nextPlane;
        this.nextPlane = plane;
    }

    private void swapRows() {
        byte[] row = this.row;
        this.row = this.nextRow;
        this.nextRow = row;
    }

    /**
     * Applies the small blur of {@code \be}: every pixel becomes the average of the 3x3 pixels around it, with the weights 1, 2, 1 in both directions. The mask grows.
     *
     * @param times How often that happens.
     */
    public void box(@NotNull Mask mask, int times) {
        if (mask.isEmpty() || (times <= 0)) return;
        // The blurred edge moves inwards after a while because everything gets rounded down, so it never needs more space than that
        int padding = (times <= 3) ? times : ((times <= 7) ? 4 : 5);
        mask.grow(padding, padding, padding, padding);
        int size = mask.stride / 4;
        if (this.boxRow.length < size) {
            this.boxRow = new long[size];
            this.boxRows = new long[size];
        }
        int end = mask.stride * mask.height;
        if (times > 1) {
            // All steps except for the last one only have 64 levels of coverage. That loses the faintest pixels, which is a part of how this effect looks.
            for (int i = 0; i < end; i += 8) {
                long pixels = (long) ByteAccess.LONGS.get(mask.data, i);
                pixels = ((pixels >>> 1) & 0x7F7F7F7F7F7F7F7FL) + 0x0101010101010101L;
                ByteAccess.LONGS.set(mask.data, i, (pixels >>> 1) & 0x7F7F7F7F7F7F7F7FL);
            }
            for (int i = 1; i < times; i++) this.boxStep(mask);
            for (int i = 0; i < end; i++) {
                int value = mask.data[i];
                mask.data[i] = (byte) ((value << 2) - ((value > 32) ? 1 : 0));
            }
        }
        this.boxStep(mask);
    }

    private void boxStep(Mask mask) {
        Arrays.fill(this.boxRow, 0, mask.stride / 4, 0L);
        Arrays.fill(this.boxRows, 0, mask.stride / 4, 0L);
        for (int y = 0; y <= mask.height; y++) this.boxRow(mask.data, y * mask.stride, mask.stride, y < mask.height);
    }

    /**
     * Adds a row to the sums and writes the row above it.
     *
     * @param inside False for the row below the last one, which counts as empty.
     */
    private void boxRow(byte[] data, int position, int stride, boolean inside) {
        long[] lastRow = this.boxRow;
        long[] lastRows = this.boxRows;
        for (int x = 0; x < stride; x += 8) {
            long pixels = inside ? (long) ByteAccess.LONGS.get(data, position + x) : 0L;
            long before = (inside && (x > 0)) ? (long) ByteAccess.LONGS.get(data, position + x - 1) : (pixels << 8);
            long after = (inside && ((x + 8) < stride)) ? (long) ByteAccess.LONGS.get(data, position + x + 1) : (pixels >>> 8);
            int index = x >> 2;
            long even = (before & PixelLanes.LOW_BYTES) + ((pixels & PixelLanes.LOW_BYTES) << 1) + (after & PixelLanes.LOW_BYTES);
            long odd = ((before >>> 8) & PixelLanes.LOW_BYTES) + (((pixels >>> 8) & PixelLanes.LOW_BYTES) << 1) + ((after >>> 8) & PixelLanes.LOW_BYTES);
            long evenRows = lastRow[index] + even;
            long oddRows = lastRow[index + 1] + odd;
            if (position > 0) {
                long result = (((lastRows[index] + evenRows) >>> 4) & PixelLanes.LOW_BYTES) | (((lastRows[index + 1] + oddRows) << 4) & ~PixelLanes.LOW_BYTES);
                ByteAccess.LONGS.set(data, position + x - stride, result);
            }
            lastRow[index] = even;
            lastRow[index + 1] = odd;
            lastRows[index] = evenRows;
            lastRows[index + 1] = oddRows;
        }
    }

    /**
     * How far {@link #gaussian} makes something visible outside of its shape, in pixels. Everything that is farther away from the canvas than this doesn't have to be drawn.
     *
     * @param deviation The standard deviation in pixels.
     */
    public static int getPadding(double deviation) {
        double variance = deviation * deviation;
        if (!(variance > MIN_VARIANCE)) return 0;
        BlurKernel kernel = new BlurKernel();
        kernel.setSize(variance);
        return kernel.getPadding();
    }

}
