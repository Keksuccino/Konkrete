package de.keksuccino.persephone.media.subtitle.font;

import de.keksuccino.persephone.media.subtitle.raster.Outline;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.util.Arrays;

/**
 * Runs the programs that describe the glyphs of CFF fonts (Type 2 charstrings) and collects the lines and curves they draw. Hints get skipped. Handles CFF2 too, but only the normal shape of variable fonts.
 */
final class CharstringInterpreter {

    /** Limits of the specification, the larger ones of CFF2. */
    private static final int MAX_STACK = 513;
    private static final int MAX_DEPTH = 10;
    private static final int STORAGE_SIZE = 32;
    /** Nested subroutines can run almost forever with only a few bytes. The most complex real glyphs need a few thousand. */
    private static final int MAX_OPERATORS = 200_000;

    private final double[] stack = new double[MAX_STACK];
    private int stackSize;
    private final double[] storage = new double[STORAGE_SIZE];
    private final Outline contour = new Outline();
    private double startX;
    private double startY;
    private double x;
    private double y;
    private int hintCount;
    private int operatorCount;
    private boolean finished;
    private CffIndex globalSubroutines = CffIndex.EMPTY;
    private CffIndex localSubroutines = CffIndex.EMPTY;
    /** How many extra numbers belong to every number of a variable font, by the index of the set of variations. They only get skipped. */
    private int[] variationCounts = new int[0];
    private int variationIndex;
    private double[] matrix = CffGlyphs.IDENTITY;
    private Outline target;
    private boolean drawn;
    /** The parts of an accented character that is made of two others, or NULL. */
    private double @Nullable [] accent;

    /**
     * Prepares the interpreter for a glyph. Has to be called once per glyph, before {@link #run}. An accented character that is made of two others needs several runs, but they still are a single
     * glyph and share the limit for the running time.
     *
     * @param variationIndex The set of variations for programs that don't choose one on their own.
     * @param matrix Gets applied to all points. The order of its numbers is the one of {@link CffDict#getMatrix()}.
     * @param target Gets the shapes of all programs, with Y going down.
     */
    void begin(@NotNull CffIndex globalSubroutines, @NotNull CffIndex localSubroutines, int @NotNull [] variationCounts, int variationIndex, double @NotNull [] matrix, @NotNull Outline target) {
        this.globalSubroutines = globalSubroutines;
        this.localSubroutines = localSubroutines;
        this.variationCounts = variationCounts;
        this.variationIndex = variationIndex;
        this.matrix = matrix;
        this.target = target;
        this.drawn = false;
        this.operatorCount = 0;
    }

    /**
     * Runs the program of a glyph and adds its shape to the target.
     *
     * @param x Where the glyph starts.
     * @return False if the program is broken. What it has drawn until then is in the target.
     */
    boolean run(@NotNull FontTable program, double x, double y) throws IOException {
        this.stackSize = 0;
        this.hintCount = 0;
        this.finished = false;
        this.accent = null;
        this.x = x;
        this.y = y;
        this.contour.clear();
        Arrays.fill(this.storage, 0.0D);
        boolean valid = this.execute(program, 0);
        this.endContour();
        return valid;
    }

    /**
     * If anything got added to the target since {@link #begin}.
     */
    boolean hasDrawn() {
        return this.drawn;
    }

    /**
     * After running a glyph: X and Y of the accent, then the codes of the base character and the accent in the standard encoding. NULL for all glyphs with an own shape.
     */
    double @Nullable [] getAccent() {
        return this.accent;
    }

