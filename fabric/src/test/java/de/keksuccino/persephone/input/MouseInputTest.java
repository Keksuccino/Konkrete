package de.keksuccino.persephone.input;

import com.mojang.blaze3d.platform.InputConstants;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MouseInputTest {

    @AfterEach
    void releaseAll() {
        MouseInput.releaseAll();
    }

    @Test
    void tracksEveryButtonOnItsOwn() {
        MouseInput.trackButton(InputConstants.MOUSE_BUTTON_LEFT, InputConstants.PRESS);
        MouseInput.trackButton(InputConstants.MOUSE_BUTTON_RIGHT, InputConstants.PRESS);
        assertTrue(MouseInput.isLeftDown());
        assertTrue(MouseInput.isRightDown());
        assertFalse(MouseInput.isMiddleDown());

        MouseInput.trackButton(InputConstants.MOUSE_BUTTON_LEFT, InputConstants.RELEASE);
        assertFalse(MouseInput.isLeftDown());
        assertTrue(MouseInput.isRightDown());
    }

    @Test
    void supportsAllButtonsOfSdl() {
        MouseInput.trackButton(32, InputConstants.PRESS);
        assertTrue(MouseInput.isDown(32));
        assertFalse(MouseInput.isDown(31));
    }

    // Java only uses the lowest 5 bits when shifting, so without a check, 33 would be the left button
    @ParameterizedTest
    @ValueSource(ints = {Integer.MIN_VALUE, -31, -1, 0, 33, 65})
    void impossibleButtonsAreNeverDown(int button) {
        MouseInput.trackButton(button, InputConstants.PRESS);
        assertFalse(MouseInput.isDown(button));
        assertFalse(MouseInput.isLeftDown());
        assertEquals(0, MouseInput.getClicksPerSecond(button));
    }

    @Test
    void losingTheFocusReleasesAllButtonsBeforeListenersRun() {
        AtomicInteger calls = new AtomicInteger();
        MouseInput.trackButton(InputConstants.MOUSE_BUTTON_LEFT, InputConstants.PRESS);
        InputHook.Listener listener = InputHooks.onFocusLost(() -> {
            assertFalse(MouseInput.isLeftDown());
            calls.incrementAndGet();
        });
        InputDispatcher.loseFocus();
        listener.remove();
        InputDispatcher.loseFocus();
        assertEquals(1, calls.get());
        assertFalse(MouseInput.isLeftDown());
    }

    @Test
    void convertsWindowCoordinatesWithPixelDensityAndFractionalScale() {
        // A display with two pixels per window coordinate and a GUI scale of 2.5
        assertEquals(80.0D, MouseInput.toGuiUnits(100.0D, 1600, 800, 2.5D));
        assertEquals(-0.5D, MouseInput.toGuiUnits(-1.0D, 800, 800, 2.0D));
        // Minimized window
        assertEquals(0.0D, MouseInput.toGuiUnits(100.0D, 0, 0, 2.0D));
    }

}
