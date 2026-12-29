package de.keksuccino.persephone.parameter;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The values that someone entered for some {@link Parameter}s, always as text. This class reads them, so numbers, booleans and so on look the same everywhere.
 *
 * <ul>
 *     <li>The normal methods return the default value of the parameter if its value is missing or invalid, so they always have a result.</li>
 *     <li>The ones that start with {@code tryGet} return NULL then, for everything that has to tell the user about invalid values.</li>
 *     <li>The ones with a name instead of a {@link Parameter} return the given fallback then.</li>
 * </ul>
 *
 * <p>Whitespace in numbers and booleans never matters. The {@linkplain Parameter#getMin() limits} of parameters don't change the numbers, they are only there for editors.</p>
 */
public class ParameterValues {

    /** The value of every parameter by its name. Empty if there are none. Parameters that are missing in the text are missing here too. */
    @NotNull
    public final LinkedHashMap<String, String> params = new LinkedHashMap<>();

    public ParameterValues() {
    }

    /**
     * @param params Get copied.
     */
    public ParameterValues(@NotNull Map<String, String> params) {
        this.params.putAll(params);
    }

    /**
     * @return The value exactly as it is, or NULL if it is missing.
     */
    @Nullable
    public final String getValue(@NotNull String name) {
        return this.params.get(name);
    }

    /**
     * @return The value exactly as it is, or NULL if it is missing.
     */
    @Nullable
    public final String getValue(@NotNull Parameter parameter) {
        return this.params.get(parameter.getName());
    }

    // ---------------------------------------- With Default Value ----------------------------------------

    /**
     * Only returns the default value if the value is missing, because every text is valid.
     */
    @NotNull
    public final String getString(@NotNull Parameter parameter) {
        String value = this.getValue(parameter);
        return (value != null) ? value : parameter.getDefaultValue();
    }

    /**
     * 0 if the default value isn't valid either, like for all numbers.
     */
    public final int getInt(@NotNull Parameter parameter) {
        Integer number = this.tryGetInt(parameter);
        return (number != null) ? number : ParameterSyntax.parseInt(parameter.getDefaultValue(), 0);
    }

    public final long getLong(@NotNull Parameter parameter) {
        Long number = this.tryGetLong(parameter);
        return (number != null) ? number : ParameterSyntax.parseLong(parameter.getDefaultValue(), 0L);
    }

    public final float getFloat(@NotNull Parameter parameter) {
        float number = ParameterSyntax.parseFloat(this.getValue(parameter), Float.NaN);
        return !Float.isNaN(number) ? number : ParameterSyntax.parseFloat(parameter.getDefaultValue(), 0.0F);
    }

    public final double getDouble(@NotNull Parameter parameter) {
        double number = ParameterSyntax.parseDouble(this.getValue(parameter), Double.NaN);
        return !Double.isNaN(number) ? number : ParameterSyntax.parseDouble(parameter.getDefaultValue(), 0.0D);
    }

    /**
     * FALSE if the default value isn't valid either.
     */
    public final boolean getBoolean(@NotNull Parameter parameter) {
        Boolean value = this.tryGetBoolean(parameter);
        return (value != null) ? value : Boolean.TRUE.equals(ParameterSyntax.parseBoolean(parameter.getDefaultValue()));
    }

    /**
     * @return Always the {@link ParameterOption#value()} of one of the options, no matter how the user wrote it. Without a default value, it's the one of the first option.
     */
    @NotNull
    public final String getChoice(@NotNull Parameter parameter) {
        String choice = this.tryGetChoice(parameter);
        if (choice != null) return choice;
        ParameterOption defaultOption = parameter.findOption(parameter.getDefaultValue());
        return ((defaultOption != null) ? defaultOption : parameter.getOptions().getFirst()).value();
    }

    // ---------------------------------------- With NULL ----------------------------------------

    @Nullable
    public final Integer tryGetInt(@NotNull Parameter parameter) {
        return ParameterSyntax.parseInt(this.getValue(parameter));
    }

    @Nullable
    public final Long tryGetLong(@NotNull Parameter parameter) {
        return ParameterSyntax.parseLong(this.getValue(parameter));
    }

    /**
     * Also returns NULL for {@code NaN} and infinite numbers.
     */
    @Nullable
    public final Float tryGetFloat(@NotNull Parameter parameter) {
        float number = ParameterSyntax.parseFloat(this.getValue(parameter), Float.NaN);
        return !Float.isNaN(number) ? number : null;
    }

    /**
     * Also returns NULL for {@code NaN} and infinite numbers.
     */
    @Nullable
    public final Double tryGetDouble(@NotNull Parameter parameter) {
        return ParameterSyntax.parseDouble(this.getValue(parameter));
    }

    @Nullable
    public final Boolean tryGetBoolean(@NotNull Parameter parameter) {
        return ParameterSyntax.parseBoolean(this.getValue(parameter));
    }

    /**
     * @see #getChoice(Parameter)
     */
    @Nullable
    public final String tryGetChoice(@NotNull Parameter parameter) {
        String value = this.getValue(parameter);
        ParameterOption option = (value != null) ? parameter.findOption(value) : null;
        return (option != null) ? option.value() : null;
    }

    // ---------------------------------------- With Fallback ----------------------------------------

    @NotNull
    public final String getString(@NotNull String name, @NotNull String fallback) {
        String value = this.params.get(name);
        return (value != null) ? value : fallback;
    }

    public final int getInt(@NotNull String name, int fallback) {
        return ParameterSyntax.parseInt(this.params.get(name), fallback);
    }

    public final long getLong(@NotNull String name, long fallback) {
        return ParameterSyntax.parseLong(this.params.get(name), fallback);
    }

    /**
     * Also returns the fallback for {@code NaN} and infinite numbers.
     */
    public final float getFloat(@NotNull String name, float fallback) {
        return ParameterSyntax.parseFloat(this.params.get(name), fallback);
    }

    /**
     * Also returns the fallback for {@code NaN} and infinite numbers.
     */
    public final double getDouble(@NotNull String name, double fallback) {
        return ParameterSyntax.parseDouble(this.params.get(name), fallback);
    }

    /**
     * Only {@code true} and {@code false} are valid, in upper or lower case.
     */
    public final boolean getBoolean(@NotNull String name, boolean fallback) {
        Boolean value = ParameterSyntax.parseBoolean(this.params.get(name));
        return (value != null) ? value : fallback;
    }

}
