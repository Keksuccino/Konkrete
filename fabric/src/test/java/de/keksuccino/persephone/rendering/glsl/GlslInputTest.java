package de.keksuccino.persephone.rendering.glsl;

import com.mojang.blaze3d.platform.InputConstants;
import de.keksuccino.persephone.input.TestInput;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3x2f;
import org.junit.jupiter.api.Test;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GlslInputTest {

    /** 100x50 GUI units at 10, 20 with a scale of 2. */
    private static final GlslArea AREA = GlslArea.create(new Matrix3x2f(), 10.0F, 20.0F, 100.0F, 50.0F, null, 2.0D, 800, 600);

    private final GlslInputTracker tracker = new GlslInputTracker();
    private final GlslInputUniforms uniforms = new GlslInputUniforms();

    @Test
    void shadersCountTheRightButtonBeforeTheMiddleOne() {
        int[] gameButtons = {InputConstants.MOUSE_BUTTON_LEFT, InputConstants.MOUSE_BUTTON_RIGHT, InputConstants.MOUSE_BUTTON_MIDDLE, InputConstants.MOUSE_BUTTON_4};
        for (int button = 0; button < gameButtons.length; button++) {
            assertEquals(button, GlslInputTracker.toShaderButton(gameButtons[button]));
            assertEquals(gameButtons[button], GlslInputTracker.toGameButton(button));
        }
        // More buttons than shaders know
        this.tracker.pressButton(GlslInputTracker.toShaderButton(InputConstants.MOUSE_BUTTON_5), 0.0D, 0.0D);
        this.tracker.releaseButton(GlslInputTracker.toShaderButton(0));
        assertArrayEquals(new int[]{0, 0, 0, 0}, this.writeInts("mcMouseClickCount", null));
    }

    @Test
    void clicksWithoutAnEventStillCount() {
        this.tracker.syncButtons(button -> button == InputConstants.MOUSE_BUTTON_LEFT, 5.0D, 6.0D);
        this.tracker.syncButtons(button -> button == InputConstants.MOUSE_BUTTON_LEFT, 7.0D, 8.0D);
        assertTrue(this.tracker.isButtonDown(0));
        assertEquals(1, this.tracker.getClickCount(0));
        assertEquals(5.0D, this.tracker.getClickX());
        this.tracker.syncButtons(button -> false, 7.0D, 8.0D);
        assertFalse(this.tracker.isButtonDown(0));
        assertEquals(1, this.tracker.getReleaseCount(0));
    }

    @Test
    void theClickPositionIsPositiveWhileTheButtonIsHeld() {
        this.tracker.pressButton(0, 20.0D, 60.0D);
        assertArrayEquals(new float[]{40.0F, 40.0F, 20.0F, 20.0F}, this.writeMouse(30.0D, 50.0D, false));
        this.tracker.releaseButton(0);
        assertArrayEquals(new float[]{60.0F, 60.0F, -20.0F, -20.0F}, this.writeMouse(40.0D, 40.0D, false));
    }

    @Test
    void thePositionCanDependOnTheHeldButton() {
        assertArrayEquals(new float[]{0.0F, 0.0F, -0.0F, -0.0F}, this.writeMouse(30.0D, 50.0D, true));
        this.tracker.pressButton(0, 20.0D, 60.0D);
        this.tracker.releaseButton(0);
        // The click was shorter than a frame
        assertArrayEquals(new float[]{20.0F, 20.0F, -20.0F, -20.0F}, this.writeMouse(30.0D, 50.0D, true));
        this.tracker.pressButton(0, 20.0D, 60.0D);
        assertArrayEquals(new float[]{40.0F, 40.0F, 20.0F, 20.0F}, this.writeMouse(30.0D, 50.0D, true));
        this.tracker.releaseButton(0);
        assertArrayEquals(new float[]{40.0F, 40.0F, -20.0F, -20.0F}, this.writeMouse(70.0D, 30.0D, true));
    }

    @Test
    void movementAndScrollingOnlyCountForOneFrame() {
        this.tracker.scroll(0.0D, 3.0D);
        this.tracker.move(5.0D, 5.0D);
        // Nothing of that is new for a shader that just started
        assertArrayEquals(new float[]{0.0F, 0.0F}, this.writeFloats("mcMouseScroll", 2));
        this.tracker.scroll(0.0D, 1.0D);
        this.tracker.scroll(0.0D, 1.0D);
        this.tracker.move(4.0D, 3.0D);
        ByteBuffer target = this.write(this.tracker, 0.0D, 0.0D, false);
        assertArrayEquals(new float[]{0.0F, 2.0F}, readFloats(target, "mcMouseScroll", 2));
        assertArrayEquals(new float[]{0.0F, 5.0F}, readFloats(target, "mcMouseScrollTotal", 2));
        // Shaders count from the bottom, and in pixels
        assertArrayEquals(new float[]{8.0F, -6.0F}, readFloats(target, "mcMouseDelta", 2));
        assertArrayEquals(new float[]{0.0F, 0.0F}, this.writeFloats("mcMouseScroll", 2));
    }

    @Test
    void keysKeepTheirNumbers() {
        assertArrayEquals(new int[]{-1, -1, 0, 0}, this.writeInts("mcKeyEvent", this.tracker));
        this.tracker.changeKey(InputConstants.KEY_Z, InputConstants.KEYCODE_Z, InputConstants.MOD_SHIFT, GlslInputTracker.KEY_REPEATED);
        this.tracker.typeCharacter(0x1F600);
        assertArrayEquals(new int[]{InputConstants.KEY_Z, InputConstants.KEYCODE_Z, InputConstants.MOD_SHIFT, 2}, this.writeInts("mcKeyEvent", this.tracker));
        assertArrayEquals(new int[]{0x1F600, 0, 0, 0}, this.writeInts("mcCharEvent", this.tracker));
    }

    @Test
    void shadersSeeTheInputFromBeforeTheyExisted() {
        GlslInputTracker.startListening();
        TestInput.click(InputConstants.MOUSE_BUTTON_RIGHT, 5.0D, 5.0D);
        TestInput.click(InputConstants.MOUSE_BUTTON_LEFT, 20.0D, 60.0D);
        TestInput.pressKey(InputConstants.KEY_Z, InputConstants.KEYCODE_Z);
        ByteBuffer target = this.write(GlslInputTracker.INSTANCE, 30.0D, 50.0D, true);
        assertArrayEquals(new int[]{1, 1, 0, 0}, readInts(target, "mcMouseClickCount"));
        assertArrayEquals(new int[]{1, 1, 0, 0}, readInts(target, "mcMouseReleaseCount"));
        assertArrayEquals(new float[]{20.0F, 20.0F, -20.0F, -20.0F}, readFloats(target, "iMouse", 4));
        assertEquals(InputConstants.KEY_Z, readInts(target, "mcKeyEvent")[0]);
        assertEquals(1, GlslInputTracker.INSTANCE.getKeyEventCount());
    }

    @Test
    void shadersWithoutInputSeeNothing() {
        this.tracker.pressButton(0, 20.0D, 60.0D);
        this.tracker.changeKey(1, 1, 1, GlslInputTracker.KEY_PRESSED);
        ByteBuffer target = this.write(null, 30.0D, 50.0D, true);
        assertArrayEquals(new float[]{0.0F, 0.0F, 0.0F, 0.0F}, readFloats(target, "iMouse", 4));
        assertArrayEquals(new float[]{0.0F, 0.0F, 0.0F, 0.0F}, readFloats(target, "mcMouse", 4));
        assertArrayEquals(new int[]{-1, -1, 0, 0}, readInts(target, "mcKeyEvent"));
        assertEquals(-1, readInts(target, "mcCharEvent")[0]);
    }

    private float @NotNull [] writeMouse(double mouseX, double mouseY, boolean onlyWhileHeld) {
        return readFloats(this.write(this.tracker, mouseX, mouseY, onlyWhileHeld), "iMouse", 4);
    }

    private float @NotNull [] writeFloats(@NotNull String uniform, int count) {
        return readFloats(this.write(this.tracker, 0.0D, 0.0D, false), uniform, count);
    }

    private int @NotNull [] writeInts(@NotNull String uniform, @Nullable GlslInputTracker tracker) {
        return readInts(this.write(tracker, 0.0D, 0.0D, false), uniform);
    }

    @NotNull
    private ByteBuffer write(@Nullable GlslInputTracker tracker, double mouseX, double mouseY, boolean onlyWhileHeld) {
        ByteBuffer target = ByteBuffer.allocate(GlslEnvironment.DEFAULT.getUniformsEnd()).order(ByteOrder.nativeOrder());
        this.uniforms.update(tracker, AREA, mouseX, mouseY);
        this.uniforms.write(target, AREA, onlyWhileHeld);
        return target;
    }

    private static float @NotNull [] readFloats(@NotNull ByteBuffer buffer, @NotNull String uniform, int count) {
        float[] result = new float[count];
        for (int i = 0; i < count; i++) result[i] = buffer.getFloat(GlslEnvironment.DEFAULT.getUniform(uniform).getOffset() + (i * 4));
        return result;
    }

    private static int @NotNull [] readInts(@NotNull ByteBuffer buffer, @NotNull String uniform) {
        int[] result = new int[4];
        for (int i = 0; i < result.length; i++) result[i] = buffer.getInt(GlslEnvironment.DEFAULT.getUniform(uniform).getOffset() + (i * 4));
        return result;
    }

}
