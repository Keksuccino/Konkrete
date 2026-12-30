package de.keksuccino.persephone.media.subtitle.raster;

import de.keksuccino.persephone.media.util.ByteAccess;
import org.jetbrains.annotations.NotNull;
import java.util.Arrays;

/**
 * Draws colors on top of one row of pixels, with a coverage for every pixel.<br><br>
 *
 * All pixels have premultiplied alpha. The lowest byte is red, then green, blue and alpha. A new pixel is {@code (color * opacity + pixel * (255 - opacity)) / 255} for every channel, rounded. The color itself counts as opaque, its alpha is a
 * part of the opacity.<br><br>
 *
 * <b>Speed:</b> nearly all the time for drawing subtitles gets spent here, and it depends on HotSpot turning {@link #blend} into SIMD instructions. It only does that if the loop uses the same index for both arrays. It also keeps the constants of
 * the loop in registers only if no loop around it contains a call, which includes {@link Arrays#fill}. Otherwise it loads all of them again for every few pixels. That's why {@link #draw} works in steps with a loop for each of them, instead of
 * drawing every run of pixels right where it gets found.
 */
final class PixelBlender {

    /** So many pixels get checked together. */
    private static final int CHUNK = Mask.SPARE_BYTES;
    /** Red and blue of a pixel, or green and alpha after moving them down by 8 bits. That leaves 8 free bits above both, which is enough space for multiplying them with one byte. */
    private static final int TWO_CHANNELS = 0x00FF00FF;
    /** Alpha of an opaque color, after moving it down by 8 bits together with green. */
    private static final int OPAQUE = 0x00FF0000;

    private int[] row = new int[0];
    /** The rows of the groups that are open, with the outermost one first. {@link #row} is the one of the innermost group, or the real one if there is no group. */
    private int[][] groupRows = new int[0][];
    private int groupCount;
    /** How much of the pixel below stays visible, from 0 to 255. At the same index as the pixel. */
    private int[] transparencies = new int[0];
    /** Start and end of all runs of pixels that have different transparencies, and of the ones that are completely covered. */
    private int[] mixedRuns = new int[0];
    private int[] solidRuns = new int[0];
    private int mixedCount;
    private int solidCount;
    /** For every alpha of a color, the transparencies that belong to the 256 values of the coverage. Null as long as nobody needed them. */
    private final int[][] transparencyTables = new int[256][];

    /**
     * Starts with an empty row.
     */
    void begin(int width) {
        if (this.row.length < width) {
            int runs = ((width / CHUNK) + 1) * 2;
            this.row = new int[width];
            this.transparencies = new int[width];
            this.mixedRuns = new int[runs];
            this.solidRuns = new int[runs];
        }
        Arrays.fill(this.row, 0, width, 0);
    }

    /**
     * Starts a group. Everything until its end gets drawn as if there were nothing below it.
     *
     * @param end Nothing of the group is outside of this part of the row.
     */
    void beginGroup(int start, int end) {
        if (this.groupCount == this.groupRows.length) this.groupRows = Arrays.copyOf(this.groupRows, Math.max(4, this.groupCount * 2));
        int[] outer = this.row;
        int[] inner = this.groupRows[this.groupCount];
        if ((inner == null) || (inner.length < outer.length)) inner = new int[outer.length];
        Arrays.fill(inner, start, end, 0);
        // The place of the inner row keeps the outer one until the end of the group
        this.groupRows[this.groupCount++] = outer;
        this.row = inner;
    }

    /**
     * Draws everything since the start of the group with an opacity on top of what was there before it.
     */
    void endGroup(int start, int end, int opacity) {
        int[] inner = this.row;
        this.row = this.groupRows[--this.groupCount];
        this.groupRows[this.groupCount] = inner;
        blendGroup(this.row, inner, start, end, opacity);
    }

    /**
     * Both rows have premultiplied alpha, so this is {@code group * opacity + pixel * (1 - alpha of the group * opacity)}.
     */
    private static void blendGroup(int[] pixels, int[] group, int start, int end, int opacity) {
        for (int i = start; i < end; i++) {
            int color = group[i];
            if (color == 0) continue;
            int redBlue = weigh(color & TWO_CHANNELS, opacity);
            int greenAlpha = weigh((color >>> 8) & TWO_CHANNELS, opacity);
            int source = divide(redBlue, greenAlpha);
            int transparency = 255 - (source >>> 24);
            int pixel = pixels[i];
            pixels[i] = source + divide(weigh(pixel & TWO_CHANNELS, transparency), weigh((pixel >>> 8) & TWO_CHANNELS, transparency));
        }
    }

    /**
     * Writes the finished row.
     */
    void finish(int @NotNull [] pixels, int target, int width) {
        System.arraycopy(this.row, 0, pixels, target, width);
    }

    /**
     * Draws a color on a part of the row.
     *
     * @param coverage One byte per pixel. There have to be {@link Mask#SPARE_BYTES} more bytes behind the last one, with anything in them.
     * @param source The coverage of the first pixel.
     */
    void draw(int start, int width, int color, byte @NotNull [] coverage, int source) {
        this.findRuns(start, width, coverage, source, this.getTransparencies(color >>> 24));
        blendRuns(this.row, this.transparencies, this.mixedRuns, this.mixedCount, color);
        for (int i = 0; i < this.solidCount; i += 2) this.drawSolid(this.solidRuns[i], this.solidRuns[i + 1], color);
    }

