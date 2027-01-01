package de.keksuccino.persephone.condition.conditions;

import com.mojang.blaze3d.platform.InputConstants;
import de.keksuccino.persephone.input.MouseInput;
import de.keksuccino.persephone.parameter.ParameterValues;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InputConditionsTest {

    @AfterEach
    void releaseButtons() {
        for (int button : new int[] {InputConstants.MOUSE_BUTTON_LEFT, InputConstants.MOUSE_BUTTON_MIDDLE, InputConstants.MOUSE_BUTTON_RIGHT}) MouseInput.trackButton(button, InputConstants.RELEASE);
    }

    // The middle button has the number 2 and the right one 3, which is easy to mix up
    @ParameterizedTest
    @CsvSource({"left, 1", "middle, 2", "right, 3"})
    void everyButtonOnlyCountsForItself(String name, int button) {
        MouseInput.trackButton(button, InputConstants.PRESS);
        for (String other : new String[] {"left", "middle", "right"}) assertEquals(other.equals(name), isButtonDown(other));
    }

    @Test
    void onlyMissingButtonsAreTheLeftOne() {
        MouseInput.trackButton(InputConstants.MOUSE_BUTTON_LEFT, InputConstants.PRESS);
        assertTrue(InputConditions.isMouseButtonDown(new ParameterValues()));
        assertFalse(isButtonDown(""));
        assertFalse(isButtonDown("none"));
    }

    // The same number is another key in other versions of Minecraft
    @ParameterizedTest
    @ValueSource(strings = {"71", "-1", "-1:-1", "G", "key.jump"})
    void warnsAboutEverythingThatIsNoKeyName(String value) {
        assertFalse(InputConditions.KEY.isValid(value));
    }

    @ParameterizedTest
    @ValueSource(strings = {"key.keyboard.g", " key.keyboard.left.shift ", "key.mouse.left", "key.mouse.9"})
    void acceptsKeyNames(String value) {
        assertTrue(InputConditions.KEY.isValid(value));
    }

    private static boolean isButtonDown(String name) {
        return InputConditions.isMouseButtonDown(new ParameterValues(Map.of("button", name)));
    }

}
