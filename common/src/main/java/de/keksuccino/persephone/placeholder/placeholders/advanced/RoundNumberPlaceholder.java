package de.keksuccino.persephone.placeholder.placeholders.advanced;

import de.keksuccino.persephone.math.MathUtils;
import de.keksuccino.persephone.placeholder.DeserializedPlaceholderString;
import de.keksuccino.persephone.placeholder.PlaceholderCategory;
import de.keksuccino.persephone.placeholder.PlaceholderParser;
import de.keksuccino.persephone.placeholder.placeholders.BuiltInPlaceholder;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Rounds a number. Calculates with the text itself, which is exact for more digits than a double has.
 */
public final class RoundNumberPlaceholder extends BuiltInPlaceholder {

    private static final String NUMBER = "num";
    private static final String DECIMALS = "decimals";

    public RoundNumberPlaceholder() {
        super("math_round", PlaceholderCategory.ADVANCED, NUMBER, "3.14", DECIMALS, "-1");
    }

    @Override
    @Nullable
    public String getReplacementFor(@NotNull DeserializedPlaceholderString dps) {
        String text = dps.getValue(NUMBER);
        if (text != null) text = text.trim();
        if (!MathUtils.isDouble(text)) return this.fail(dps, "This placeholder needs a number");
        int decimals = this.parseDecimals(dps);
        if (decimals <= 0) return Long.toString(Math.round(Double.parseDouble(text)));
        try {
            String result = round(new BigDecimal(text), decimals);
            return (result != null) ? result : this.fail(dps, "The number is too long");
        } catch (NumberFormatException ex) {
            // Only doubles support things like "NaN" and "5d"
            return this.fail(dps, "This number can't get rounded to decimal places");
        }
    }

    private int parseDecimals(@NotNull DeserializedPlaceholderString dps) {
        String text = dps.getString(DECIMALS, "").trim();
        if (text.isEmpty()) return 0;
        if (!MathUtils.isInteger(text)) this.logProblem(dps, "The number of decimal places isn't valid", null);
        return MathUtils.parseInt(text, 0);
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
