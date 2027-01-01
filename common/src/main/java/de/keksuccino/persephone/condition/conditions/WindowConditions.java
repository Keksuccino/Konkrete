package de.keksuccino.persephone.condition.conditions;

import com.mojang.blaze3d.platform.Window;
import de.keksuccino.persephone.condition.Condition;
import de.keksuccino.persephone.condition.NumberComparison;
import de.keksuccino.persephone.condition.SimpleCondition;
import de.keksuccino.persephone.parameter.NumberUnit;
import de.keksuccino.persephone.parameter.Parameter;
import de.keksuccino.persephone.parameter.ParameterType;
import de.keksuccino.persephone.parameter.ParameterValues;
import de.keksuccino.persephone.registry.Availability;
import de.keksuccino.persephone.registry.Category;
import de.keksuccino.persephone.window.GameWindow;
import de.keksuccino.persephone.window.GuiScale;
import net.minecraft.client.Minecraft;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.function.Predicate;

/**
 * Conditions about the game window. Only for the client.
 *
 * <p>They only read single fields of the window, which is safe in every thread. Sizes are in real pixels, which can be more than the system shows on screens with a high resolution.</p>
 */
final class WindowConditions {

    private static final Parameter WIDTH = pixels("width").defaultValue("1920").build();
    private static final Parameter WIDTHS = pixels("width").list().defaultValue("1920").example("1920, 2560").build();
    private static final Parameter HEIGHT = pixels("height").defaultValue("1080").build();
    private static final Parameter HEIGHTS = pixels("height").list().defaultValue("1080").example("1080, 1440").build();
    private static final Parameter SCALE = Parameter.builder("scale", ParameterType.DECIMAL).min(0).step(0.5D).defaultValue("2").example("1.5").build();

    static final Condition FULLSCREEN = builder("is_fullscreen", values -> GameWindow.isFullscreen()).build();
    static final Condition WINDOW_WIDTH = builder("is_window_width", values -> values.containsNumber(WIDTHS, getWindow().getWidth())).parameter(WIDTHS).build();
    static final Condition WINDOW_HEIGHT = builder("is_window_height", values -> values.containsNumber(HEIGHTS, getWindow().getHeight())).parameter(HEIGHTS).build();
    static final Condition WINDOW_WIDTH_BIGGER_THAN = builder("is_window_width_bigger_than", values -> isBigger(getWindow().getWidth(), values.getValidDouble(WIDTH))).parameter(WIDTH).build();
    static final Condition WINDOW_HEIGHT_BIGGER_THAN = builder("is_window_height_bigger_than", values -> isBigger(getWindow().getHeight(), values.getValidDouble(HEIGHT))).parameter(HEIGHT).build();
    static final Condition GUI_SCALE = builder("is_gui_scale", values -> NumberComparison.compare(values, GuiScale.get(), SCALE)).parameter(NumberComparison.MODE).parameter(SCALE).build();

    private WindowConditions() {
    }

    static void registerAll() {
        BuiltInCondition.register(FULLSCREEN);
        BuiltInCondition.register(WINDOW_WIDTH);
        BuiltInCondition.register(WINDOW_HEIGHT);
        BuiltInCondition.register(WINDOW_WIDTH_BIGGER_THAN);
        BuiltInCondition.register(WINDOW_HEIGHT_BIGGER_THAN);
        BuiltInCondition.register(GUI_SCALE);
    }

    @NotNull
    private static SimpleCondition.Builder builder(@NotNull String id, @NotNull Predicate<ParameterValues> check) {
        return BuiltInCondition.builder(id, Category.GUI, Availability.EVERYWHERE, (values, context) -> check.test(values)).clientOnly().legacyIdentifiers("fancymenu_loading_requirement_" + id);
    }

    @NotNull
    private static Parameter.Builder pixels(@NotNull String name) {
        return Parameter.builder(name, ParameterType.INTEGER).min(1).unit(NumberUnit.PIXELS);
    }

    /**
     * @param size NULL if the value of the user isn't a number.
     */
    private static boolean isBigger(int windowSize, @Nullable Double size) {
        return (size != null) && (windowSize > size);
    }

    @NotNull
    private static Window getWindow() {
        return Minecraft.getInstance().getWindow();
    }

}
