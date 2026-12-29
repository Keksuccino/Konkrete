package de.keksuccino.persephone.media.subtitle.font;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

/**
 * A DICT of the CFF format: settings with an operator as their name, and numbers in front of it as their values.
 */
final class CffDict {

    /** Operators with two bytes start with this one. They have this value plus the second byte. */
    static final int ESCAPE = 12 << 8;
    static final int CHARSET = 15;
    static final int CHAR_STRINGS = 17;
    static final int PRIVATE = 18;
    static final int SUBROUTINES = 19;
    static final int VARIATION_INDEX = 22;
    static final int BLEND = 23;
    static final int VARIATION_STORE = 24;
    static final int FONT_MATRIX = ESCAPE | 7;
    static final int REGISTRY_ORDERING_SUPPLEMENT = ESCAPE | 30;
    static final int FONT_DICTS = ESCAPE | 36;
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
     * @return NULL if the font has no matrix or a broken one.
     */
    double @Nullable [] getMatrix() {
        double[] matrix = this.values.get(FONT_MATRIX);
        return (matrix == null || matrix.length < 6 || matrix[0] == 0.0D || matrix[3] == 0.0D) ? null : matrix;
    }

}
