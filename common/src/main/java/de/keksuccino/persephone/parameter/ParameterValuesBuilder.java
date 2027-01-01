package de.keksuccino.persephone.parameter;

import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import org.jetbrains.annotations.NotNull;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Collects the values for the parameters of something in code, so nobody has to write names, numbers and lists as texts. Everything that gets configured with parameters can have a builder that extends this, for example
 * {@link de.keksuccino.persephone.condition.ConditionInstance#builder}.
 *
 * <p>Parameters that don't exist, and values of the wrong type, throw an {@link IllegalArgumentException}, because that's always a mistake in the code. For example, {@code 2.5} doesn't work for a whole number, and an enum constant only
 * works if the parameter has an option for it. Everything else that could be wrong often comes from users or configs, so it's no error: numbers outside of the limits, and everything that gets set as text, because it can have
 * placeholders in it. {@link ParameterList#findProblems} finds these.</p>
 *
 * @param <B> The builder itself, so all methods can return it.
 */
public abstract class ParameterValuesBuilder<B extends ParameterValuesBuilder<B>> {

    private final String owner;
    private final ParameterList parameters;
    private final Map<String, String> values = new LinkedHashMap<>();

    /**
     * @param owner What the parameters belong to, for error messages.
     */
    protected ParameterValuesBuilder(@NotNull String owner, @NotNull ParameterList parameters) {
        this.owner = Objects.requireNonNull(owner);
        this.parameters = Objects.requireNonNull(parameters);
    }

    /**
     * @return This builder.
     */
    @NotNull
    protected abstract B self();

    /**
     * @return The values by the real names of their parameters. Parameters that never got set are missing. Every call returns a new map.
     */
    @NotNull
    protected final Map<String, String> getValues() {
        return new LinkedHashMap<>(this.values);
    }

    // ---------------------------------------- Single Values ----------------------------------------

    /**
     * Sets the value exactly like it would stand in a file, so it can also have placeholders in it. Setting a parameter again replaces its value, no matter with which method.
     */
    @NotNull
    public B set(@NotNull Parameter parameter, @NotNull String value) {
        this.values.put(this.find(parameter).getName(), Objects.requireNonNull(value));
        return this.self();
    }

    @NotNull
    public B set(@NotNull Parameter parameter, long value) {
        return this.set(parameter, this.requireType(parameter, ParameterSyntax.write(value)));
    }

    /**
     * {@code NaN} and infinite numbers never work.
     */
    @NotNull
    public B set(@NotNull Parameter parameter, double value) {
        return this.set(parameter, this.requireType(parameter, ParameterSyntax.write(value)));
    }

    /**
     * @see #set(Parameter, double)
     */
    @NotNull
    public B set(@NotNull Parameter parameter, float value) {
        return this.set(parameter, this.requireType(parameter, ParameterSyntax.write(value)));
    }

    @NotNull
    public B set(@NotNull Parameter parameter, boolean value) {
        return this.set(parameter, this.requireType(parameter, Boolean.toString(value)));
    }

    /**
     * Sets a {@link ParameterType#CHOICE} that has the lowercase names of an enum as its options, like {@code survival} for {@code GameType.SURVIVAL}.
     */
    @NotNull
    public B set(@NotNull Parameter parameter, @NotNull Enum<?> value) {
        return this.set(parameter, this.requireType(parameter, ParameterSyntax.write(value)));
    }

    @NotNull
    public B set(@NotNull Parameter parameter, @NotNull Identifier value) {
        return this.set(parameter, value.toString());
    }

    /**
     * Sets the ID of something from Minecraft's registries, like {@code minecraft:desert} for {@code Biomes.DESERT}.
     */
    @NotNull
    public B set(@NotNull Parameter parameter, @NotNull ResourceKey<?> value) {
        return this.set(parameter, value.identifier());
    }

    // ---------------------------------------- Lists ----------------------------------------

    /**
     * Sets all entries of a {@linkplain Parameter#isList() list}. An entry with a comma in it becomes more than one, because there is no way to escape them. Like the other methods for lists, this fails if the parameter isn't one.
     */
    @NotNull
    public B setList(@NotNull Parameter parameter, @NotNull String... entries) {
        if (!this.find(parameter).isList()) throw new IllegalArgumentException("The parameter '" + parameter.getName() + "' of the " + this.owner + " isn't a list");
        return this.set(parameter, ParameterSyntax.writeList(entries));
    }

    /**
     * @see #setList(Parameter, String...)
     */
    @NotNull
    public B setList(@NotNull Parameter parameter, @NotNull Collection<String> entries) {
        return this.setList(parameter, entries.toArray(String[]::new));
    }

    /**
     * @see #setList(Parameter, String...)
     */
    @NotNull
    public B setList(@NotNull Parameter parameter, @NotNull int... entries) {
        for (int entry : entries) this.requireType(parameter, ParameterSyntax.write(entry));
        return this.setList(parameter, ParameterSyntax.writeList(entries));
    }

    /**
     * @see #setList(Parameter, String...)
     */
    @NotNull
    public B setList(@NotNull Parameter parameter, @NotNull double... entries) {
        for (double entry : entries) this.requireType(parameter, ParameterSyntax.write(entry));
        return this.setList(parameter, ParameterSyntax.writeList(entries));
    }

    /**
     * For options that are the lowercase names of an enum, see {@link #set(Parameter, Enum)}.
     *
     * @see #setList(Parameter, String...)
     */
    @NotNull
    public B setList(@NotNull Parameter parameter, @NotNull Enum<?>... entries) {
        for (Enum<?> entry : entries) this.requireType(parameter, ParameterSyntax.write(entry));
        return this.setList(parameter, ParameterSyntax.writeList(entries));
    }

    // ---------------------------------------- Checks ----------------------------------------

    /**
     * Only compares the name, because registries use copies of parameters that have a localization key.
     */
    @NotNull
    private Parameter find(@NotNull Parameter parameter) {
        Parameter found = this.parameters.get(parameter.getName());
        if (found == null) throw new IllegalArgumentException("The " + this.owner + " has no parameter '" + parameter.getName() + "', only " + this.parameters.getNames());
        return found;
    }

    /**
     * @param value The whole value, or one entry of a list.
     * @return The same value.
     */
    @NotNull
    private String requireType(@NotNull Parameter parameter, @NotNull String value) {
        if (!this.find(parameter).acceptsSyntax(value)) throw new IllegalArgumentException("The parameter '" + parameter.getName() + "' of the " + this.owner + " can't be '" + value + "'");
        return value;
    }

}
