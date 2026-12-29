package de.keksuccino.persephone.parameter;

import de.keksuccino.persephone.math.MathUtils;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The only place that reads numbers and booleans from the values of parameters, so all parameters accept the same texts. Whitespace never matters. Everything returns NULL or the fallback for invalid and missing values.
 */
final class ParameterSyntax {

    private ParameterSyntax() {
    }

    @Nullable
    static Boolean parseBoolean(@Nullable String value) {
        if (value == null) return null;
        String text = removeWhitespace(value);
        if ("true".equalsIgnoreCase(text)) return Boolean.TRUE;
        return "false".equalsIgnoreCase(text) ? Boolean.FALSE : null;
    }

    @Nullable
    static Integer parseInt(@Nullable String value) {
        return (value != null) ? MathUtils.tryParseInt(removeWhitespace(value)) : null;
    }

    static int parseInt(@Nullable String value, int fallback) {
        return (value != null) ? MathUtils.parseInt(removeWhitespace(value), fallback) : fallback;
    }

    @Nullable
    static Long parseLong(@Nullable String value) {
        return (value != null) ? MathUtils.tryParseLong(removeWhitespace(value)) : null;
    }

    static long parseLong(@Nullable String value, long fallback) {
        return (value != null) ? MathUtils.parseLong(removeWhitespace(value), fallback) : fallback;
    }

    static float parseFloat(@Nullable String value, float fallback) {
        return (value != null) ? MathUtils.parseFloat(removeWhitespace(value), fallback) : fallback;
    }

    @Nullable
    static Double parseDouble(@Nullable String value) {
        return (value != null) ? MathUtils.tryParseDouble(removeWhitespace(value)) : null;
    }

    static double parseDouble(@Nullable String value, double fallback) {
        return (value != null) ? MathUtils.parseDouble(removeWhitespace(value), fallback) : fallback;
    }

    /**
     * @return The same instance if there is no whitespace, which is the case for nearly all values.
     */
    @NotNull
    private static String removeWhitespace(@NotNull String text) {
        int length = text.length();
        for (int i = 0; i < length; i++) {
            if (!Character.isWhitespace(text.charAt(i))) continue;
            StringBuilder result = new StringBuilder(length).append(text, 0, i);
            for (int j = i + 1; j < length; j++) {
                char c = text.charAt(j);
                if (!Character.isWhitespace(c)) result.append(c);
            }
            return result.toString();
        }
        return text;
    }

}
