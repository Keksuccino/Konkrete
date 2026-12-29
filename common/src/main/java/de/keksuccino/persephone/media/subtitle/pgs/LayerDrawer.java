package de.keksuccino.persephone.media.subtitle.pgs;

import org.jetbrains.annotations.NotNull;
import java.util.Arrays;

/**
 * Draws a {@link LayerGroup} in the size that it has on the canvas.<br><br>
 *
 * Every row of the frame first gets its colors, then it gets scaled horizontally, and the finished rows of the target are weighted sums of the scaled ones. All of that happens with premultiplied alpha. Otherwise the invisible color
 * of transparent pixels would become visible around the text.
 */
final class LayerDrawer {

    /** Rows between both steps have this many bits behind the point. */
    private static final int ROW_BITS = 6;
    private static final int ROW_SHIFT = FilterAxis.WEIGHT_BITS - ROW_BITS;
    private static final int COLUMN_SHIFT = FilterAxis.WEIGHT_BITS + ROW_BITS;

    private final FilterAxis horizontal = new FilterAxis();
    private final FilterAxis vertical = new FilterAxis();
    /** A row of the frame, only the part that belongs to the group. */
    private int[] sourceRow = new int[0];
    /** The same row with red and blue, and with green and alpha, each pair as two numbers with 32 bits. */
    private long[] redBlue = new long[0];
    private long[] greenAlpha = new long[0];
    /** The last horizontally scaled rows. Row n is at n modulo their count. Each one has all red values first, then all green, blue and alpha ones, so the JVM can calculate with several at once. */
    private int[][] rows = new int[0][];
    /** Which row of the source is there. */
    private int[] rowNumbers = new int[0];
    private boolean[] rowsVisible = new boolean[0];
    /** The finished channels of a target row, in the same order. */
    private int[] channels = new int[0];

    /**
     * @param pixels Gets the image row by row without gaps, in the format of {@link de.keksuccino.persephone.media.subtitle.SubtitleImage}.
     */
    void draw(@NotNull LayerGroup group, int @NotNull [] pixels) {
        if (group.geometry.scaleX() == 1.0 && group.geometry.scaleY() == 1.0) {
            this.copy(group, pixels);
        } else {
            this.scale(group, pixels);
        }
    }

    private void copy(LayerGroup group, int[] pixels) {
        int width = group.getTargetWidth();
        int left = group.targetLeft - group.geometry.x();
        int top = group.targetTop - group.geometry.y();
        for (int row = 0; row < group.getTargetHeight(); row++) composeRow(group, top + row, left, left + width, pixels, row * width);
    }

    /**
     * Writes a row of the frame with all layers.
     *
     * @return FALSE if it's completely transparent.
     */
    private static boolean composeRow(LayerGroup group, int y, int left, int right, int[] target, int offset) {
        Arrays.fill(target, offset, offset + right - left, 0);
        int[] colors = group.colors;
        int visible = 0;
        for (int i = 0; i < group.layers.size(); i++) {
            Layer layer = group.layers.get(i);
            if (y < layer.y() || y >= layer.bottom()) continue;
            byte[] source = layer.image().pixels;
            int start = Math.max(left, layer.x());
            int count = Math.min(right, layer.right()) - start;
            int from = (layer.sourceY() + y - layer.y()) * layer.image().width + layer.sourceX() + start - layer.x();
            int to = offset + start - left;
            if (i == 0) {
                for (int x = 0; x < count; x++) {
                    int color = colors[source[from + x] & 0xFF];
                    target[to + x] = color;
                    visible |= color;
                }
            } else {
                for (int x = 0; x < count; x++) {
                    int color = blend(target[to + x], colors[source[from + x] & 0xFF]);
                    target[to + x] = color;
                    visible |= color;
                }
            }
        }
        return visible != 0;
    }