    private boolean execute(@NotNull FontTable program, int depth) throws IOException {
        int position = 0;
        int end = program.length();
        // Reading a program takes time too, and a short one can call a huge one again and again
        this.operatorCount += end >> 8;
        while (position < end && !this.finished) {
            int code = program.u8(position++);
            if (code >= 32 || code == 28) {
                if (this.stackSize == MAX_STACK) return false;
                double value;
                if (code == 28) {
                    value = program.s16(position);
                    position += 2;
                } else if (code <= 246) {
                    value = code - 139;
                } else if (code <= 250) {
                    value = (code - 247) * 256 + program.u8(position++) + 108;
                } else if (code <= 254) {
                    value = -(code - 251) * 256 - program.u8(position++) - 108;
                } else {
                    value = program.i32(position) / 65536.0D;
                    position += 4;
                }
                this.stack[this.stackSize++] = value;
                continue;
            }
            if (++this.operatorCount > MAX_OPERATORS) return false;
            switch (code) {
                case 11 -> {
                    return true;
                }
                case 10, 29 -> {
                    if (this.stackSize == 0 || depth == MAX_DEPTH) return false;
                    CffIndex subroutines = (code == 10) ? this.localSubroutines : this.globalSubroutines;
                    // Small numbers need less bytes in the program, so the most used subroutines are in the middle, around number 0
                    int bias = (subroutines.count() < 1240) ? 107 : (subroutines.count() < 33900) ? 1131 : 32768;
                    int index = (int) this.stack[--this.stackSize] + bias;
                    if (index < 0 || index >= subroutines.count() || !this.execute(subroutines.get(index), depth + 1)) return false;
                }
                case 1, 3, 18, 23 -> {
                    this.hintCount += this.stackSize / 2;
                    this.stackSize = 0;
                }
                case 19, 20 -> {
                    // Numbers in front of the first mask are vertical hints, their operator can be left out. The mask has one bit per hint
                    this.hintCount += this.stackSize / 2;
                    this.stackSize = 0;
                    position += (this.hintCount + 7) / 8;
                }
                case 12 -> {
                    if (!this.executeEscaped(program.u8(position++))) return false;
                }
                case 14 -> {
                    if (this.stackSize >= 4) this.accent = Arrays.copyOfRange(this.stack, this.stackSize - 4, this.stackSize);
                    this.finished = true;
                }
                case 15 -> {
                    if (this.stackSize > 0) this.variationIndex = (int) this.stack[--this.stackSize];
                    this.stackSize = 0;
                }
                case 16 -> {
                    if (!this.blend()) return false;
                }
                default -> {
                    this.draw(code);
                    this.stackSize = 0;
                }
            }
        }
        return true;
    }

    /**
     * Replaces values and their variations by the values. That's what variable fonts look like without any settings.
     */
    private boolean blend() {
        if (this.stackSize == 0 || this.variationIndex < 0 || this.variationIndex >= this.variationCounts.length) return false;
        int count = (int) this.stack[--this.stackSize];
        long size = count * (this.variationCounts[this.variationIndex] + 1L);
        if (count < 0 || size > this.stackSize) return false;
        this.stackSize -= (int) size - count;
        return true;
    }

    private void draw(int operator) {
        double[] stack = this.stack;
        int count = this.stackSize;
        int i = 0;
        switch (operator) {
            case 21 -> {
                if (count >= 2) this.moveBy(stack[count - 2], stack[count - 1]);
            }
            case 22 -> {
                if (count >= 1) this.moveBy(stack[count - 1], 0.0D);
            }
            case 4 -> {
                if (count >= 1) this.moveBy(0.0D, stack[count - 1]);
            }
            case 5 -> {
                for (; i + 2 <= count; i += 2) this.lineBy(stack[i], stack[i + 1]);
            }
            case 6, 7 -> {
                boolean horizontal = operator == 6;
                for (; i < count; i++) {
                    this.lineBy(horizontal ? stack[i] : 0.0D, horizontal ? 0.0D : stack[i]);
                    horizontal = !horizontal;
                }
            }
            case 8 -> {
                for (; i + 6 <= count; i += 6) this.curveBy(stack[i], stack[i + 1], stack[i + 2], stack[i + 3], stack[i + 4], stack[i + 5]);
            }
            case 24 -> {
                for (; i + 8 <= count; i += 6) this.curveBy(stack[i], stack[i + 1], stack[i + 2], stack[i + 3], stack[i + 4], stack[i + 5]);
                if (i + 2 <= count) this.lineBy(stack[i], stack[i + 1]);
            }
            case 25 -> {
                for (; i + 8 <= count; i += 2) this.lineBy(stack[i], stack[i + 1]);
                if (i + 6 <= count) this.curveBy(stack[i], stack[i + 1], stack[i + 2], stack[i + 3], stack[i + 4], stack[i + 5]);
            }
            case 26, 27 -> {
                // Curves that start and end vertically (26) or horizontally (27). With an odd count, the first number is the other coordinate of the first one
                double extra = ((count & 1) != 0) ? stack[i++] : 0.0D;
                for (; i + 4 <= count; i += 4) {
                    if (operator == 26) this.curveBy(extra, stack[i], stack[i + 1], stack[i + 2], 0.0D, stack[i + 3]);
                    else this.curveBy(stack[i], extra, stack[i + 1], stack[i + 2], stack[i + 3], 0.0D);
                    extra = 0.0D;
                }
            }
            case 30, 31 -> {
                // Curves that change between vertical and horizontal starts. The last one can end in any direction
                boolean horizontal = operator == 31;
                for (; i + 4 <= count; i += 4) {
                    double extra = (count - i == 5) ? stack[i + 4] : 0.0D;
                    if (horizontal) this.curveBy(stack[i], 0.0D, stack[i + 1], stack[i + 2], extra, stack[i + 3]);
                    else this.curveBy(0.0D, stack[i], stack[i + 1], stack[i + 2], stack[i + 3], extra);
                    horizontal = !horizontal;
                }
            }
            default -> {
                // Unknown operators only clear the stack
            }
        }
    }

