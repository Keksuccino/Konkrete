package de.keksuccino.persephone.condition.conditions;

import com.mojang.blaze3d.platform.Window;
import de.keksuccino.persephone.condition.Condition;
import de.keksuccino.persephone.condition.ConditionContext;
import de.keksuccino.persephone.parameter.ParameterValues;
import de.keksuccino.persephone.testing.TestInstances;
import net.minecraft.client.Minecraft;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.lang.reflect.Field;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Only for the size of the window, because the fullscreen state and the GUI scale need mixins, which don't exist in tests.
 */
class WindowConditionsTest {

    private static Field minecraftInstance;
    private static Object previousMinecraft;

    @BeforeAll
    static void createWindow() throws ReflectiveOperationException {
        Window window = TestInstances.allocate(Window.class);
        window.setWidth(800);
        window.setHeight(600);
        Minecraft minecraft = TestInstances.allocate(Minecraft.class);
        Field windowField = Minecraft.class.getDeclaredField("window");
        windowField.setAccessible(true);
        windowField.set(minecraft, window);
        minecraftInstance = Minecraft.class.getDeclaredField("instance");
        minecraftInstance.setAccessible(true);
        previousMinecraft = minecraftInstance.get(null);
        minecraftInstance.set(null, minecraft);
    }

    @AfterAll
    static void removeWindow() throws IllegalAccessException {
        minecraftInstance.set(null, previousMinecraft);
    }

    @ParameterizedTest
    @ValueSource(strings = {"%d", "%d.0", " %d ", "1, %d", "1.0,%d.0"})
    void sizesCanBeWholeNumbersAndDecimals(String value) {
        assertTrue(isMet(WindowConditions.WINDOW_WIDTH, "width", value.formatted(800)));
        assertFalse(isMet(WindowConditions.WINDOW_WIDTH, "width", value.formatted(600)));
        assertTrue(isMet(WindowConditions.WINDOW_HEIGHT, "height", value.formatted(600)));
        assertFalse(isMet(WindowConditions.WINDOW_HEIGHT, "height", value.formatted(800)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", ",", "nonsense", "800.5"})
    void sizesThatMakeNoSenseAreNeverMet(String value) {
        assertFalse(isMet(WindowConditions.WINDOW_WIDTH, "width", value));
    }

    @ParameterizedTest
    @ValueSource(strings = {"599", "599.0", "599.5", " 599 "})
    void biggerThanSmallerSizes(String value) {
        assertTrue(isMet(WindowConditions.WINDOW_WIDTH_BIGGER_THAN, "width", value));
        assertTrue(isMet(WindowConditions.WINDOW_HEIGHT_BIGGER_THAN, "height", value));
    }

    @ParameterizedTest
    @ValueSource(strings = {"800", "800.0", "801", "", "nonsense"})
    void notBiggerThanTheSameSizeAndNonsense(String value) {
        assertFalse(isMet(WindowConditions.WINDOW_WIDTH_BIGGER_THAN, "width", value));
        assertFalse(isMet(WindowConditions.WINDOW_HEIGHT_BIGGER_THAN, "height", value));
    }

    private static boolean isMet(Condition condition, String parameter, String value) {
        return condition.isMet(new ParameterValues(Map.of(parameter, value)), ConditionContext.DEFAULT);
    }

}
