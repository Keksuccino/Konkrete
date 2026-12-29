package de.keksuccino.persephone.media.subtitle.font.hinting;

import de.keksuccino.persephone.media.subtitle.font.FontTable;
import org.jetbrains.annotations.NotNull;

/**
 * Runs programs with TrueType instructions. This class has the stack, the control flow and the calculations, {@link PointInstructions} does everything with points.<br><br>
 *
 * Fonts are untrusted, so all memory has a fixed size, and the number of executed instructions is limited. Missing values on the stack count as 0, and wrong indexes read 0 and write nothing. Everything else that is
 * wrong stops the program with an {@link InvalidProgramException}.
 */
final class Interpreter {

    private static final int MAX_CALL_DEPTH = 32;
    private static final int INSTRUCTION_COUNT = 256;
    /** A few more than the font promises, because some fonts are wrong about it. */
    private static final int EXTRA_STACK_SIZE = 32;
    /** Length of a pixel for the two instructions with packed rounding, with 14 bits behind the point. The second one is for diagonal distances: the square root of 0.5. */
    private static final int GRID_PERIOD = 0x4000;
    private static final int DIAGONAL_GRID_PERIOD = 0x2D41;
    /** The answer to the question for the version: the one of the first Windows with smooth text. */
    private static final int VERSION = 35;
    private static final int ASKS_VERSION = 1;
    private static final int ASKS_GRAYSCALE = 1 << 5;
    private static final int HAS_GRAYSCALE = 1 << 12;

    final PointInstructions points;
    private final int pixelsPerEm;
    /** 1/64 pixels per unit of the font, with 16 bits behind the point. */
    private final int scale;
    private final int[] stack;
    private int stackSize;
    private final int[] storage;
    private final int[] controlValues;
    /** The code of every function, and where it starts in it. Behind the normal functions, there is one for each instruction that the font can define itself. */
    private final FontTable[] functionCode;
    private final int[] functionStarts;
    private final int functionCount;
    /** Only the programs of the font can define functions. The ones of the glyphs would change other glyphs by that. */
    private boolean functionsLocked;
    private int callDepth;
    /** How many instructions are left until the program has to stop. Instructions that take longer count more. */
    private int budget;

    /**
     * @param controlValues Lengths that belong to the complete font, already scaled. Programs change them.
     */
    Interpreter(@NotNull PointInstructions points, int pixelsPerEm, int scale, int stackSize, int storageSize, int functionCount, int @NotNull [] controlValues) {
        this.points = points;
        this.pixelsPerEm = pixelsPerEm;
        this.scale = scale;
        this.stack = new int[stackSize + EXTRA_STACK_SIZE];
        this.storage = new int[storageSize];
        this.controlValues = controlValues;
        this.functionCount = functionCount;
        this.functionCode = new FontTable[functionCount + INSTRUCTION_COUNT];
        this.functionStarts = new int[functionCount + INSTRUCTION_COUNT];
    }

    int @NotNull [] getStorage() {
        return this.storage;
    }

    int @NotNull [] getControlValues() {
        return this.controlValues;
    }

    void setBudget(int budget) {
        this.budget = budget;
    }

    boolean isExhausted() {
        return this.budget < 0;
    }

    void lockFunctions() {
        this.functionsLocked = true;
    }

    /**
     * Runs a program from its start.
     */
    void run(@NotNull FontTable code) {
        this.stackSize = 0;
        this.callDepth = 0;
        this.execute(code, 0, false);
    }

    private int pop() {
        return (this.stackSize == 0) ? 0 : this.stack[--this.stackSize];
    }

    private void push(int value) {
        if (this.stackSize == this.stack.length) throw new InvalidProgramException("stack is full");
        this.stack[this.stackSize++] = value;
    }

    private void push(boolean value) {
        this.push(value ? 1 : 0);
    }

