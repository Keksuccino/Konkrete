package de.keksuccino.persephone.condition;

import de.keksuccino.persephone.parameter.Parameter;
import de.keksuccino.persephone.parameter.ParameterSyntax;
import de.keksuccino.persephone.parameter.ParameterType;
import de.keksuccino.persephone.parameter.ParameterValues;
import org.jetbrains.annotations.NotNull;

/**
 * The ways to compare two texts, for all conditions where people should pick between "equals", "contains" and so on. Upper and lower case always matter. {@link NumberComparison} is the same for numbers.
 *
 * <pre>{@code
 * private static final Parameter NAME = Parameter.builder("name", ParameterType.TEXT).defaultValue("Dragon").build();
 *
 * SimpleCondition.forPlayer("mymod_quest_name", (player, values) -> TextComparison.compare(values, getQuestName(player), values.getString(NAME)))
 *         .parameter(TextComparison.MODE)
 *         .parameter(NAME)
 * }</pre>
 */
public enum TextComparison {

    EQUALS,
    CONTAINS,
    STARTS_WITH("starts-with"),
    ENDS_WITH("ends-with");

    /** Calling {@code values()} creates a new array every time. */
    private static final TextComparison[] ALL = values();
    /** Lets people pick the comparison. The names of its options fit to sentences like <code>{text} {mode} {compare_with}</code>. */
    public static final Parameter MODE = createModeParameter();

    private final String value = ParameterSyntax.write(this);
    private final String[] aliases;

    TextComparison(@NotNull String... aliases) {
        this.aliases = aliases;
    }

    @NotNull
    private static Parameter createModeParameter() {
        Parameter.Builder builder = Parameter.builder("mode", ParameterType.CHOICE).localizationKey("persephone.conditions.is_text.params.mode").defaultValue(EQUALS.value);
        for (TextComparison comparison : ALL) builder.option(comparison.value, comparison.aliases);
        return builder.build();
    }

    /**
     * Compares two texts in the way the user picked in {@link #MODE}.
     *
     * @param text The current one, like the name of the quest that the player has. With {@link #CONTAINS}, this is the longer one.
     * @param compareWith The one of the user.
     * @return Always false if the comparison of the user makes no sense. Only a missing one gets replaced with the default one.
     */
    public static boolean compare(@NotNull ParameterValues values, @NotNull String text, @NotNull String compareWith) {
        String mode = values.getValidChoice(MODE);
        if (mode == null) return false;
        for (TextComparison comparison : ALL) {
            if (comparison.value.equals(mode)) return comparison.test(text, compareWith);
        }
        return false;
    }

    public boolean test(@NotNull String text, @NotNull String compareWith) {
        return switch (this) {
            case EQUALS -> text.equals(compareWith);
            case CONTAINS -> text.contains(compareWith);
            case STARTS_WITH -> text.startsWith(compareWith);
            case ENDS_WITH -> text.endsWith(compareWith);
        };
    }

}
