package de.keksuccino.persephone.placeholder.placeholders.advanced;

import de.keksuccino.persephone.math.MathUtils;
import de.keksuccino.persephone.placeholder.DeserializedPlaceholderString;
import de.keksuccino.persephone.placeholder.PlaceholderCategory;
import de.keksuccino.persephone.placeholder.placeholders.BuiltInPlaceholder;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.function.DoubleFunction;
import java.util.function.DoubleUnaryOperator;
import java.util.function.UnaryOperator;

/**
 * Turns one number into another one. Reads everything that {@link MathUtils#isDouble(String)} accepts, also {@code NaN}.
 */
public final class NumberPlaceholder extends BuiltInPlaceholder {

    private final String valueName;
    private final UnaryOperator<String> function;

    /**
     * @param function Gets the text of the number and returns the result, or NULL if the text is no number.
     */
    public NumberPlaceholder(@NotNull String id, @NotNull String valueName, @NotNull String example, @NotNull UnaryOperator<String> function) {
        super(id, PlaceholderCategory.ADVANCED, valueName, example);
        this.valueName = valueName;
        this.function = function;
    }

    /**
     * The result always has a decimal point, also for whole numbers.
     */
    @NotNull
    public static NumberPlaceholder calculate(@NotNull String id, @NotNull String valueName, @NotNull String example, @NotNull DoubleUnaryOperator function) {
        return format(id, valueName, example, number -> Double.toString(function.applyAsDouble(number)));
    }

    @NotNull
    public static NumberPlaceholder format(@NotNull String id, @NotNull String valueName, @NotNull String example, @NotNull DoubleFunction<String> function) {
        return new NumberPlaceholder(id, valueName, example, text -> MathUtils.isDouble(text) ? function.apply(Double.parseDouble(text)) : null);
    }

    /**
     * @return The number without its minus. Positive numbers stay exactly the way they are written, whole ones stay whole, and all others have a decimal point.
     */
    @Nullable
    public static String getAbsolute(@NotNull String text) {
        if (MathUtils.isLong(text)) {
            long number = Long.parseLong(text);
            // The smallest long has no positive counterpart, so this can't calculate with it
            return (number >= 0L) ? text : Long.toString(number).substring(1);
        }
        if (!MathUtils.isDouble(text)) return null;
        double number = Double.parseDouble(text);
        return (number >= 0.0D) ? text : Double.toString(Math.abs(number));
    }

    /**
     * @return The number with a minus. Works like {@link #getAbsolute(String)}, so negative numbers stay exactly the way they are written.
     */
    @Nullable
    public static String getNegative(@NotNull String text) {
        if (MathUtils.isLong(text)) {
            long number = Long.parseLong(text);
            return (number <= 0L) ? text : Long.toString(-number);
        }
        if (!MathUtils.isDouble(text)) return null;
        double number = Double.parseDouble(text);
        return (number <= 0.0D) ? text : Double.toString(-number);
    }

    @Override
    @Nullable
    public String getReplacementFor(@NotNull DeserializedPlaceholderString dps) {
        String text = dps.getValue(this.valueName);
        String result = (text != null) ? this.function.apply(text) : null;
        return (result != null) ? result : this.fail(dps, "This placeholder needs a number");
    }

}
