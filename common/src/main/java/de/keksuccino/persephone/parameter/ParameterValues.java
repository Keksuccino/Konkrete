package de.keksuccino.persephone.parameter;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The values that someone entered for some {@link Parameter}s, always as text. This class reads them, so numbers, booleans and so on look the same everywhere.
 *
 * <p>Placeholders get one in {@link de.keksuccino.persephone.placeholder.Placeholder#getReplacementFor}. Everything else that has parameters creates one from the texts of the user with
 * {@link #ParameterValues(Map)}. If they can contain placeholders, these have to get replaced before that.</p>
 *
 * <ul>
 *     <li>The normal methods return the default value of the parameter if its value is missing or invalid, so they always have a result.</li>
 *     <li>The ones that start with {@code tryGet} return NULL then, for everything that has to tell the user about invalid values.</li>
 *     <li>The ones with a name instead of a {@link Parameter} return the given fallback then.</li>
 * </ul>
 *
 * <p>Whitespace in numbers and booleans never matters. The {@linkplain Parameter#getMin() limits} of parameters don't change the numbers, they are only there for editors and their warnings.
 * So check numbers yourself if the wrong ones would break something.</p>
 */
public class ParameterValues {

    /** The value of every parameter by its real name, see {@link ParameterList#toRealNames(Map)}. Empty if there are none. Parameters that are missing in the text are missing here too. The ones of placeholders have the same order as in the text. */
    @NotNull
    public final LinkedHashMap<String, String> params = new LinkedHashMap<>();

    public ParameterValues() {
    }

    /**
     * @param params The values by the real names of their parameters. Legacy names get ignored, so convert them with {@link ParameterList#toRealNames(Map)} if there can be some. Gets copied.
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
     * Returns the value as text, or the default value of the parameter if it is missing. An empty value isn't missing, and there are no invalid ones, because every text is fine.
     */
    @NotNull
    public final String getString(@NotNull Parameter parameter) {
        String value = this.getValue(parameter);
        return (value != null) ? value : parameter.getDefaultValue();
    }

    /**
     * Returns the value as whole number, or the default value of the parameter if it is missing or invalid. That's also the case for decimals like {@code 5.0}, and for numbers that are too big for an
     * {@code int}. If the default value isn't valid either, the result is 0.
     *
     * <p>The number can be outside of the {@linkplain Parameter#getMin() limits} of the parameter.</p>
     */
    public final int getInt(@NotNull Parameter parameter) {
        Integer number = this.tryGetInt(parameter);
        return (number != null) ? number : parameter.defaultInt;
    }

    /**
     * Returns the value as whole number, or the default value of the parameter if it is missing or invalid. That's also the case for decimals like {@code 5.0}. If the default value isn't valid either,
     * the result is 0.
     *
     * <p>The number can be outside of the {@linkplain Parameter#getMin() limits} of the parameter.</p>
     */
    public final long getLong(@NotNull Parameter parameter) {
        Long number = this.tryGetLong(parameter);
        return (number != null) ? number : parameter.defaultLong;
    }

    /**
     * Returns the value as decimal number, or the default value of the parameter if it is missing or invalid. That's also the case for {@code NaN} and infinite numbers. If the default value isn't valid
     * either, the result is 0.
     *
     * <p>The number can be outside of the {@linkplain Parameter#getMin() limits} of the parameter.</p>
     */
    public final float getFloat(@NotNull Parameter parameter) {
        float number = ParameterSyntax.parseFloat(this.getValue(parameter), Float.NaN);
        return !Float.isNaN(number) ? number : parameter.defaultFloat;
    }

    /**
     * Returns the value as decimal number, or the default value of the parameter if it is missing or invalid. That's also the case for {@code NaN} and infinite numbers. If the default value isn't valid
     * either, the result is 0.
     *
     * <p>The number can be outside of the {@linkplain Parameter#getMin() limits} of the parameter.</p>
     */
    public final double getDouble(@NotNull Parameter parameter) {
        double number = ParameterSyntax.parseDouble(this.getValue(parameter), Double.NaN);
        return !Double.isNaN(number) ? number : parameter.defaultDouble;
    }

    /**
     * Returns if the value is {@code true}, or the default value of the parameter if it is missing or something else than {@code true} and {@code false}. If the default value isn't valid either, the
     * result is FALSE.
     */
    public final boolean getBoolean(@NotNull Parameter parameter) {
        Boolean value = this.tryGetBoolean(parameter);
        return (value != null) ? value : parameter.defaultBoolean;
    }

    /**
     * Returns the option that the user picked, or the default value of the parameter if the value is missing or no option. Without a default value, it's the first option.
     *
     * @return Always the {@link ParameterOption#value()} of one of the options, no matter how the user wrote it, so it can get compared with {@code equals}.
     * @throws IllegalArgumentException If the parameter has no options.
     */
    @NotNull
    public final String getChoice(@NotNull Parameter parameter) {
        String choice = this.tryGetChoice(parameter);
        if (choice != null) return choice;
        if (parameter.defaultChoice == null) throw new IllegalArgumentException("The parameter '" + parameter.getName() + "' has no options");
        return parameter.defaultChoice;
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
     * Returns the {@link ParameterOption#value()} of the option that the user picked, no matter how it's written, or NULL if the value is missing or no option.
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