    /**
     * The operators with two bytes: flat curves and calculations.
     */
    private boolean executeEscaped(int operator) {
        double[] stack = this.stack;
        if (operator >= 34 && operator <= 37) {
            this.drawFlex(operator);
            this.stackSize = 0;
            return true;
        }
        int needed = switch (operator) {
            case 5, 9, 14, 18, 21, 26, 27, 29 -> 1;
            case 3, 4, 10, 11, 12, 15, 20, 24, 28, 30 -> 2;
            case 22 -> 4;
            default -> 0;
        };
        if (this.stackSize < needed) return false;
        int last = this.stackSize - 1;
        switch (operator) {
            case 3 -> this.push(2, (stack[last - 1] != 0.0D && stack[last] != 0.0D) ? 1.0D : 0.0D);
            case 4 -> this.push(2, (stack[last - 1] != 0.0D || stack[last] != 0.0D) ? 1.0D : 0.0D);
            case 5 -> this.push(1, (stack[last] == 0.0D) ? 1.0D : 0.0D);
            case 9 -> this.push(1, Math.abs(stack[last]));
            case 10 -> this.push(2, stack[last - 1] + stack[last]);
            case 11 -> this.push(2, stack[last - 1] - stack[last]);
            case 12 -> this.push(2, (stack[last] == 0.0D) ? 0.0D : stack[last - 1] / stack[last]);
            case 14 -> this.push(1, -stack[last]);
            case 15 -> this.push(2, (stack[last - 1] == stack[last]) ? 1.0D : 0.0D);
            case 18 -> this.stackSize--;
            case 20 -> {
                int index = (int) stack[last];
                if (index >= 0 && index < STORAGE_SIZE) this.storage[index] = stack[last - 1];
                this.stackSize -= 2;
            }
            case 21 -> {
                int index = (int) stack[last];
                this.push(1, (index >= 0 && index < STORAGE_SIZE) ? this.storage[index] : 0.0D);
            }
            case 22 -> this.push(4, (stack[last - 1] <= stack[last]) ? stack[last - 3] : stack[last - 2]);
            case 23 -> {
                // A random number between 0 and 1. A fixed one keeps the glyphs the same everywhere
                if (this.stackSize == MAX_STACK) return false;
                this.push(0, 0.5D);
            }
            case 24 -> this.push(2, stack[last - 1] * stack[last]);
            case 26 -> this.push(1, Math.sqrt(Math.max(0.0D, stack[last])));
            case 27 -> {
                if (this.stackSize == MAX_STACK) return false;
                this.push(0, stack[last]);
            }
            case 28 -> {
                double value = stack[last];
                stack[last] = stack[last - 1];
                stack[last - 1] = value;
            }
            case 29 -> {
                int index = Math.max(0, (int) stack[last]);
                if (index >= last) return false;
                this.push(1, stack[last - 1 - index]);
            }
            case 30 -> {
                return this.roll();
            }
            default -> this.stackSize = 0;
        }
        return true;
    }