    /**
     * @param function If it ends with <code>ENDF</code>.
     */
    private void execute(@NotNull FontTable code, int position, boolean function) {
        while (position < code.length()) {
            if (--this.budget < 0) throw new InvalidProgramException("runs too long");
            int start = position;
            int instruction = code.u8(position++);
            if (instruction >= 0xC0) {
                if (instruction >= 0xE0) {
                    int distance = this.getControlValue(this.pop());
                    this.points.moveByControlValue(this.pop(), distance, instruction);
                } else {
                    this.points.moveByOriginalDistance(this.pop(), instruction);
                }
                continue;
            }
            if (instruction >= 0xB0 || instruction == 0x40 || instruction == 0x41) {
                position = this.pushData(code, start);
                continue;
            }
            switch (instruction) {
                // ELSE after a condition that was true
                case 0x1B -> position = this.skip(code, position, false);
                // JMPR
                case 0x1C -> position = jump(start, this.pop());
                // LOOPCALL
                case 0x2A -> {
                    int number = this.pop();
                    int count = this.pop();
                    for (int i = 0; i < count; i++) this.call(number);
                }
                // CALL
                case 0x2B -> this.call(this.pop());
                // FDEF and IDEF
                case 0x2C, 0x89 -> {
                    int number = this.pop();
                    boolean valid = number >= 0 && number < ((instruction == 0x2C) ? this.functionCount : INSTRUCTION_COUNT);
                    position = this.defineFunction(code, position, !valid ? -1 : (instruction == 0x2C) ? number : this.functionCount + number);
                }
                // ENDF
                case 0x2D -> {
                    if (function) return;
                    throw new InvalidProgramException("end of a function without a start");
                }
                // IF
                case 0x58 -> {
                    if (this.pop() == 0) position = this.skip(code, position, true);
                }
                // EIF
                case 0x59 -> {
                }
                // JROT and JROF
                case 0x78, 0x79 -> {
                    boolean condition = this.pop() != 0;
                    int distance = this.pop();
                    if (condition == (instruction == 0x78)) position = jump(start, distance);
                }
                default -> {
                    if (!this.executeCalculation(instruction) && !this.executeStateChange(instruction) && !this.executePointInstruction(instruction)) this.callFunction(this.functionCount + instruction);
                }
            }
        }
        if (function) throw new InvalidProgramException("function without an end");
    }

    /**
     * Pushes the numbers that follow an instruction in the code.
     *
     * @return The position behind them.
     */
    private int pushData(@NotNull FontTable code, int start) {
        int end = getEnd(code, start);
        int instruction = code.u8(start);
        boolean words = instruction == 0x41 || instruction >= 0xB8;
        this.budget -= end - start >> 3;
        for (int i = start + ((instruction < 0xB0) ? 2 : 1); i < end; i += words ? 2 : 1) this.push(words ? code.s16(i) : code.u8(i));
        return end;
    }

    /**
     * Where the instruction ends that starts at a position.
     */
    private static int getEnd(@NotNull FontTable code, int start) {
        int instruction = code.u8(start);
        if (instruction == 0x40) return start + 2 + code.u8(start + 1);
        if (instruction == 0x41) return start + 2 + code.u8(start + 1) * 2;
        if (instruction < 0xB0 || instruction > 0xBF) return start + 1;
        int count = (instruction & 7) + 1;
        return start + 1 + ((instruction >= 0xB8) ? count * 2 : count);
    }

    /**
     * Finds the end of a part of a condition that doesn't get executed. Other conditions inside of it get skipped completely.
     *
     * @param stopAtElse If <code>ELSE</code> ends it too.
     */
    private int skip(@NotNull FontTable code, int position, boolean stopAtElse) {
        int depth = 1;
        while (position < code.length() && this.budget-- > 0) {
            int instruction = code.u8(position);
            position = getEnd(code, position);
            if (instruction == 0x58) depth++;
            else if (instruction == 0x59 && --depth == 0 || instruction == 0x1B && depth == 1 && stopAtElse) return position;
        }
        return position;
    }

    /**
     * Remembers a function and goes on behind it.
     *
     * @param number -1 to only skip it.
     * @return The position behind its end.
     */
    private int defineFunction(@NotNull FontTable code, int position, int number) {
        if (this.functionsLocked) throw new InvalidProgramException("function inside of a glyph");
        if (number >= 0) {
            this.functionCode[number] = code;
            this.functionStarts[number] = position;
        }
        while (position < code.length() && this.budget-- > 0) {
            int instruction = code.u8(position);
            position = getEnd(code, position);
            if (instruction == 0x2D) return position;
        }
        throw new InvalidProgramException("function without an end");
    }

