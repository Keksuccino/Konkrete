package de.keksuccino.persephone.parameter;

import de.keksuccino.persephone.math.MathUtils;
import de.keksuccino.persephone.text.StringUtils;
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
        String text = StringUtils.removeWhitespace(value);
        if ("true".equalsIgnoreCase(text)) return Boolean.TRUE;
        return "false".equalsIgnoreCase(text) ? Boolean.FALSE : null;
    }

    @Nullable
    static Integer parseInt(@Nullable String value) {
        return (value != null) ? MathUtils.tryParseInt(StringUtils.removeWhitespace(value)) : null;
    }

    static int parseInt(@Nullable String value, int fallback) {
        return (value != null) ? MathUtils.parseInt(StringUtils.removeWhitespace(value), fallback) : fallback;
    }

    @Nullable
    static Long parseLong(@Nullable String value) {
        return (value != null) ? MathUtils.tryParseLong(StringUtils.removeWhitespace(value)) : null;
    }

    static long parseLong(@Nullable String value, long fallback) {
        return (value != null) ? MathUtils.parseLong(StringUtils.removeWhitespace(value), fallback) : fallback;
    }

    static float parseFloat(@Nullable String value, float fallback) {
        return (value != null) ? MathUtils.parseFloat(StringUtils.removeWhitespace(value), fallback) : fallback;
    }

    @Nullable
    static Double parseDouble(@Nullable String value) {
        return (value != null) ? MathUtils.tryParseDouble(StringUtils.removeWhitespace(value)) : null;
    }

    static double parseDouble(@Nullable String value, double fallback) {
        return (value != null) ? MathUtils.parseDouble(StringUtils.removeWhitespace(value), fallback) : fallback;
    }

}
