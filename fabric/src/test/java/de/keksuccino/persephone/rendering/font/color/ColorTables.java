package de.keksuccino.persephone.rendering.font.color;

import org.jetbrains.annotations.NotNull;
import java.awt.Polygon;
import java.awt.Rectangle;
import java.nio.ByteBuffer;
import java.util.Arrays;

import static de.keksuccino.persephone.media.subtitle.font.FontBuilder.bytes;
import static de.keksuccino.persephone.media.subtitle.font.FontBuilder.concat;
import static de.keksuccino.persephone.media.subtitle.font.FontBuilder.ints;
import static de.keksuccino.persephone.media.subtitle.font.FontBuilder.shorts;

/**
 * Makes the tables of fonts with colored glyphs. A paint always is an array that also contains the paints below it, because it stores where they start compared to itself.
 *
 * <p>Glyph {@value #SQUARE} is a square from (0, 0) to (100, 100). Glyph {@value #DOT} is the triangle (0, 0), (0, 4), (4, 0). All others have no outlines. The glyph with the colors is {@value #GLYPH}.</p>
 */
final class ColorTables {

    static final int SQUARE = 1;
    static final int DOT = 2;
    static final int GLYPH = 10;

    static final int RED = 0;
    static final int BLUE = 1;
    /** Orange with 80% alpha. */
    static final int BACKDROP = 2;
    /** Light blue with 60% alpha. */
    static final int SOURCE = 3;
    static final int[] COLORS = {0xFFFF0000, 0xFF0000FF, 0xCCC87828, 0x993CB4DC};

    private ColorTables() {
    }

    // ---------------------------------------- Paints ----------------------------------------

    private static byte[] offset(int value) {
        return bytes(value >> 16, value >> 8, value);
    }

    private static int fraction(double value) {
        return (int) Math.round(value * 16384.0);
    }

    static byte[] solid(int color) {
        return solid(color, 1.0);
    }

    static byte[] solid(int color, double alpha) {
        return concat(bytes(2), shorts(color, fraction(alpha)));
    }

    /**
     * Shows a paint inside of the outline of a glyph.
     */
    static byte[] shape(int glyph, byte[] content) {
        return concat(bytes(10), offset(6), shorts(glyph), content);
    }

    static byte[] glyph(int glyph) {
        return concat(bytes(11), shorts(glyph));
    }

    static byte[] layers(int first, int count) {
        return concat(bytes(1, count), ints(first));
    }

    static byte[] composite(int mode, byte[] source, byte[] backdrop) {
        return concat(bytes(32), offset(8), bytes(mode), offset(8 + source.length), source, backdrop);
    }

    /**
     * All transformations except for the matrix.
     *
     * @param values numbers with 14 bits behind the point if they aren't integers
     */
    static byte[] transform(int format, byte[] content, Number... values) {
        int[] numbers = new int[values.length];
        for (int i = 0; i < values.length; i++) numbers[i] = (values[i] instanceof Integer number) ? number : fraction(values[i].doubleValue());
        // Every second format can change with the font, and has a number for that at the end
        byte[] header = concat(shorts(numbers), new byte[((format & 1) != 0) ? 4 : 0]);
        return concat(bytes(format), offset(4 + header.length), header, content);
    }

    static byte[] matrix(byte[] content, double... values) {
        int[] numbers = new int[values.length];
        for (int i = 0; i < values.length; i++) numbers[i] = (int) Math.round(values[i] * 65536.0);
        return concat(bytes(12), offset(7 + (numbers.length * 4)), offset(7), ints(numbers), content);
    }

    /**
     * The colors of a gradient.
     *
     * @param stops the place and the color of every stop
     */
    static byte[] line(ColorLine.Extend extend, double... stops) {
        byte[] line = concat(bytes(extend.ordinal()), shorts(stops.length / 2));
        for (int i = 0; i < stops.length; i += 2) line = concat(line, shorts(fraction(stops[i]), (int) stops[i + 1], fraction(1.0)));
        return line;
    }

    /**
     * @param format 4 for linear, 6 for radial and 8 for sweep gradients
     */
    static byte[] gradient(int format, byte[] line, int... coordinates) {
        return concat(bytes(format), offset(4 + (coordinates.length * 2)), shorts(coordinates), line);
    }

    /**
     * @param start angles in degrees
     */
    static byte[] sweep(byte[] line, int centerX, int centerY, int start, int end) {
        return gradient(8, line, centerX, centerY, fraction((start / 180.0) - 1.0), fraction((end / 180.0) - 1.0));
    }

    // ---------------------------------------- Tables ----------------------------------------

    private static byte[] palette() {
        byte[] palette = concat(shorts(0, COLORS.length, 1, COLORS.length), ints(14), shorts(0));
        for (int color : COLORS) palette = concat(palette, ints(Integer.reverseBytes(color)));
        return palette;
    }

    @NotNull
    private static ColorPaintReader read(byte[] table) {
        return new ColorPaintReader(ByteBuffer.wrap(concat(table, palette())), 0, table.length, glyph -> switch (glyph) {
            // The Y coordinates go down here
            case SQUARE -> new Rectangle(0, -100, 100, 100);
            case DOT -> new Polygon(new int[]{0, 0, 4}, new int[]{0, -4, 0}, 3);
            default -> new Rectangle();
        });
    }

    /**
     * A font in version 0.
     *
     * @param layers the glyph and the color of every layer
     */
    static ColorPaintReader simple(int... layers) {
        return read(concat(shorts(0, 1), ints(14, 20), shorts(layers.length / 2, GLYPH, 0, layers.length / 2), shorts(layers)));
    }

    /**
     * A font in version 1.
     *
     * @param box limits the glyph, can be empty
     * @param layers all paints that can be layers
     */
    static byte[] table(byte[] paint, int[] box, byte[]... layers) {
        byte[] glyphs = concat(ints(1), shorts(GLYPH), ints(10), paint);
        int[] offsets = new int[layers.length];
        byte[] layerData = concat(layers);
        for (int i = 0, position = 4 + (layers.length * 4); i < layers.length; position += layers[i++].length) offsets[i] = position;
        byte[] layerList = concat(ints(layers.length), ints(offsets), layerData);
        byte[] clips = (box.length == 0) ? new byte[0] : concat(bytes(1), ints(1), shorts(GLYPH, GLYPH), offset(12), bytes(1), shorts(box));
        int layerStart = 34 + glyphs.length;
        return concat(shorts(1, 0), ints(0, 0), shorts(0), ints(34, layerStart, (box.length == 0) ? 0 : (layerStart + layerList.length), 0, 0), glyphs, layerList, clips);
    }

    static ColorPaintReader font(byte[] paint, byte[]... layers) {
        return read(table(paint, new int[0], layers));
    }

    static ColorPaintReader font(byte[] paint, int[] box, byte[]... layers) {
        return read(table(paint, box, layers));
    }

    static ColorPaintReader font(byte[] table, int length) {
        return read(Arrays.copyOf(table, length));
    }

}