    /**
     * Draws a color on a part of the row that is completely covered.
     */
    void drawSolid(int start, int end, int color) {
        int alpha = color >>> 24;
        if (alpha == 255) {
            Arrays.fill(this.row, start, end, color);
        } else {
            blend(this.row, start, end, color, alpha);
        }
    }

    private int @NotNull [] getTransparencies(int alpha) {
        int[] table = this.transparencyTables[alpha];
        if (table == null) {
            table = new int[256];
            for (int coverage = 0; coverage < 256; coverage++) {
                // Rounded division by 255
                int product = (coverage * alpha) + 128;
                table[coverage] = 255 - ((product + (product >> 8)) >> 8);
            }
            this.transparencyTables[alpha] = table;
        }
        return table;
    }

    /**
     * Splits a part of the row into runs that are empty, completely covered, or anything else, and calculates the transparencies of the last kind.
     */
    private void findRuns(int start, int width, byte[] coverage, int source, int[] table) {
        int[] mixedRuns = this.mixedRuns;
        int[] solidRuns = this.solidRuns;
        int mixedCount = 0;
        int solidCount = 0;
        for (int x = 0; x < width;) {
            int first = x;
            int bits = getCommonBits(coverage, source + x);
            x += CHUNK;
            if (bits == 0) continue;
            while ((x < width) && (getCommonBits(coverage, source + x) == bits)) x += CHUNK;
            int end = Math.min(x, width);
            if (bits == 1) {
                solidRuns[solidCount++] = start + first;
                solidRuns[solidCount++] = start + end;
            } else {
                setTransparencies(this.transparencies, start + first, coverage, source + first, end - first, table);
                mixedRuns[mixedCount++] = start + first;
                mixedRuns[mixedCount++] = start + end;
            }
        }
        this.mixedCount = mixedCount;
        this.solidCount = solidCount;
    }

    /**
     * What all bits of the next pixels have in common.
     *
     * @return 0 or 1 if all of them are the same, so nothing or everything is covered, otherwise -1.
     */
    private static int getCommonBits(byte[] coverage, int position) {
        long a = (long) ByteAccess.LONGS.get(coverage, position);
        long b = (long) ByteAccess.LONGS.get(coverage, position + 8);
        long c = (long) ByteAccess.LONGS.get(coverage, position + 16);
        long d = (long) ByteAccess.LONGS.get(coverage, position + 24);
        if ((a | b | c | d) == 0L) return 0;
        return ((a & b & c & d) == -1L) ? 1 : -1;
    }

    private static void setTransparencies(int[] transparencies, int target, byte[] coverage, int source, int count, int[] table) {
        for (int i = 0; i < count; i++) transparencies[target + i] = table[coverage[source + i] & 0xFF];
    }

    private static void blendRuns(int[] pixels, int[] transparencies, int[] runs, int count, int color) {
        for (int i = 0; i < count; i += 2) blend(pixels, transparencies, runs[i], runs[i + 1], color);
    }

    /**
     * Draws a color on pixels with different transparencies. {@code color * (255 - transparency) + pixel * transparency} is the same as {@code color * 255 + (pixel - color) * transparency}, where the first part doesn't change.
     */
    private static void blend(int[] pixels, int[] transparencies, int start, int end, int color) {
        int redBlue = color & TWO_CHANNELS;
        int greenAlpha = ((color >>> 8) & 0xFF) | OPAQUE;
        int fullRedBlue = weigh(redBlue, 255);
        int fullGreenAlpha = weigh(greenAlpha, 255);
        for (int i = start; i < end; i++) {
            int pixel = pixels[i];
            int transparency = transparencies[i];
            pixels[i] = divide(fullRedBlue + (((pixel & TWO_CHANNELS) - redBlue) * transparency), fullGreenAlpha + ((((pixel >>> 8) & TWO_CHANNELS) - greenAlpha) * transparency));
        }
    }

    /**
     * Draws a color on pixels with the same opacity.
     */
    private static void blend(int[] pixels, int start, int end, int color, int opacity) {
        int transparency = 255 - opacity;
        int redBlue = weigh(color & TWO_CHANNELS, opacity);
        int greenAlpha = weigh(((color >>> 8) & 0xFF) | OPAQUE, opacity);
        for (int i = start; i < end; i++) {
            int pixel = pixels[i];
            pixels[i] = divide(redBlue + ((pixel & TWO_CHANNELS) * transparency), greenAlpha + (((pixel >>> 8) & TWO_CHANNELS) * transparency));
        }
    }

    /**
     * Multiplies two channels, and adds half of a step to both of them for rounding.<br>
     * It could be a single multiplication and addition for both together. But then HotSpot recognizes the constant, and adds it again for every pixel instead of once.
     */
    private static int weigh(int channels, int weight) {
        return (((channels & 0xFF) * weight) + 128) | ((((channels >>> 16) * weight) + 128) << 16);
    }

    /**
     * Divides all channels by 255 and puts them together. Rounds correctly if they already contain the 128 from {@link #weigh}.
     */
    private static int divide(int redBlue, int greenAlpha) {
        redBlue = (redBlue + ((redBlue >>> 8) & TWO_CHANNELS)) >>> 8;
        greenAlpha += (greenAlpha >>> 8) & TWO_CHANNELS;
        return (redBlue & TWO_CHANNELS) | (greenAlpha & ~TWO_CHANNELS);
    }

}
