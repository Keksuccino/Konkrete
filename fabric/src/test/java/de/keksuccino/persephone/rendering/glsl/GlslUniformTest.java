package de.keksuccino.persephone.rendering.glsl;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * {@link GlslCompilationTest} already checks the positions of all types.
 */
class GlslUniformTest {

    @Test
    void valuesGetConvertedToTheTypeOfTheUniform() {
        assertArrayEquals(new float[]{2.0F, 0.0F, 0.0F, 0.0F}, writeFloats("float", 0, uniform -> uniform.set(2)));
        assertArrayEquals(new float[]{1.0F, 0.0F, 0.0F, 0.0F}, writeFloats("float", 0, uniform -> uniform.set(true)));
        assertArrayEquals(new int[]{-2, 0, 0, 0}, writeInts("int", 0, uniform -> uniform.set(-2.9F)));
        assertArrayEquals(new int[]{(int)3_000_000_000L, 0, 0, 0}, writeInts("uint", 0, uniform -> uniform.set(3.0E9F)));
        assertArrayEquals(new int[]{1, 0, 0, 0}, writeInts("bool", 0, uniform -> uniform.set(0.5F)));
        assertArrayEquals(new int[]{1, 0, 1, 0}, writeInts("bvec3", 0, uniform -> uniform.set(new int[]{7, 0, -1})));
        // Too big to be exact as a float
        assertArrayEquals(new int[]{16_777_217, 0, 0, 0}, writeInts("int", 0, uniform -> uniform.set(16_777_217)));
    }

    @Test
    void missingNumbersAreZeroAndTooManyGetIgnored() {
        assertArrayEquals(new float[]{1.0F, 2.0F, 0.0F, 0.0F}, writeFloats("vec3", 0, uniform -> uniform.set(1.0F, 2.0F)));
        assertArrayEquals(new float[]{1.0F, 2.0F, 0.0F, 0.0F}, writeFloats("vec2", 0, uniform -> uniform.set(1.0F, 2.0F, 3.0F, 4.0F)));
    }

    @Test
    void matricesAndArraysUseOneRowOfFourPerColumn() {
        assertArrayEquals(new float[]{1.0F, 2.0F, 0.0F, 0.0F, 3.0F, 4.0F, 0.0F, 0.0F}, writeFloats("mat2", 0, uniform -> uniform.set(new float[]{1.0F, 2.0F, 3.0F, 4.0F, 5.0F})));
        assertArrayEquals(new float[]{1.0F, 0.0F, 0.0F, 0.0F, 2.0F, 0.0F, 0.0F, 0.0F}, writeFloats("float", 2, uniform -> uniform.set(1.0F, 2.0F, 3.0F)));
    }

    @Test
    void canNotGetSetOutsideOfTheCall() {
        assertThrows(IllegalStateException.class, () -> new GlslUniform("float", "value", 0, 0).set(1.0F));
    }

    @Test
    void ownValuesWinAgainstTheSource() {
        GlslUniformValues values = new GlslUniformValues();
        float[] changedLater = {1.0F, 2.0F};
        values.set("first", changedLater);
        changedLater[0] = 9.0F;
        values.set("notInTheShader", new int[]{5});
        values.setSource(uniform -> uniform.set(uniform.getName().equals("second") ? 3.0F : 4.0F));
        List<GlslUniform> uniforms = List.of(new GlslUniform("vec2", "first", 0, 0), new GlslUniform("float", "second", 0, 8));
        ByteBuffer target = createBuffer(16);
        values.write(uniforms, target);
        assertArrayEquals(new float[]{1.0F, 2.0F, 3.0F, 0.0F}, readFloats(target));

        values.set("first", new float[]{5.0F, 6.0F});
        values.set("second", new int[]{7});
        target = createBuffer(16);
        values.write(uniforms, target);
        assertArrayEquals(new float[]{5.0F, 6.0F, 7.0F, 0.0F}, readFloats(target));

        values.remove("first");
        values.remove("second");
        target = createBuffer(16);
        values.write(uniforms, target);
        assertArrayEquals(new float[]{4.0F, 0.0F, 3.0F, 0.0F}, readFloats(target));
        assertThrows(IllegalStateException.class, () -> uniforms.getFirst().set(1.0F));
    }

    @Test
    void environmentsRejectInvalidNames() {
        assertThrows(IllegalArgumentException.class, () -> GlslEnvironment.builder("my_", "MyMod"));
        assertThrows(IllegalArgumentException.class, () -> GlslEnvironment.builder("my", ""));
        GlslEnvironment.Builder builder = GlslEnvironment.builder("my", "MyMod").uniform("float", "myHealth");
        for (String name : List.of("myHealth", "iTime", "myOpacity", "a b", "1st")) {
            assertThrows(IllegalArgumentException.class, () -> builder.uniform("float", name), name);
        }
        assertThrows(IllegalArgumentException.class, () -> builder.uniform("sampler2D", "image"));
        assertEquals(builder.build(), GlslEnvironment.builder("my", "MyMod").uniform("float", "myHealth").build());
    }

    private static float @NotNull [] writeFloats(@NotNull String type, int arrayLength, @NotNull Consumer<GlslUniform> action) {
        return readFloats(write(type, arrayLength, action));
    }

    private static int @NotNull [] writeInts(@NotNull String type, int arrayLength, @NotNull Consumer<GlslUniform> action) {
        ByteBuffer buffer = write(type, arrayLength, action);
        int[] result = new int[buffer.capacity() / 4];
        buffer.asIntBuffer().get(result);
        return result;
    }

    @NotNull
    private static ByteBuffer write(@NotNull String type, int arrayLength, @NotNull Consumer<GlslUniform> action) {
        GlslUniform uniform = new GlslUniform(type, "value", arrayLength, 0);
        ByteBuffer buffer = createBuffer((int)Math.ceilDiv(uniform.getEnd(), 16L) * 16);
        uniform.setTarget(buffer);
        action.accept(uniform);
        return buffer;
    }

    @NotNull
    private static ByteBuffer createBuffer(int size) {
        return ByteBuffer.allocate(size).order(ByteOrder.nativeOrder());
    }

    private static float @NotNull [] readFloats(@NotNull ByteBuffer buffer) {
        float[] result = new float[buffer.capacity() / 4];
        buffer.asFloatBuffer().get(result);
        return result;
    }

}