    /**
     * Puts a color on top of another one.
     */
    private static int blend(int behind, int color) {
        int transparency = 255 - (color >>> 24);
        if (behind == 0 || transparency == 0) return color;
        if (transparency == 255) return behind;
        // Two channels at once, with (x * 257 + 32768) / 65536 as the exact division by 255
        int redBlue = (behind & 0xFF00FF) * transparency + 0x800080;
        int greenAlpha = ((behind >>> 8) & 0xFF00FF) * transparency + 0x800080;
        redBlue = ((redBlue + ((redBlue >>> 8) & 0xFF00FF)) >>> 8) & 0xFF00FF;
        greenAlpha = (greenAlpha + ((greenAlpha >>> 8) & 0xFF00FF)) & 0xFF00FF00;
        return color + redBlue + greenAlpha;
    }

    private void scale(LayerGroup group, int[] pixels) {
        FrameGeometry geometry = group.geometry;
        int width = group.getTargetWidth();
        this.horizontal.set(geometry.x(), geometry.scaleX(), geometry.frameWidth(), group.targetLeft, group.targetRight, group.left, group.right);
        this.vertical.set(geometry.y(), geometry.scaleY(), geometry.frameHeight(), group.targetTop, group.targetBottom, group.top, group.bottom);
        int taps = this.vertical.taps;
        this.prepareRows(group.right - group.left, width, taps);
        for (int row = 0; row < this.vertical.size; row++) {
            int start = this.vertical.starts[row];
            boolean visible = false;
            for (int y = start; y < start + taps; y++) {
                int slot = y % taps;
                if (this.rowNumbers[slot] != y) this.scaleRow(group, y, width, slot);
                visible |= this.rowsVisible[slot];
            }
            if (visible) {
                this.sumRows(start, row * taps, width * 4);
                packRow(this.channels, width, pixels, row * width);
            } else {
                Arrays.fill(pixels, row * width, (row + 1) * width, 0);
            }
        }
    }

    private void prepareRows(int sourceWidth, int width, int taps) {
        if (this.sourceRow.length < sourceWidth) {
            this.sourceRow = new int[sourceWidth];
            this.redBlue = new long[sourceWidth];
            this.greenAlpha = new long[sourceWidth];
        }
        if (this.rows.length < taps) {
            this.rows = Arrays.copyOf(this.rows, taps);
            this.rowNumbers = new int[taps];
            this.rowsVisible = new boolean[taps];
        }
        for (int i = 0; i < taps; i++) {
            if (this.rows[i] == null || this.rows[i].length < width * 4) this.rows[i] = new int[width * 4];
        }
        if (this.channels.length < width * 4) this.channels = new int[width * 4];
        Arrays.fill(this.rowNumbers, -1);
    }

    /**
     * Makes a horizontally scaled row.
     *
     * @param y Relative to the top of the group.
     */
    private void scaleRow(LayerGroup group, int y, int width, int slot) {
        int[] row = this.rows[slot];
        this.rowNumbers[slot] = y;
        this.rowsVisible[slot] = composeRow(group, group.top + y, group.left, group.right, this.sourceRow, 0);
        if (this.rowsVisible[slot]) {
            splitRow(this.sourceRow, this.redBlue, this.greenAlpha, group.right - group.left);
            filterRow(this.redBlue, this.horizontal, row, 0, width * 2);
            filterRow(this.greenAlpha, this.horizontal, row, width, width * 3);
        } else {
            Arrays.fill(row, 0, width * 4, 0);
        }
    }

    private static void splitRow(int[] row, long[] redBlue, long[] greenAlpha, int width) {
        for (int x = 0; x < width; x++) {
            int color = row[x];
            redBlue[x] = (color & 0xFF) | ((color & 0xFF0000L) << 16);
            greenAlpha[x] = ((color >> 8) & 0xFF) | ((color & 0xFF000000L) << 8);
        }
    }

