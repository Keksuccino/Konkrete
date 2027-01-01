package de.keksuccino.persephone.placeholder;

import de.keksuccino.persephone.parameter.Parameter;
import de.keksuccino.persephone.parameter.ParameterType;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * Variables that only exist for one text or one thing that runs, like the value of a slider in the script of that slider, the entry of a loop, or the data of an event. People use them as
 * {@code $$name}, the same way as the variables of mods.
 *
 * <pre>{@code
 * LocalVariables variables = LocalVariables.of("value", () -> String.valueOf(slider.getValue()));
 * String text = PlaceholderParser.replacePlaceholders("Volume: $$value%", variables, false);
 * }</pre>
 *
 * <ul>
 *     <li><b>Names:</b> The longest name wins, like everywhere (see {@link VariableReferences}). If a variable of a mod has the same name, the local one wins.</li>
 *     <li><b>Values</b> get inserted exactly as they are, so placeholders, {@code $$} references and {@code &} formatting codes in them stay the way they are written. It's different if a variable
 *     stands in the parameter of a placeholder: what the placeholder returns gets parsed again, and that can contain the value. <b>So values that other people wrote have to be escaped</b>, see
 *     {@link Placeholder#getReplacementFor}.</li>
 *     <li><b>Only the parse that got them knows them.</b> Texts that placeholders parse on their own don't, and neither do {@linkplain PlaceholderParser#preview(String) previews} and
 *     {@link ParsedPlaceholder#getReplacement()}.</li>
 * </ul>
 *
 * <p>Objects never change, so they work in every thread. They are cheap to create, for example a new one for every entry of a loop.</p>
 */
public final class LocalVariables {

    public static final LocalVariables EMPTY = new LocalVariables(Map.of());

    /** Never changes, and has the order the variables got added in. */
    private final Map<String, Variable> variables;

    private LocalVariables(@NotNull Map<String, Variable> variables) {
        this.variables = variables;
    }

    /**
     * @param value See {@link Builder#variable(String, Supplier)}.
     * @throws IllegalArgumentException If the name isn't {@linkplain #isValidName(String) valid}.
     */
    @NotNull
    public static LocalVariables of(@NotNull String name, @NotNull Supplier<String> value) {
        return builder().variable(name, value).build();
    }

    /**
     * @param values The names with their values, see {@link Builder#variable(String, Supplier)}. Gets copied.
     * @throws IllegalArgumentException If a name isn't {@linkplain #isValidName(String) valid}.
     */
    @NotNull
    public static LocalVariables of(@NotNull Map<String, Supplier<String>> values) {
        Builder builder = builder();
        values.forEach(builder::variable);
        return builder.build();
    }

    @NotNull
    public static Builder builder() {
        return new Builder();
    }

    /**
     * Checks names that users can choose, because all other ones throw an exception. Names can have letters, digits, {@code _}, {@code -} and {@code .} in them. Everything else could break the
     * placeholder around the variable, or never get found, because the parser changes it first.
     */
    public static boolean isValidName(@NotNull String name) {
        for (int i = 0; i < name.length(); i++) {
            char character = name.charAt(i);
            if (!Character.isLetterOrDigit(character) && (character != '_') && (character != '-') && (character != '.')) return false;
        }
        return !name.isEmpty();
    }

    /**
     * Combines the variables of both, for example for a loop in a script that already has variables. Changes none of them.
     *
     * @param other Its variables win if both have one with the same name.
     */
    @NotNull
    public LocalVariables with(@NotNull LocalVariables other) {
        if (other.isEmpty()) return this;
        if (this.isEmpty()) return other;
        Map<String, Variable> combined = new LinkedHashMap<>(this.variables);
        combined.putAll(other.variables);
        return new LocalVariables(combined);
    }

    public boolean isEmpty() {
        return this.variables.isEmpty();
    }

    /**
     * Gets the current value of a variable.
     *
     * @param name Without the {@code $$}.
     * @return NULL if there is no such variable, or if getting its value failed.
     */
    @Nullable
    public String get(@NotNull String name) {
        Variable variable = this.variables.get(name);
        return (variable != null) ? variable.getValue() : null;
    }

    /**
     * Describes every variable, in the order they got added, for user interfaces that list and explain them. Variables that got added without definition only have a name.
     */
    @NotNull
    public List<Parameter> getDefinitions() {
        List<Parameter> definitions = new ArrayList<>(this.variables.size());
        for (Variable variable : this.variables.values()) {
            definitions.add((variable.definition() != null) ? variable.definition() : Parameter.builder(variable.name(), ParameterType.TEXT).build());
        }
        return Collections.unmodifiableList(definitions);
    }

    /**
     * Finds the variable with the longest name that starts at the given index of the text. Doesn't ask for its value.
     *
     * @param nameStart The index right after the {@code $$}.
     */
    @Nullable
    Variable find(@NotNull String text, int nameStart) {
        return VariableReferences.findLongestName(text, nameStart, this.variables.values(), Variable::name);
    }

    /**
     * @param definition NULL if the variable only has a name. Most variables never get shown in a user interface, so they only get a definition when something asks for it.
     */
    record Variable(@NotNull String name, @Nullable Parameter definition, @NotNull Supplier<String> value) {

        /**
         * @return NULL if the supplier failed. That gets logged, but not every frame.
         */
        @Nullable
        String getValue() {
            try {
                String value = this.value.get();
                return (value != null) ? value : "";
            } catch (Exception ex) {
                PlaceholderEvaluator.logError("[PERSEPHONE] Failed to get the value of local variable: " + this.name, ex);
                return null;
            }
        }

    }

    public static final class Builder {

        private final Map<String, Variable> variables = new LinkedHashMap<>();

        private Builder() {
        }

        /**
         * Adds a variable without description.
         *
         * @param name Without the {@code $$}.
         * @param value Gets asked for every reference to the variable, in the thread that parses the text, and never if the text doesn't use it. NULL becomes an empty text. If it throws an exception,
         *              the reference stays in the text, like a placeholder that fails.
         * @throws IllegalArgumentException If the name isn't {@linkplain LocalVariables#isValidName(String) valid}, or if there already is a variable with the same name.
         */
        @NotNull
        public Builder variable(@NotNull String name, @NotNull Supplier<String> value) {
            return this.add(new Variable(name, null, value));
        }

        /**
         * Adds a variable that user interfaces can explain.
         *
         * @param definition Its name is the name of the variable, and its type, description and example tell people what they get. {@linkplain Parameter#getLegacyNames() Legacy names} don't work for
         *                   variables.
         * @param value See {@link #variable(String, Supplier)}.
         * @throws IllegalArgumentException If the name isn't {@linkplain LocalVariables#isValidName(String) valid}, or if there already is a variable with the same name.
         */
        @NotNull
        public Builder variable(@NotNull Parameter definition, @NotNull Supplier<String> value) {
            return this.add(new Variable(definition.getName(), definition, value));
        }

        @NotNull
        private Builder add(@NotNull Variable variable) {
            Objects.requireNonNull(variable.value());
            if (!isValidName(variable.name())) throw new IllegalArgumentException("The names of variables can only have letters, digits, '_', '-' and '.' in them: '" + variable.name() + "'");
            if (this.variables.putIfAbsent(variable.name(), variable) != null) throw new IllegalArgumentException("There already is a variable with the name '" + variable.name() + "'");
            return this;
        }

        @NotNull
        public LocalVariables build() {
            return this.variables.isEmpty() ? EMPTY : new LocalVariables(new LinkedHashMap<>(this.variables));
        }

    }

}