    /**
     * Distances of jumps count from the start of their instruction.
     */
    private static int jump(int start, int distance) {
        long target = (long) start + distance;
        if (distance == 0 || target < 0L || target > Integer.MAX_VALUE) throw new InvalidProgramException("jump to nowhere");
        return (int) target;
    }

    private void call(int number) {
        if (number < 0 || number >= this.functionCount) throw new InvalidProgramException("unknown function " + number);
        this.callFunction(number);
    }

    private void callFunction(int number) {
        if (this.functionCode[number] == null) throw new InvalidProgramException("unknown function or instruction " + number);
        if (++this.callDepth > MAX_CALL_DEPTH) throw new InvalidProgramException("too many nested calls");
        this.execute(this.functionCode[number], this.functionStarts[number], true);
        this.callDepth--;
    }

    private int getControlValue(int index) {
        return (index >= 0 && index < this.controlValues.length) ? this.controlValues[index] : 0;
    }

    private void setControlValue(int index, int value) {
        if (index >= 0 && index < this.controlValues.length) this.controlValues[index] = value;
    }

    /**
     * The instructions that only work with the stack, the storage and the control values.
     *
     * @return False if it's another instruction.
     */
    private boolean executeCalculation(int instruction) {
        switch (instruction) {
            // DUP, POP, CLEAR, SWAP, DEPTH, CINDEX and MINDEX
            case 0x20 -> {
                int value = this.pop();
                this.push(value);
                this.push(value);
            }
            case 0x21 -> this.pop();
            case 0x22 -> this.stackSize = 0;
            case 0x23 -> this.moveToTop(2);
            case 0x24 -> this.push(this.stackSize);
            case 0x25 -> {
                int index = this.pop();
                this.push((index > 0 && index <= this.stackSize) ? this.stack[this.stackSize - index] : 0);
            }
            case 0x26 -> this.moveToTop(this.pop());
            // ROLL
            case 0x8A -> this.moveToTop(3);
            // WS and RS
            case 0x42 -> {
                int value = this.pop();
                int index = this.pop();
                if (index >= 0 && index < this.storage.length) this.storage[index] = value;
            }
            case 0x43 -> {
                int index = this.pop();
                this.push((index >= 0 && index < this.storage.length) ? this.storage[index] : 0);
            }
            // WCVTP, RCVT and WCVTF
            case 0x44 -> {
                int value = this.pop();
                this.setControlValue(this.pop(), value);
            }
            case 0x45 -> this.push(this.getControlValue(this.pop()));
            case 0x70 -> {
                int value = FixedMath.multiply16(this.pop(), this.scale);
                this.setControlValue(this.pop(), value);
            }
            // MPPEM and MPS
            case 0x4B, 0x4C -> this.push(this.pixelsPerEm);
            // ODD and EVEN
            case 0x56 -> this.push((this.points.state.round(this.pop()) & 127) == 64);
            case 0x57 -> this.push((this.points.state.round(this.pop()) & 127) == 0);
            // NOT, ABS, NEG, FLOOR and CEILING
            case 0x5C -> this.push(this.pop() == 0);
            case 0x64 -> this.push(Math.abs(this.pop()));
            case 0x65 -> this.push(-this.pop());
            case 0x66 -> this.push(this.pop() & -64);
            case 0x67 -> this.push(this.pop() + 63 & -64);
            // ROUND, and NROUND which does nothing without special devices
            case 0x68, 0x69, 0x6A, 0x6B -> this.push(this.points.state.round(this.pop()));
            case 0x6C, 0x6D, 0x6E, 0x6F -> {
            }
            // DELTAC1 to DELTAC3
            case 0x73, 0x74, 0x75 -> {
                for (int i = this.popCount(2); i > 0; i--) {
                    int index = this.pop();
                    int amount = this.getException(this.pop(), instruction - 0x73);
                    this.setControlValue(index, this.getControlValue(index) + amount);
                }
            }
            // GETINFO
            case 0x88 -> {
                int question = this.pop();
                this.push(((question & ASKS_VERSION) != 0 ? VERSION : 0) | ((question & ASKS_GRAYSCALE) != 0 ? HAS_GRAYSCALE : 0));
            }
            default -> {
                return this.executeComparison(instruction);
            }
        }
        return true;
    }

