package de.keksuccino.persephone.parameter;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * All parameters of one thing that people can configure, like a placeholder. Also knows how the parameters depend on each other. Never changes.
 */
public final class ParameterList implements Iterable<Parameter> {

    public static final ParameterList EMPTY = new ParameterList(List.of());

    private final List<Parameter> parameters;
    private final List<String> names;
    private final List<String> acceptedNames;
    /** Also has the legacy names. */
    private final Map<String, Parameter> parametersByName;

    private ParameterList(@NotNull List<Parameter> parameters) {
        this.parameters = List.copyOf(parameters);
        this.names = this.parameters.stream().map(Parameter::getName).toList();
        this.parametersByName = HashMap.newHashMap(this.parameters.size());
        for (Parameter parameter : this.parameters) {
            this.addName(parameter.getName(), parameter);
            for (String legacyName : parameter.getLegacyNames()) this.addName(legacyName, parameter);
        }
        this.acceptedNames = List.copyOf(this.parametersByName.keySet());
        for (Parameter parameter : this.parameters) {
            for (ParameterCondition condition : parameter.getConditions()) this.checkCondition(parameter, condition);
            for (Parameter.TypeOverride override : parameter.getTypeOverrides()) this.checkCondition(parameter, override.condition());
        }
    }

    /**
     * @throws IllegalArgumentException If two parameters have the same name, or if one depends on a parameter or value that doesn't exist.
     */
    @NotNull
    public static ParameterList of(@NotNull List<Parameter> parameters) {
        return parameters.isEmpty() ? EMPTY : new ParameterList(parameters);
    }

    private void addName(@NotNull String name, @NotNull Parameter parameter) {
        if (this.parametersByName.put(name, parameter) != null) throw new IllegalArgumentException("There is more than one parameter with the name '" + name + "'");
    }

    private void checkCondition(@NotNull Parameter parameter, @NotNull ParameterCondition condition) {
        String name = condition.parameterName();
        Parameter other = this.parametersByName.get(name);
        if ((other == null) || !other.getName().equals(name)) throw new IllegalArgumentException("The parameter '" + parameter.getName() + "' depends on '" + name + "', which doesn't exist");
        // Values with a typo, or ones that aren't written the way they get read, would never be true
        for (String value : condition.values()) {
            if (!value.equals(read(other, new ParameterValues(Map.of(name, value))))) throw new IllegalArgumentException("The parameter '" + parameter.getName() + "' depends on the value '" + value + "' of '" + name + "', which '" + name + "' never has");
        }
    }

    /**
     * @param name Can also be a {@linkplain Parameter#getLegacyNames() legacy name}.
     */
    @Nullable
    public Parameter get(@NotNull String name) {
        return this.parametersByName.get(name);
    }

    /**
     * @return The names of all parameters. The list can't get changed.
     */
    @NotNull
    public List<String> getNames() {
        return this.names;
    }

    /**
     * @return The names and legacy names of all parameters, in no particular order. The list can't get changed.
     */
    @NotNull
    public List<String> getAcceptedNames() {
        return this.acceptedNames;
    }

    /**
     * @return All parameters. The list can't get changed.
     */
    @NotNull
    public List<Parameter> asList() {
        return this.parameters;
    }

    public boolean isEmpty() {
        return this.parameters.isEmpty();
    }

    /**
     * Renames all {@linkplain Parameter#getLegacyNames() legacy names} to the real ones. Everything that gets its values from somewhere else than the text of a placeholder needs this, for example from a file or a command.
     *
     * @return A new map in the same order. If a parameter stands there with multiple names, the real one wins. Names without a parameter stay the way they are.
     */
    @NotNull
    public Map<String, String> toRealNames(@NotNull Map<String, String> values) {
        Map<String, String> renamed = new LinkedHashMap<>();
        values.forEach((name, value) -> {
            Parameter parameter = this.get(name);
            String realName = (parameter != null) ? parameter.getName() : name;
            if (realName.equals(name) || !values.containsKey(realName)) renamed.put(realName, value);
        });
        return renamed;
    }

    /**
     * If the value of the parameter matters while the other ones have these values. Editors can hide it otherwise. Doesn't check if the parameters it depends on are used themselves.
     */
    public boolean isUsed(@NotNull Parameter parameter, @NotNull ParameterValues values) {
        for (ParameterCondition condition : parameter.getConditions()) {
            if (!this.isTrue(condition, values)) return false;
        }
        return true;
    }

    /**
     * The type the parameter has while the other ones have these values, see {@link Parameter.Builder#typeWhen(String, String, ParameterType)}.
     */
    @NotNull
    public ParameterType getType(@NotNull Parameter parameter, @NotNull ParameterValues values) {
        for (Parameter.TypeOverride override : parameter.getTypeOverrides()) {
            if (this.isTrue(override.condition(), values)) return override.type();
        }
        return parameter.getType();
    }

    private boolean isTrue(@NotNull ParameterCondition condition, @NotNull ParameterValues values) {
        return condition.values().contains(read(this.parametersByName.get(condition.parameterName()), values));
    }

    /**
     * Conditions compare values the way they get read, so {@code " TRUE"} is the same as {@code true}, and invalid ones count as the default value.
     */
    @NotNull
    private static String read(@NotNull Parameter parameter, @NotNull ParameterValues values) {
        return switch (parameter.getType()) {
            case BOOLEAN -> String.valueOf(values.getBoolean(parameter));
            case CHOICE -> values.getChoice(parameter);
            case INTEGER -> String.valueOf(values.getLong(parameter));
            default -> values.getString(parameter);
        };
    }

    @Override
    @NotNull
    public Iterator<Parameter> iterator() {
        return this.parameters.iterator();
    }

    @Override
    @NotNull
    public String toString() {
        return this.parameters.toString();
    }

}
