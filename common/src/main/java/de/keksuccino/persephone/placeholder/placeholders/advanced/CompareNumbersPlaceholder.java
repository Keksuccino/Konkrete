package de.keksuccino.persephone.placeholder.placeholders.advanced;

import de.keksuccino.persephone.math.MathUtils;
import de.keksuccino.persephone.placeholder.DeserializedPlaceholderString;
import de.keksuccino.persephone.placeholder.PlaceholderCategory;
import de.keksuccino.persephone.placeholder.placeholders.BuiltInPlaceholder;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.function.DoubleBinaryOperator;

/**
 * Picks one of two numbers, which stays exactly the way it is written.
 */
public final class CompareNumbersPlaceholder extends BuiltInPlaceholder {

    private static final String FIRST = "first";
    private static final String SECOND = "second";

    private final DoubleBinaryOperator picker;

    /**
     * @param picker Has to return one of its two numbers.
     */
    public CompareNumbersPlaceholder(@NotNull String id, @NotNull DoubleBinaryOperator picker) {
        super(id, PlaceholderCategory.ADVANCED, FIRST, "10", SECOND, "15");
        this.picker = picker;
    }

    @Override
    @Nullable
    public String getReplacementFor(@NotNull DeserializedPlaceholderString dps) {
        String firstText = dps.getValue(FIRST);
        String secondText = dps.getValue(SECOND);
        if (!MathUtils.isDouble(firstText) || !MathUtils.isDouble(secondText)) return this.fail(dps, "This placeholder needs two numbers");
        double first = Double.parseDouble(firstText);
        return (this.picker.applyAsDouble(first, Double.parseDouble(secondText)) == first) ? firstText : secondText;
    }

}