    /**
     * All instructions that turn two numbers into one.
     */
    private boolean executeComparison(int instruction) {
        boolean known = instruction >= 0x50 && instruction <= 0x55 || instruction == 0x5A || instruction == 0x5B || instruction >= 0x60 && instruction <= 0x63 || instruction == 0x8B || instruction == 0x8C;
        if (!known) return false;
        int second = this.pop();
        int first = this.pop();
        this.push(switch (instruction) {
            case 0x50 -> (first < second) ? 1 : 0;
            case 0x51 -> (first <= second) ? 1 : 0;
            case 0x52 -> (first > second) ? 1 : 0;
            case 0x53 -> (first >= second) ? 1 : 0;
            case 0x54 -> (first == second) ? 1 : 0;
            case 0x55 -> (first != second) ? 1 : 0;
            // AND and OR
            case 0x5A -> (first != 0 && second != 0) ? 1 : 0;
            case 0x5B -> (first != 0 || second != 0) ? 1 : 0;
            // ADD, SUB, DIV and MUL
            case 0x60 -> first + second;
            case 0x61 -> first - second;
            case 0x62 -> {
                if (second == 0) throw new InvalidProgramException("division by 0");
                yield (int) (first * 64L / second);
            }
            case 0x63 -> FixedMath.multiplyDivide(first, second, 64);
            case 0x8B -> Math.max(first, second);
            default -> Math.min(first, second);
        });
        return true;
    }

    /**
     * Moves the number at a position to the top. Position 1 is the top.
     */
    private void moveToTop(int index) {
        if (index <= 0 || index > this.stackSize) return;
        // Only a few numbers in real programs
        this.budget -= index >> 4;
        int start = this.stackSize - index;
        int value = this.stack[start];
        System.arraycopy(this.stack, start + 1, this.stack, start, index - 1);
        this.stack[this.stackSize - 1] = value;
    }

    /**
     * How many groups of numbers follow on the stack.
     */
    private int popCount(int size) {
        return Math.min(this.pop(), this.stackSize / size);
    }

    /**
     * How much something changes at the current size, for the instructions DELTAP and DELTAC. Fonts use them for exceptions at single sizes.
     *
     * @param packed The upper 4 bits tell which size of the group it's for, from 0 to 15. The lower 4 bits are the amount.
     * @param range 0 to 2 for the three groups of 16 sizes. The first group starts at {@link GraphicsState#deltaBase}.
     * @return 0 if it's for another size.
     */
    private int getException(int packed, int range) {
        if ((packed >> 4 & 15) + range * 16 + this.points.state.deltaBase != this.pixelsPerEm) return 0;
        int steps = (packed & 15) - 8;
        // There is no step 0
        if (steps >= 0) steps++;
        return steps * (64 >> Math.max(0, Math.min(this.points.state.deltaShift, 6)));
    }

