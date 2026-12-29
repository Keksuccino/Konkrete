package de.keksuccino.persephone.placeholder.placeholders.advanced;

import de.keksuccino.persephone.parameter.Parameter;
import de.keksuccino.persephone.parameter.ParameterType;
import de.keksuccino.persephone.placeholder.DeserializedPlaceholderString;
import de.keksuccino.persephone.placeholder.PlaceholderAvailability;
import de.keksuccino.persephone.placeholder.PlaceholderParser;
import de.keksuccino.persephone.placeholder.placeholders.BuiltInPlaceholder;
import de.keksuccino.persephone.placeholder.placeholders.SharedParameters;
import de.keksuccino.persephone.registry.Category;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Rounds a number. Calculates with the text itself, which is exact for more digits than a double has.
 */
public final class RoundNumberPlaceholder extends BuiltInPlaceholder {

    private static final Parameter NUMBER = SharedParameters.number("3.14");
    private static final Parameter DECIMALS = Parameter.builder("decimals", ParameterType.INTEGER).defaultValue("0").optional().build();

    public RoundNumberPlaceholder() {
        super("math_round", Category.ADVANCED, PlaceholderAvailability.EVERYWHERE, NUMBER, DECIMALS);
    }

    @Override
    @Nullable
    public String getReplacementFor(@NotNull DeserializedPlaceholderString dps) {
        String text = NumberPlaceholder.readNumber(dps, NUMBER);
        if (text == null) return this.fail(dps, "This placeholder needs a number");
        int decimals = this.parseDecimals(dps);
        if (decimals <= 0) return Long.toString(Math.round(Double.parseDouble(text)));
        try {
            String result = round(new BigDecimal(text.trim()), decimals);
            return (result != null) ? result : this.fail(dps, "The number is too long");
        } catch (NumberFormatException ex) {
            // Only doubles support things like "NaN" and "5d"
            return this.fail(dps, "This number can't get rounded to decimal places");
        }
    }

    private int parseDecimals(@NotNull DeserializedPlaceholderString dps) {
        String text = dps.getValue(DECIMALS);
        if ((text != null) && !text.isBlank() && (dps.tryGetInt(DECIMALS) == null)) this.logProblem(dps, "The number of decimal places isn't valid", null);
        return dps.getInt(DECIMALS);
    }

    /**
     * Numbers like {@code 1e999999999} are short, but writing or calculating all of their digits would freeze the game and fill the memory, so they need the checks.
     *
     * @return NULL if the result is too long.
     */
    @Nullable
    private static String round(@NotNull BigDecimal number, int decimals) {
        if (number.signum() == 0) return "0";
        long digitsBeforePoint = (long) number.precision() - number.scale();
        if (digitsBeforePoint > PlaceholderParser.MAX_TEXT_LENGTH) return null;
        // Too small to change even the last digit
        if ((digitsBeforePoint + decimals) < 0L) return "0";
        BigDecimal rounded = (decimals < number.scale()) ? number.setScale(decimals, RoundingMode.HALF_UP) : number;
        return rounded.stripTrailingZeros().toPlainString();
    }

}
