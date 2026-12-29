package de.keksuccino.persephone.media.subtitle.font;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

/**
 * A DICT of the CFF format: settings with an operator as their name, and numbers in front of it as their values. The operators that matter are the constants here, with their names from the
 * specification. Most values are offsets, which count from the start of the table if nothing else is written there.
 */
final class CffDict {

    /** Operators with two bytes start with this one. They have this value plus the second byte. */
    static final int ESCAPE = 12 << 8;
    /** <code>charset</code>: offset of the list with the name of every glyph. */
    static final int CHARSET = 15;
    /** <code>CharStrings</code>: offset of the programs that draw the glyphs. */
    static final int CHAR_STRINGS = 17;
    /** <code>Private</code>: size and offset of another DICT, with settings for the programs of a group of glyphs. */
    static final int PRIVATE = 18;
    /** <code>Subrs</code>: offset of the subroutines for a group of glyphs. It counts from the start of the {@link #PRIVATE} DICT that it stands in. */
    static final int SUBROUTINES = 19;
    /** <code>vsindex</code>, only in variable fonts: which set of variations out of the {@link #VARIATION_STORE} a group of glyphs uses. */
    static final int VARIATION_INDEX = 22;
    /** <code>blend</code>, only in variable fonts: the numbers in front of it are normal values, and how much they change when the font gets bolder, wider and so on. */
    static final int BLEND = 23;
    /** <code>vstore</code>, only in variable fonts: offset of the sets of variations. */
    static final int VARIATION_STORE = 24;
    /** <code>FontMatrix</code>: see {@link #getMatrix()}. */
    static final int FONT_MATRIX = ESCAPE | 7;
    /** <code>ROS</code>: its values don't matter here. If it's there, the glyphs belong to several groups with own settings, like in many fonts for East Asian languages. */
    static final int REGISTRY_ORDERING_SUPPLEMENT = ESCAPE | 30;
    /** <code>FDArray</code>: offset of a list with a DICT for every group of glyphs. */
    static final int FONT_DICTS = ESCAPE | 36;
    /** <code>FDSelect</code>: offset of the table that tells the group of every glyph. */
    static final int FONT_DICT_SELECT = ESCAPE | 37;

    /** Real ones have a few hundred bytes. */
    static final int MAX_SIZE = 64 * 1024;
    private static final int MAX_OPERANDS = 513;
    /** The digits of real numbers. */
    private static final String[] REAL_PARTS = {"0", "1", "2", "3", "4", "5", "6", "7", "8", "9", ".", "E", "E-", "", "-"};

    private final Map<Integer, double[]> values = new HashMap<>();
    private final FontTable data;
    private int position;

    CffDict(@NotNull FontTable data) {
        this.data = data;
        double[] operands = new double[8];
        int count = 0;
        while (this.position < data.length()) {
            int first = data.u8(this.position++);
            if (first < 28) {
                int operator = (first == 12) ? ESCAPE | data.u8(this.position++) : first;
                // The values of variable fonts change with their settings. Their other values stay in the way, but the normal ones are always in front, and only the first ones count here
                if (operator != BLEND) {
                    this.values.putIfAbsent(operator, Arrays.copyOf(operands, count));
                    count = 0;
                }
                continue;
            }
            double value = this.readNumber(first);
            if (count == MAX_OPERANDS) continue;
            if (count == operands.length) operands = Arrays.copyOf(operands, count * 2);
            operands[count++] = value;
        }
    }

    private double readNumber(int first) {
        if (first == 30) return this.readReal();
        int start = this.position;
        if (first == 28) {
            this.position += 2;
            return this.data.s16(start);
        }
        if (first == 29) {
            this.position += 4;
            return this.data.i32(start);
        }
        if (first >= 32 && first <= 246) return first - 139;
        if (first == 31 || first == 255) return 0.0D;
        this.position++;
        return (first <= 250) ? (first - 247) * 256 + this.data.u8(start) + 108 : -(first - 251) * 256 - this.data.u8(start) - 108;
    }

    private double readReal() {
        StringBuilder text = new StringBuilder();
        while (this.position < this.data.length()) {
            int digits = this.data.u8(this.position++);
            if (digits >> 4 == 15) break;
            text.append(REAL_PARTS[digits >> 4]);
            if ((digits & 15) == 15) break;
            text.append(REAL_PARTS[digits & 15]);
        }
        try {
            return Double.parseDouble(text.toString());
        } catch (NumberFormatException ex) {
            return 0.0D;
        }
    }

    boolean has(int operator) {
        return this.values.containsKey(operator);
    }

    /**
     * One of the numbers of a setting as an integer, or 0 if it isn't there.
     */
    int getInt(int operator, int index) {
        double[] operands = this.values.get(operator);
        return (operands == null || index >= operands.length) ? 0 : (int) operands[index];
    }

    /**
     * The matrix that turns units of the font into parts of the em square, so it normally only divides X and Y by the units per em. It has 6 numbers in the order xx, yx, xy, yy, dx and dy, and moves
     * a point to <code>(xx * x + xy * y + dx, yx * x + yy * y + dy)</code>. That's another order than the one of {@link de.keksuccino.persephone.media.subtitle.raster.Outline#transform}.
     *
     * @return NULL if the font has no matrix or a broken one.
     */
    double @Nullable [] getMatrix() {
        double[] matrix = this.values.get(FONT_MATRIX);
        return (matrix == null || matrix.length < 6 || matrix[0] == 0.0D || matrix[3] == 0.0D) ? null : matrix;
    }

}