    /**
     * The instructions that change the {@link GraphicsState}.
     *
     * @return False if it's another instruction.
     */
    private boolean executeStateChange(int instruction) {
        GraphicsState state = this.points.state;
        switch (instruction) {
            // SVTCA, SPVTCA and SFVTCA: the vectors go along an axis, 1 is X
            case 0x00, 0x01 -> {
                this.setProjection(getAxis(instruction));
                this.setFreedom(getAxis(instruction));
            }
            case 0x02, 0x03 -> this.setProjection(getAxis(instruction));
            case 0x04, 0x05 -> this.setFreedom(getAxis(instruction));
            // SPVTL and SFVTL
            case 0x06, 0x07 -> this.setProjection(this.popLine(instruction));
            case 0x08, 0x09 -> this.setFreedom(this.popLine(instruction));
            // SPVFS, SFVFS, GPV, GFV and SFVTPV
            case 0x0A -> this.setProjection(this.popVector());
            case 0x0B -> this.setFreedom(this.popVector());
            case 0x0C -> {
                this.push(state.projectionX);
                this.push(state.projectionY);
            }
            case 0x0D -> {
                this.push(state.freedomX);
                this.push(state.freedomY);
            }
            case 0x0E -> {
                state.freedomX = state.projectionX;
                state.freedomY = state.projectionY;
            }
            // SDPVTL
            case 0x86, 0x87 -> {
                int first = this.pop();
                int second = this.pop();
                int original = this.points.getLine(first, second, (instruction & 1) != 0, true);
                this.setProjection(this.points.getLine(first, second, (instruction & 1) != 0, false));
                state.dualProjectionX = original >> 16;
                state.dualProjectionY = (short) original;
            }
            // SRP0 to SRP2, and SZP0 to SZPS
            case 0x10 -> state.referencePoint0 = this.pop();
            case 0x11 -> state.referencePoint1 = this.pop();
            case 0x12 -> state.referencePoint2 = this.pop();
            case 0x13 -> state.zonePointer0 = this.popZone();
            case 0x14 -> state.zonePointer1 = this.popZone();
            case 0x15 -> state.zonePointer2 = this.popZone();
            case 0x16 -> {
                state.zonePointer0 = this.popZone();
                state.zonePointer1 = state.zonePointer0;
                state.zonePointer2 = state.zonePointer0;
            }
            // SLOOP
            case 0x17 -> state.loop = Math.max(0, this.pop());
            // RTG, RTHG, RTDG, RDTG, RUTG and ROFF
            case 0x18 -> state.setRounding(64, 0, 32);
            case 0x19 -> state.setRounding(64, 32, 32);
            case 0x3D -> state.setRounding(32, 0, 16);
            case 0x7D -> state.setRounding(64, 0, 0);
            case 0x7C -> state.setRounding(64, 0, 63);
            case 0x7A -> state.setRounding(0, 0, 0);
            // SROUND and S45ROUND
            case 0x76 -> state.setPackedRounding(this.pop(), GRID_PERIOD);
            case 0x77 -> state.setPackedRounding(this.pop(), DIAGONAL_GRID_PERIOD);
            // SMD, SCVTCI, SSWCI, SSW, FLIPON, FLIPOFF, SDB and SDS
            case 0x1A -> state.minimumDistance = this.pop();
            case 0x1D -> state.controlValueCutIn = this.pop();
            case 0x1E -> state.singleWidthCutIn = this.pop();
            case 0x1F -> state.singleWidthValue = FixedMath.multiply16(this.pop(), this.scale);
            case 0x4D -> state.autoFlip = true;
            case 0x4E -> state.autoFlip = false;
            case 0x5E -> state.deltaBase = this.pop();
            case 0x5F -> state.deltaShift = this.pop();
            // INSTCTRL
            case 0x8E -> {
                int selector = this.pop();
                int value = this.pop();
                if (selector == 1 || selector == 2) state.instructionControl = state.instructionControl & ~selector | ((value == 0) ? 0 : selector);
            }
            // DEBUG, SANGW, AA, SCANCTRL and SCANTYPE don't change points
            case 0x4F, 0x7E, 0x7F, 0x85, 0x8D -> this.pop();
            default -> {
                return false;
            }
        }
        return true;
    }

    private static int getAxis(int instruction) {
        return ((instruction & 1) != 0) ? FixedMath.ONE_14 << 16 : FixedMath.ONE_14;
    }

    private int popLine(int instruction) {
        int first = this.pop();
        return this.points.getLine(first, this.pop(), (instruction & 1) != 0, false);
    }

    private int popVector() {
        int y = (short) this.pop();
        int x = (short) this.pop();
        double length = Math.sqrt((double) x * x + (double) y * y);
        if (length == 0.0D) return FixedMath.ONE_14 << 16;
        return (int) (x / length * FixedMath.ONE_14) << 16 | (int) (y / length * FixedMath.ONE_14) & 0xFFFF;
    }

    /**
     * @param vector X in the upper and Y in the lower half.
     */
    private void setProjection(int vector) {
        GraphicsState state = this.points.state;
        state.projectionX = vector >> 16;
        state.projectionY = (short) vector;
        state.dualProjectionX = state.projectionX;
        state.dualProjectionY = state.projectionY;
    }