    /**
     * Scales two channels at once.
     *
     * @param source Pairs of channels, see {@link #redBlue}.
     */
    private static void filterRow(long[] source, FilterAxis axis, int[] target, int lowerOffset, int upperOffset) {
        int[] starts = axis.starts;
        int[] weights = axis.weights;
        int count = axis.size;
        // Loops with a fixed number of taps are much faster. Images that don't get smaller have 4, and 1080 rows on a screen with 720 have 6.
        switch (axis.taps) {
            case 4 -> {
                for (int x = 0, weight = 0; x < count; x++, weight += 4) {
                    int start = starts[x];
                    long sum = source[start] * weights[weight] + source[start + 1] * weights[weight + 1] + source[start + 2] * weights[weight + 2] + source[start + 3] * weights[weight + 3];
                    storeSum(sum, target, lowerOffset + x, upperOffset + x);
                }
            }
            case 6 -> {
                for (int x = 0, weight = 0; x < count; x++, weight += 6) {
                    int start = starts[x];
                    long sum = source[start] * weights[weight] + source[start + 1] * weights[weight + 1] + source[start + 2] * weights[weight + 2] + source[start + 3] * weights[weight + 3] + source[start + 4] * weights[weight + 4] + source[start + 5] * weights[weight + 5];
                    storeSum(sum, target, lowerOffset + x, upperOffset + x);
                }
            }
            default -> {
                int taps = axis.taps;
                for (int x = 0, weight = 0; x < count; x++, weight += taps) {
                    int start = starts[x];
                    long sum = 0;
                    for (int tap = 0; tap < taps; tap++) sum += source[start + tap] * weights[weight + tap];
                    storeSum(sum, target, lowerOffset + x, upperOffset + x);
                }
            }
        }
    }

    /**
     * Splits a sum into its two channels. The lower one can be negative and borrow from the upper one then, which gets undone here.
     */
    private static void storeSum(long sum, int[] target, int lowerIndex, int upperIndex) {
        int lower = (int) sum;
        int upper = (int) ((sum - lower) >> 32);
        target[lowerIndex] = (lower + (1 << (ROW_SHIFT - 1))) >> ROW_SHIFT;
        target[upperIndex] = (upper + (1 << (ROW_SHIFT - 1))) >> ROW_SHIFT;
    }

    /**
     * Calculates the channels of a target row out of the scaled rows.
     *
     * @param weight Index of the weight for the first row.
     */
    private void sumRows(int start, int weight, int count) {
        int taps = this.vertical.taps;
        int[] weights = this.vertical.weights;
        int[] target = this.channels;
        if (taps == 4) {
            sumFourRows(this.rows[start % 4], this.rows[(start + 1) % 4], this.rows[(start + 2) % 4], this.rows[(start + 3) % 4], weights[weight], weights[weight + 1], weights[weight + 2], weights[weight + 3], target, count);
            return;
        }
        Arrays.fill(target, 0, count, 1 << (COLUMN_SHIFT - 1));
        for (int tap = 0; tap < taps; tap++) addRow(this.rows[(start + tap) % taps], weights[weight + tap], target, count);
        for (int i = 0; i < count; i++) target[i] = Math.max(0, Math.min(255, target[i] >> COLUMN_SHIFT));
    }

    private static void addRow(int[] row, int weight, int[] target, int count) {
        for (int i = 0; i < count; i++) target[i] += row[i] * weight;
    }

    /**
     * For images that get larger, which is the most common case.
     */
    private static void sumFourRows(int[] row0, int[] row1, int[] row2, int[] row3, int weight0, int weight1, int weight2, int weight3, int[] target, int count) {
        for (int i = 0; i < count; i++) {
            int sum = row0[i] * weight0 + row1[i] * weight1 + row2[i] * weight2 + row3[i] * weight3 + (1 << (COLUMN_SHIFT - 1));
            target[i] = Math.max(0, Math.min(255, sum >> COLUMN_SHIFT));
        }
    }

    /**
     * Puts the channels together. The filter can make colors brighter than their alpha allows, so they get limited.
     */
    private static void packRow(int[] channels, int width, int[] pixels, int offset) {
        for (int x = 0; x < width; x++) {
            int alpha = channels[width * 3 + x];
            int red = Math.min(channels[x], alpha);
            int green = Math.min(channels[width + x], alpha);
            int blue = Math.min(channels[width * 2 + x], alpha);
            pixels[offset + x] = red | (green << 8) | (blue << 16) | (alpha << 24);
        }
    }

}
