package de.keksuccino.persephone.rendering.glsl;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.nio.ByteBuffer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A uniform that a shader declares in its code and that has no meaning for the renderer, so a mod has to set its value. See {@link GlslUniformSource}.
 *
 * <p><b>Values can only get set while {@link GlslUniformSource#provide(GlslUniform)} runs.</b> At any other time, the {@code set} methods throw an {@link IllegalStateException}. Use
 * {@link GlslShader#setUniform(String, float...)} everywhere else.</p>
 *
 * <p>All methods that set a value convert it to the type of the uniform: decimals lose everything behind the dot for {@code int}, and everything except 0 is {@code true} for {@code bool}.
 * Vectors, matrices (column by column) and arrays take one number after the other. Missing numbers are 0, and numbers that are too much get ignored.</p>
 */
public final class GlslUniform {

    private static final Pattern VECTOR_PATTERN = Pattern.compile("([biu]?)vec([2-4])");
    private static final Pattern MATRIX_PATTERN = Pattern.compile("mat([2-4])(?:x([2-4]))?");

    private final String type;
    private final String name;
    private final int arrayLength;
    private final NumberType numberType;
    private final int columns;
    private final int rows;
    private final int offset;
    private final int stride;
    @Nullable
    private ByteBuffer target;

    /**
     * @param offset The first free byte in front of the uniform. The uniform starts at the next position that fits its alignment.
     * @throws IllegalArgumentException If the type is not supported.
     */
    GlslUniform(@NotNull String type, @NotNull String name, int arrayLength, int offset) {
        this.type = type;
        this.name = name;
        this.arrayLength = arrayLength;
        Matcher vector = VECTOR_PATTERN.matcher(type);
        Matcher matrix = MATRIX_PATTERN.matcher(type);
        if (vector.matches()) {
            this.numberType = NumberType.byPrefix(vector.group(1));
            this.columns = 1;
            this.rows = Integer.parseInt(vector.group(2));
        } else if (matrix.matches()) {
            this.numberType = NumberType.FLOAT;
            this.columns = Integer.parseInt(matrix.group(1));
            this.rows = (matrix.group(2) == null) ? this.columns : Integer.parseInt(matrix.group(2));
        } else {
            this.numberType = switch (type) {
                case "float" -> NumberType.FLOAT;
                case "int" -> NumberType.INT;
                case "uint" -> NumberType.UINT;
                case "bool" -> NumberType.BOOL;
                default -> throw new IllegalArgumentException("The uniform '" + name + "' has the type " + type + ", which is not supported.");
            };
            this.columns = 1;
            this.rows = 1;
        }
        // The std140 rules: everything starts at a multiple of its size, a vec3 takes the place of a vec4, and matrix columns and the elements of arrays always take 16 bytes.
        // Only what comes after a vec3 is allowed to use its unused last 4 bytes.
        boolean aligned = (arrayLength > 0) || (this.columns > 1) || (this.rows > 2);
        int alignment = aligned ? 16 : (this.rows * 4);
        this.offset = Math.ceilDiv(offset, alignment) * alignment;
        this.stride = this.columns * 16;
    }

    @NotNull
    public String getName() {
        return this.name;
    }

    /**
     * The type from the code, for example {@code vec3}.
     */
    @NotNull
    public String getType() {
        return this.type;
    }

    /**
     * 0 if the uniform is no array.
     */
    public int getArrayLength() {
        return this.arrayLength;
    }

    public void set(boolean value) {
        this.put(0, value ? 1 : 0);
    }

    public void set(int value) {
        this.put(0, value);
    }

    public void set(float value) {
        this.put(0, value);
    }

    public void set(float x, float y) {
        this.put(0, x);
        this.put(1, y);
    }

    public void set(float x, float y, float z) {
        this.set(x, y);
        this.put(2, z);
    }

    public void set(float x, float y, float z, float w) {
        this.set(x, y, z);
        this.put(3, w);
    }

    /**
     * Sets all numbers of a vector, a matrix (column by column) or an array. Missing numbers are 0, and numbers that are too much get ignored. Only works while
     * {@link GlslUniformSource#provide(GlslUniform)} runs.
     */
    public void set(float @NotNull [] values) {
        for (int i = 0; i < values.length; i++) {
            this.put(i, values[i]);
        }
    }

    /**
     * Sets all numbers of a vector, a matrix (column by column) or an array. Missing numbers are 0, and numbers that are too much get ignored. Only works while
     * {@link GlslUniformSource#provide(GlslUniform)} runs.
     */
    public void set(int @NotNull [] values) {
        for (int i = 0; i < values.length; i++) {
            this.put(i, values[i]);
        }
    }

    private void put(int index, float value) {
        int position = this.getPosition(index);
        if (position < 0) return;
        switch (this.numberType) {
            case FLOAT -> this.getTarget().putFloat(position, value);
            case INT -> this.getTarget().putInt(position, (int)value);
            case UINT -> this.getTarget().putInt(position, (int)(long)value);
            case BOOL -> this.getTarget().putInt(position, (value != 0.0F) ? 1 : 0);
        }
    }

    private void put(int index, int value) {
        int position = this.getPosition(index);
        if (position < 0) return;
        switch (this.numberType) {
            case FLOAT -> this.getTarget().putFloat(position, value);
            case INT, UINT -> this.getTarget().putInt(position, value);
            case BOOL -> this.getTarget().putInt(position, (value != 0) ? 1 : 0);
        }
    }

    /**
     * @return Where the number is in the buffer, or -1 if the uniform doesn't have that many numbers.
     */
    private int getPosition(int index) {
        int numbersPerElement = this.columns * this.rows;
        int element = index / numbersPerElement;
        if (element >= Math.max(1, this.arrayLength)) return -1;
        int numberInElement = index % numbersPerElement;
        return this.offset + (element * this.stride) + ((numberInElement / this.rows) * 16) + ((numberInElement % this.rows) * 4);
    }

    @NotNull
    private ByteBuffer getTarget() {
        if (this.target == null) throw new IllegalStateException("The uniform '" + this.name + "' can only get set while its shader asks for the value");
        return this.target;
    }

    /**
     * Has to be called with a buffer that only contains zeros before the value gets set, and with NULL afterwards.
     */
    void setTarget(@Nullable ByteBuffer target) {
        this.target = target;
    }

    int getOffset() {
        return this.offset;
    }

    /**
     * The position of the first byte after the uniform. Is a long, because the length of arrays comes from the code of the shader and can be any number.
     */
    long getEnd() {
        if ((this.arrayLength > 0) || (this.columns > 1)) return this.offset + ((long)Math.max(1, this.arrayLength) * this.stride);
        return this.offset + (this.rows * 4L);
    }

    /**
     * True if both have the same type, whatever their names and positions are.
     */
    boolean hasSameTypeAs(@NotNull GlslUniform other) {
        return this.type.equals(other.type) && (this.arrayLength == other.arrayLength);
    }

    @NotNull
    String toCode() {
        return this.type + " " + this.name + ((this.arrayLength > 0) ? ("[" + this.arrayLength + "]") : "") + ";";
    }

    private enum NumberType {

        FLOAT,
        INT,
        UINT,
        BOOL;

        @NotNull
        private static NumberType byPrefix(@NotNull String prefix) {
            return switch (prefix) {
                case "i" -> INT;
                case "u" -> UINT;
                case "b" -> BOOL;
                default -> FLOAT;
            };
        }

    }

}
