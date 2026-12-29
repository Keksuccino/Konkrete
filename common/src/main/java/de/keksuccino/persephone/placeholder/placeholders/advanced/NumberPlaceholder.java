package de.keksuccino.persephone.placeholder.placeholders.advanced;

import de.keksuccino.persephone.math.MathUtils;
import de.keksuccino.persephone.parameter.Parameter;
import de.keksuccino.persephone.placeholder.DeserializedPlaceholderString;
import de.keksuccino.persephone.placeholder.PlaceholderAvailability;
import de.keksuccino.persephone.placeholder.placeholders.BuiltInPlaceholder;
import de.keksuccino.persephone.registry.Category;
import de.keksuccino.persephone.text.StringUtils;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.function.DoubleFunction;
import java.util.function.DoubleUnaryOperator;
import java.util.function.UnaryOperator;

/**
 * Turns one number into another one.
 */
public final class NumberPlaceholder extends BuiltInPlaceholder {

    private final Parameter number;
    private final UnaryOperator<String> function;

    /**
     * @param function Gets the text of the number and returns the result, or NULL if the text is no number.
     */
    public NumberPlaceholder(@NotNull String id, @NotNull Parameter number, @NotNull UnaryOperator<String> function) {
        super(id, Category.ADVANCED, PlaceholderAvailability.EVERYWHERE, number);
        this.number = number;
        this.function = function;
    }

    /**
     * The result always has a decimal point, also for whole numbers.
     */
    @NotNull
    public static NumberPlaceholder calculate(@NotNull String id, @NotNull Parameter number, @NotNull DoubleUnaryOperator function) {
        return format(id, number, value -> Double.toString(function.applyAsDouble(value)));
    }

    @NotNull
    public static NumberPlaceholder format(@NotNull String id, @NotNull Parameter number, @NotNull DoubleFunction<String> function) {
        return new NumberPlaceholder(id, number, text -> MathUtils.isDouble(text) ? function.apply(Double.parseDouble(text)) : null);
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

    /**
     * Reads a number without changing the way it is written, except for whitespace in it. Unlike {@link DeserializedPlaceholderString#tryGetDouble(Parameter)}, this also accepts {@code NaN} and infinite numbers.
     *
     * @return NULL if the value is missing or no number.
     */
    @Nullable
    static String readNumber(@NotNull DeserializedPlaceholderString dps, @NotNull Parameter parameter) {
        String text = dps.getValue(parameter);
        if ((text == null) || MathUtils.isDouble(text)) return text;
        String withoutWhitespace = StringUtils.removeWhitespace(text);
        return MathUtils.isDouble(withoutWhitespace) ? withoutWhitespace : null;
    }

    @Override
    @Nullable
    public String getReplacementFor(@NotNull DeserializedPlaceholderString dps) {
        String text = readNumber(dps, this.number);
        String result = (text != null) ? this.function.apply(text) : null;
        return (result != null) ? result : this.fail(dps, "This placeholder needs a number");
    }

}
