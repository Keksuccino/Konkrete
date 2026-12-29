package de.keksuccino.persephone.rendering.font.color;

import org.jetbrains.annotations.NotNull;
import java.nio.ByteBuffer;

/**
 * The colors of a font, from its {@code CPAL} table. Always uses the first palette, which is the default one.
 */
final class ColorPalette {

    /** Stands for the color of the text. Colored glyphs keep their colors in text of every color, so it's white here. */
    private static final int TEXT_COLOR = 0xFFFF;
    private static final int WHITE = 0xFFFFFFFF;

    private final ByteBuffer data;
    private final int colors;
    private final int colorCount;

    /**
     * @param data contains the table, as big-endian. Mostly only a few tables of the font and not the whole file.
     * @param table where the table starts in the data
     */
    ColorPalette(@NotNull ByteBuffer data, int table) {
        this.data = data;
        int first = data.getShort(table + 12) & 0xFFFF;
        this.colors = table + data.getInt(table + 8) + (first * 4);
        this.colorCount = Math.min(data.getShort(table + 2) & 0xFFFF, (data.getShort(table + 6) & 0xFFFF) - first);
    }

    /**
     * @param alpha from 0 to 1, gets combined with the alpha of the color
     * @return the ARGB color, without premultiplied alpha
     */
    int getColor(int index, float alpha) {
        int color = WHITE;
        if ((index != TEXT_COLOR) && (index < this.colorCount)) color = Integer.reverseBytes(this.data.getInt(this.colors + (index * 4)));
        return (color & 0xFFFFFF) | (Math.round((color >>> 24) * Math.clamp(alpha, 0.0F, 1.0F)) << 24);
    }

}
