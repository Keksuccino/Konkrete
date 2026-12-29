package de.keksuccino.persephone.placeholder.placeholders.advanced;

import de.keksuccino.persephone.parameter.Parameter;
import de.keksuccino.persephone.parameter.ParameterType;
import de.keksuccino.persephone.placeholder.DeserializedPlaceholderString;
import de.keksuccino.persephone.placeholder.PlaceholderAvailability;
import de.keksuccino.persephone.placeholder.placeholders.BuiltInPlaceholder;
import de.keksuccino.persephone.registry.Category;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.function.DoubleBinaryOperator;

/**
 * Picks one of two numbers, which stays exactly the way it is written.
 */
public final class CompareNumbersPlaceholder extends BuiltInPlaceholder {

    private static final Parameter FIRST = Parameter.builder("first", ParameterType.DECIMAL).localizationKey("persephone.placeholders.params.first").defaultValue("10").build();
    private static final Parameter SECOND = Parameter.builder("second", ParameterType.DECIMAL).localizationKey("persephone.placeholders.params.second").defaultValue("15").build();

    private final DoubleBinaryOperator picker;

    /**
     * @param picker Has to return one of its two numbers.
     */
    public CompareNumbersPlaceholder(@NotNull String id, @NotNull DoubleBinaryOperator picker) {
        super(id, Category.ADVANCED, PlaceholderAvailability.EVERYWHERE, FIRST, SECOND);
        this.picker = picker;
    }

    @Override
    @Nullable
    public String getReplacementFor(@NotNull DeserializedPlaceholderString dps) {
        String firstText = NumberPlaceholder.readNumber(dps, FIRST);
        String secondText = NumberPlaceholder.readNumber(dps, SECOND);
        if ((firstText == null) || (secondText == null)) return this.fail(dps, "This placeholder needs two numbers");
        double first = Double.parseDouble(firstText);
        return (this.picker.applyAsDouble(first, Double.parseDouble(secondText)) == first) ? firstText : secondText;
    }

}