    private void setFreedom(int vector) {
        this.points.state.freedomX = vector >> 16;
        this.points.state.freedomY = (short) vector;
    }

    private int popZone() {
        int zone = this.pop();
        if (zone != 0 && zone != 1) throw new InvalidProgramException("unknown zone " + zone);
        return zone;
    }

    /**
     * The instructions that use points.
     *
     * @return False if it's another instruction.
     */
    private boolean executePointInstruction(int instruction) {
        boolean flag = (instruction & 1) != 0;
        PointInstructions points = this.points;
        // These instructions go through many points
        if (instruction == 0x30 || instruction == 0x31 || instruction >= 0x34 && instruction <= 0x37 || instruction == 0x81 || instruction == 0x82) this.budget -= points.glyph.pointCount + points.twilight.pointCount;
        switch (instruction) {
            // ISECT
            case 0x0F -> {
                int endB = this.pop();
                int startB = this.pop();
                int endA = this.pop();
                int startA = this.pop();
                points.moveToIntersection(this.pop(), startA, endA, startB, endB);
            }
            // ALIGNPTS
            case 0x27 -> {
                int first = this.pop();
                points.alignPoints(first, this.pop());
            }
            // UTP, MDAP and IUP
            case 0x29 -> points.untouch(this.pop());
            case 0x2E, 0x2F -> points.moveToGrid(this.pop(), flag);
            case 0x30, 0x31 -> points.interpolateUntouched(flag);
            // SHC and SHZ
            case 0x34, 0x35 -> points.shiftContour(this.pop(), flag);
            case 0x36, 0x37 -> {
                this.popZone();
                points.shiftZone(flag);
            }
            // MSIRP, MIAP, SCFS, GC and MD
            case 0x3A, 0x3B -> {
                int distance = this.pop();
                points.moveToDistance(this.pop(), distance, flag);
            }
            case 0x3E, 0x3F -> {
                int position = this.getControlValue(this.pop());
                points.moveToPosition(this.pop(), position, flag);
            }
            case 0x48 -> {
                int value = this.pop();
                points.setCoordinate(this.pop(), value);
            }
            case 0x46, 0x47 -> this.push(points.getCoordinate(this.pop(), flag));
            case 0x49, 0x4A -> {
                int first = this.pop();
                this.push(points.measureDistance(first, this.pop(), !flag));
            }
            // DELTAP1 to DELTAP3
            case 0x5D -> this.movePointsForSize(0);
            case 0x71, 0x72 -> this.movePointsForSize(instruction - 0x70);
            // FLIPRGON and FLIPRGOFF
            case 0x81, 0x82 -> {
                int last = this.pop();
                points.setOnCurve(this.pop(), last, flag);
            }
            default -> {
                return this.executeLoopInstruction(instruction);
            }
        }
        return true;
    }

    private void movePointsForSize(int range) {
        for (int i = this.popCount(2); i > 0; i--) {
            int point = this.pop();
            int amount = this.getException(this.pop(), range);
            if (amount != 0) this.points.moveByAmount(point, amount);
        }
    }

    /**
     * The instructions that repeat as often as <code>SLOOP</code> said, with another point every time.
     */
    private boolean executeLoopInstruction(int instruction) {
        if ((instruction < 0x32 || instruction > 0x33) && instruction != 0x38 && instruction != 0x39 && instruction != 0x3C && instruction != 0x80) return false;
        int amount = (instruction == 0x38) ? this.pop() : 0;
        int count = Math.min(this.points.state.loop, this.stackSize);
        this.budget -= count;
        for (int i = 0; i < count; i++) {
            int point = this.pop();
            switch (instruction) {
                // SHP, SHPIX, IP, ALIGNRP and FLIPPT
                case 0x32, 0x33 -> this.points.shiftPoint(point, instruction == 0x33);
                case 0x38 -> this.points.shiftByPixels(point, amount);
                case 0x39 -> this.points.interpolate(point);
                case 0x3C -> this.points.alignToReference(point);
                default -> this.points.flip(point);
            }
        }
        this.points.state.loop = 1;
        return true;
    }

}
