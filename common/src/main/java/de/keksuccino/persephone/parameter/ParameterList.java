package de.keksuccino.persephone.parameter;

import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;

/**
 * All parameters of one thing that people can configure, like a placeholder or a condition. Also knows how the parameters depend on each other. Never changes.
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
            for (Parameter.ConditionalValue<ParameterType> type : parameter.getConditionalTypes()) this.checkCondition(parameter, type.condition());
            for (Parameter.ConditionalValue<Identifier> lookup : parameter.getConditionalLookups()) this.checkCondition(parameter, lookup.condition());
        }
    }

    /**
     * @throws IllegalArgumentException If two parameters have the same name, or if one depends on a parameter or value that doesn't exist, or on a {@linkplain Parameter#isList() list}.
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
        // It isn't clear if one entry or all of them would have to fit
        if (other.isList()) throw new IllegalArgumentException("The parameter '" + parameter.getName() + "' depends on '" + name + "', which doesn't work because that's a list");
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
        ParameterType type = this.findValue(parameter.getConditionalTypes(), values);
        return (type != null) ? type : parameter.getType();
    }

    /**
     * Where the suggestions for the value come from while the other parameters have these values, see {@link Parameter.Builder#lookupWhen(String, String, Identifier)}. NULL if there are none.
     */
    @Nullable
    public Identifier getLookup(@NotNull Parameter parameter, @NotNull ParameterValues values) {
        Identifier lookup = this.findValue(parameter.getConditionalLookups(), values);
        return (lookup != null) ? lookup : parameter.getLookup();
    }

    /**
     * Gets everything the user can pick for the value while the other parameters have these values. Not made for every frame, because some lists have thousands of entries. Only for the main thread.
     *
     * @return Empty if the parameter has no lookup, or if there is nothing to pick right now.
     */
    @NotNull
    public List<ParameterLookup.Entry> getLookupEntries(@NotNull Parameter parameter, @NotNull ParameterValues values) {
        return Parameter.getLookupEntries(this.getLookup(parameter, values));
    }

    /**
     * What users should see as value of the parameter in lists, rows and sentences. Missing values show the default value, and empty ones show {@link Parameter#getEmptyText()} if there is one. Everything
     * else looks like in {@link Parameter#getDisplayText(String, ParameterType)}.
     */
    @NotNull
    public String getDisplayText(@NotNull Parameter parameter, @NotNull ParameterValues values) {
        String value = values.getString(parameter);
        ParameterType type = this.getType(parameter, values);
        String emptyText = (value.isEmpty() || parameter.isMissing(value, type)) ? parameter.getEmptyText() : null;
        return (emptyText != null) ? emptyText : parameter.getDisplayText(value, type);
    }

    /**
     * @return The first value whose condition is true, or NULL if there is none.
     */
    @Nullable
    private <T> T findValue(@NotNull List<Parameter.ConditionalValue<T>> conditionalValues, @NotNull ParameterValues values) {
        for (Parameter.ConditionalValue<T> conditionalValue : conditionalValues) {
            if (this.isTrue(conditionalValue.condition(), values)) return conditionalValue.value();
        }
        return null;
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

    /**
     * Finds all parameters with missing or invalid values, so user interfaces can warn about them. Leaves out parameters that aren't {@linkplain #isUsed used} right now, and everything that nobody can know
     * because of unknown values. Too slow for every frame.
     *
     * @param isUnknown If a value only becomes the real one later, for example because it has placeholders in it. Normally {@code PlaceholderParser::containsPlaceholders}.
     * @return A new list in the order of the parameters, with one problem per parameter at most.
     */
    @NotNull
    public List<ParameterProblem> findProblems(@NotNull ParameterValues values, @NotNull Predicate<String> isUnknown) {
        return this.findProblems(values, isUnknown, UnaryOperator.identity());
    }

    /**
     * Like {@link #findProblems(ParameterValues, Predicate)}, for values that something still changes before the code gets them.
     *
     * @param processor Does the same change. Only the check if a value is {@linkplain Parameter#isValid(String, ParameterType) valid} uses its result.
     */
    @NotNull
    public List<ParameterProblem> findProblems(@NotNull ParameterValues values, @NotNull Predicate<String> isUnknown, @NotNull UnaryOperator<String> processor) {
        List<ParameterProblem> problems = new ArrayList<>();
        for (Parameter parameter : this.parameters) {
            // There should never be a wrong problem, so this leaves out everything that depends on an unknown value
            if (dependsOnUnknownValue(parameter, values, isUnknown) || !this.isUsed(parameter, values)) continue;
            String value = values.getValue(parameter);
            if ((value != null) && isUnknown.test(value)) continue;
            ParameterType type = this.getType(parameter, values);
            if (parameter.isMissing(value, type)) {
                if (!parameter.isOptional()) problems.add(new ParameterProblem(parameter, ParameterProblem.Type.MISSING));
            } else if (!parameter.isValid(processor.apply(value), type)) {
                problems.add(new ParameterProblem(parameter, ParameterProblem.Type.INVALID));
            }
        }
        return problems;
    }

    /**
     * Nobody knows if the parameter gets used and which type it has, as long as that depends on an unknown value.
     */
    private static boolean dependsOnUnknownValue(@NotNull Parameter parameter, @NotNull ParameterValues values, @NotNull Predicate<String> isUnknown) {
        for (String name : parameter.getDependencies()) {
            String value = values.getValue(name);
            if ((value != null) && isUnknown.test(value)) return true;
        }
        return false;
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