    /**
     * Replaces the last numbers on the stack by one.
     */
    private void push(int replaced, double value) {
        this.stackSize -= replaced;
        this.stack[this.stackSize++] = value;
    }

    /**
     * Rotates the last numbers on the stack.
     */
    private boolean roll() {
        int distance = (int) this.stack[--this.stackSize];
        int count = (int) this.stack[--this.stackSize];
        if (count <= 0) return count == 0;
        if (count > this.stackSize) return false;
        int start = this.stackSize - count;
        double[] values = Arrays.copyOfRange(this.stack, start, this.stackSize);
        for (int i = 0; i < count; i++) this.stack[start + Math.floorMod(i + distance, count)] = values[i];
        return true;
    }

    /**
     * Two curves for something that is nearly flat. The four operators only differ in what they leave out. The threshold for drawing it as a line at small sizes gets ignored.
     */
    private void drawFlex(int operator) {
        double[] s = this.stack;
        int count = this.stackSize;
        switch (operator) {
            case 34 -> {
                if (count < 7) return;
                this.curveBy(s[0], 0.0D, s[1], s[2], s[3], 0.0D);
                this.curveBy(s[4], 0.0D, s[5], -s[2], s[6], 0.0D);
            }
            case 35 -> {
                if (count < 12) return;
                this.curveBy(s[0], s[1], s[2], s[3], s[4], s[5]);
                this.curveBy(s[6], s[7], s[8], s[9], s[10], s[11]);
            }
            case 36 -> {
                if (count < 9) return;
                this.curveBy(s[0], s[1], s[2], s[3], s[4], 0.0D);
                this.curveBy(s[5], 0.0D, s[6], s[7], s[8], -(s[1] + s[3] + s[7]));
            }
            default -> {
                if (count < 11) return;
                double dx = s[0] + s[2] + s[4] + s[6] + s[8];
                double dy = s[1] + s[3] + s[5] + s[7] + s[9];
                // The end is at the same height as the start in the direction with the smaller distance
                boolean horizontal = Math.abs(dx) > Math.abs(dy);
                this.curveBy(s[0], s[1], s[2], s[3], s[4], s[5]);
                this.curveBy(s[6], s[7], s[8], s[9], horizontal ? s[10] : -dx, horizontal ? -dy : s[10]);
            }
        }
    }

    private void moveBy(double dx, double dy) {
        this.endContour();
        this.x += dx;
        this.y += dy;
    }

    private void lineBy(double dx, double dy) {
        // Lines without a length would change the look of borders
        if (dx == 0.0D && dy == 0.0D) return;
        this.startContour();
        this.x += dx;
        this.y += dy;
        this.contour.lineTo((float) this.x, (float) this.y);
    }

    private void curveBy(double dx1, double dy1, double dx2, double dy2, double dx3, double dy3) {
        this.startContour();
        double x1 = this.x + dx1;
        double y1 = this.y + dy1;
        double x2 = x1 + dx2;
        double y2 = y1 + dy2;
        this.x = x2 + dx3;
        this.y = y2 + dy3;
        this.contour.cubicTo((float) x1, (float) y1, (float) x2, (float) y2, (float) this.x, (float) this.y);
    }

    private void startContour() {
        if (!this.contour.isEmpty()) return;
        this.startX = this.x;
        this.startY = this.y;
        this.contour.moveTo((float) this.x, (float) this.y);
    }

    private void endContour() {
        if (this.contour.isEmpty()) return;
        int points = this.contour.getPointCount();
        if (this.x == this.startX && this.y == this.startY) points--;
        // Contours with less than three points have no area
        if (points >= 3) {
            double[] matrix = this.matrix;
            this.target.add(this.contour, matrix[0], matrix[2], matrix[4], -matrix[1], -matrix[3], -matrix[5]);
            this.drawn = true;
        }
        this.contour.clear();
    }

}
