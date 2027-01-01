package de.keksuccino.persephone.condition;

import de.keksuccino.persephone.parameter.Parameter;
import de.keksuccino.persephone.parameter.ParameterType;
import de.keksuccino.persephone.parameter.ParameterValues;
import org.jetbrains.annotations.NotNull;

/**
 * The ways to compare two numbers, for all conditions where people should pick between "at least", "exactly" and so on. They only need {@link #MODE} and one more parameter for the number of the user:
 *
 * <pre>{@code
 * private static final Parameter AMOUNT = Parameter.builder("amount", ParameterType.INTEGER).min(0).defaultValue("10").build();
 *
 * SimpleCondition.forPlayer("mymod_has_coins", (player, values) -> NumberComparison.compare(values, getCoins(player), AMOUNT))
 *         .parameter(NumberComparison.MODE)
 *         .parameter(AMOUNT)
 * }</pre>
 */
public enum NumberComparison {

    EQUALS("equals"),
    BIGGER_THAN("bigger_than", "bigger-than"),
    SMALLER_THAN("smaller_than", "smaller-than"),
    BIGGER_THAN_OR_EQUALS("bigger_than_or_equals", "bigger-than-or-equals"),
    SMALLER_THAN_OR_EQUALS("smaller_than_or_equals", "smaller-than-or-equals");

    /** Calling {@code values()} creates a new array every time. */
    private static final NumberComparison[] ALL = values();
    /** Lets people pick the comparison. The names of its options fit to sentences like <code>{number} is {mode} {compare_with}</code>. */
    public static final Parameter MODE = createModeParameter();

    private final String value;
    private final String[] aliases;

    NumberComparison(@NotNull String value, @NotNull String... aliases) {
        this.value = value;
        this.aliases = aliases;
    }

    @NotNull
    private static Parameter createModeParameter() {
        Parameter.Builder builder = Parameter.builder("mode", ParameterType.CHOICE).localizationKey("persephone.conditions.params.mode").defaultValue(EQUALS.value);
        for (NumberComparison comparison : ALL) builder.option(comparison.value, comparison.aliases);
        return builder.build();
    }

    /**
     * Compares a number with the one in a parameter, in the way the user picked in {@link #MODE}.
     *
     * @param number The current one, like the coins that the player has.
     * @param compareWith The parameter with the number of the user.
     * @return Always false if the comparison or the number of the user makes no sense. Only missing values get replaced with the default ones.
     */
    public static boolean compare(@NotNull ParameterValues values, double number, @NotNull Parameter compareWith) {
        String mode = values.getValidChoice(MODE);
        Double comparedNumber = values.getValidDouble(compareWith);
        if ((mode == null) || (comparedNumber == null)) return false;
        for (NumberComparison comparison : ALL) {
            if (comparison.value.equals(mode)) return comparison.test(number, comparedNumber);
        }
        return false;
    }

    /**
     * Compares the exact numbers, so calculated ones like {@code 0.1 + 0.2} can be different from what people expect. Always false if one of them is {@code NaN}.
     */
    public boolean test(double number, double compareWith) {
        return switch (this) {
            case EQUALS -> number == compareWith;
            case BIGGER_THAN -> number > compareWith;
            case SMALLER_THAN -> number < compareWith;
            case BIGGER_THAN_OR_EQUALS -> number >= compareWith;
            case SMALLER_THAN_OR_EQUALS -> number <= compareWith;
        };
    }

}
