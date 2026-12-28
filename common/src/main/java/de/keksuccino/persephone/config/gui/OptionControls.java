package de.keksuccino.persephone.config.gui;

import de.keksuccino.persephone.config.ConfigValue;
import de.keksuccino.persephone.config.options.AllowedValues;
import de.keksuccino.persephone.config.options.NumberRange;
import de.keksuccino.persephone.config.options.Option;
import de.keksuccino.persephone.math.MathUtils;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Function;

/**
 * Finds the control of a {@link ConfigScreen} that fits to the type and limits of a declared option.
 */
final class OptionControls {

    private OptionControls() {
    }

    // The casts are safe, because the default value always has the type of the option
    @SuppressWarnings("unchecked")
    static <T> void add(@NotNull ConfigScreen screen, @NotNull ConfigScreen.OptionsTab tab, @NotNull Option<T> option, @NotNull String labelBaseKey) {
        List<T> choices = findChoices(option);
        if (choices != null) {
            screen.addCycleOption(tab, option, value -> nextChoice(choices, value), value -> Component.translatable(labelBaseKey, choiceName(value, labelBaseKey).withStyle(Style.EMPTY.withColor(ConfigScreen.OPTION_VALUE_COLOR))), labelBaseKey + ".desc");
        } else if (option.getDefaultValue() instanceof Boolean) {
            screen.addToggleOption(tab, (ConfigValue<Boolean>) option, labelBaseKey);
        } else if (option.getLimits() instanceof NumberRange<?> range && range.hasSteps()) {
            addSlider(screen, tab, (Option<Number>) option, (NumberRange<Number>) range, labelBaseKey);
        } else {
            Function<String, T> parser = (Function<String, T>) findParser(option.getDefaultValue());
            screen.addInputOption(tab, option, Component.translatable(labelBaseKey), Tooltip.create(Component.translatable(labelBaseKey + ".desc")), String::valueOf, text -> parseInput(option, parser, text));
        }
    }

    private static void addSlider(@NotNull ConfigScreen screen, @NotNull ConfigScreen.OptionsTab tab, @NotNull Option<Number> option, @NotNull NumberRange<Number> range, @NotNull String labelBaseKey) {
        screen.addSliderOption(tab, option, ConfigSlider.SliderRange.of(range), value -> Component.translatable(labelBaseKey, formatNumber(value)), labelBaseKey + ".desc", (slider, value) -> {
        });
    }

    /**
     * @return The values the player can switch through, or null if the option isn't limited to certain ones.
     */
    @SuppressWarnings("unchecked")
    @Nullable
    static <T> List<T> findChoices(@NotNull Option<T> option) {
        if (option.getLimits() instanceof AllowedValues<T> allowedValues) return allowedValues.values();
        if (!(option.getDefaultValue() instanceof Enum<?> defaultValue)) return null;
        return Arrays.stream((T[]) defaultValue.getDeclaringClass().getEnumConstants()).filter(option::isAllowed).toList();
    }

    @NotNull
    static <T> T nextChoice(@NotNull List<T> choices, @NotNull T value) {
        return choices.get((choices.indexOf(value) + 1) % choices.size());
    }

    /**
     * Values outside of the limits count as invalid instead of getting changed to the closest allowed one, because the player could still be typing. With a minimum of 10, it would be impossible to type 25 otherwise.
     */
    @NotNull
    static <T> Optional<T> parseInput(@NotNull Option<T> option, @NotNull Function<String, T> parser, @NotNull String text) {
        return Optional.ofNullable(parser.apply(text)).filter(option::isAllowed);
    }

    /**
     * @return Turns a text into a value with the same type as the default value, or into null if it's invalid.
     */
    @NotNull
    static Function<String, ?> findParser(@NotNull Object defaultValue) {
        if (defaultValue instanceof String) return Function.identity();
        if (defaultValue instanceof Integer) return MathUtils::tryParseInt;
        if (defaultValue instanceof Long) return MathUtils::tryParseLong;
        if (defaultValue instanceof Float) return MathUtils::tryParseFloat;
        if (defaultValue instanceof Double) return MathUtils::tryParseDouble;
        throw new IllegalArgumentException("Config screens have no standard control for options of the type " + defaultValue.getClass().getName());
    }

    @NotNull
    private static MutableComponent choiceName(@NotNull Object value, @NotNull String labelBaseKey) {
        String name = value instanceof Enum<?> constant ? constant.name() : value.toString();
        return value instanceof Number ? Component.literal(name) : Component.translatable(labelBaseKey + "." + name.toLowerCase(Locale.ROOT));
    }

    // Shows 0.5 instead of 0.50 or 5.0E-1, and 1 instead of 1.0
    @NotNull
    static String formatNumber(@NotNull Number value) {
        return new BigDecimal(value.toString()).stripTrailingZeros().toPlainString();
    }

}
