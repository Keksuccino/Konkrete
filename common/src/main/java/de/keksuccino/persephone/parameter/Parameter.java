package de.keksuccino.persephone.parameter;

import de.keksuccino.persephone.file.type.MediaKind;
import de.keksuccino.persephone.math.MathUtils;
import de.keksuccino.persephone.text.TextKind;
import de.keksuccino.persephone.text.Translations;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Describes one parameter of something that people can configure, like a placeholder or a condition: what its value is, what it is by default, and everything an editor needs to show a fitting control for
 * it.
 *
 * <pre>{@code
 * private static final Parameter SLOT = Parameter.builder("slot", ParameterType.INTEGER).range(0, 42).defaultValue("0").build();
 * private static final Parameter FORMAT = Parameter.builder("format", ParameterType.CHOICE).options("current", "max").defaultValue("current").build();
 *
 * // The ParameterValues that a placeholder gets when it has to return its text, and a condition when it gets checked
 * int slot = values.getInt(SLOT);
 * }</pre>
 *
 * <p>Creating a parameter does nothing on its own. Placeholders and conditions hand theirs over to {@link de.keksuccino.persephone.registry.ConfigurableBuilder#parameter(Parameter)} or to the constructor
 * of their base class, like {@link de.keksuccino.persephone.placeholder.LocalizedPlaceholder}. They get the values in {@link de.keksuccino.persephone.placeholder.Placeholder#getReplacementFor} and
 * {@link de.keksuccino.persephone.condition.Condition#isMet}. Everything else keeps its parameters in a {@link ParameterList} and creates the {@link ParameterValues} by itself.</p>
 *
 * <p>Values always are texts, and {@link ParameterValues} reads them. Nothing checks or limits them before that, so code has to expect every value, also ones that {@link #isValid(String)} doesn't accept.
 * They can contain placeholders, which get replaced before the code reads them, so editors should always allow to enter some text instead of using the control. The value of a
 * {@linkplain Builder#list() list} has multiple entries, like {@code 1, 15}.</p>
 *
 * <p>All names and descriptions come from the language files, see {@link Builder#localizationKey(String)}. They follow the language of the game, so don't keep them.</p>
 *
 * <p>Instances never change, so they can be constants. They work in every thread, except for {@link #getInitialValue()} and {@link #getLookupEntries()}, which need the main thread.</p>
 */
public final class Parameter {

    private static final int MAX_DISPLAYED_DECIMALS = 4;

    private final String name;
    private final List<String> legacyNames;
    private final ParameterType type;
    private final boolean list;
    @Nullable
    private final String defaultValue;
    @Nullable
    private final String example;
    private final boolean optional;
    private final boolean hidden;
    @Nullable
    private final Double min;
    @Nullable
    private final Double max;
    @Nullable
    private final Double step;
    @Nullable
    private final NumberUnit unit;
    private final double displayScale;
    private final TextKind textKind;
    private final boolean multiLine;
    private final MediaKind mediaKind;
    private final List<ParameterOption> options;
    @Nullable
    private final Identifier lookup;
    private final KeyValueListFormat listFormat;
    private final boolean relativeCoordinates;
    private final List<ParameterCondition> conditions;
    private final List<ConditionalValue<ParameterType>> conditionalTypes;
    private final List<ConditionalValue<Identifier>> conditionalLookups;
    @Nullable
    private final Predicate<String> validator;
    @Nullable
    private final String localizationKey;
    // The default value the way ParameterValues reads it. It gets read in every frame, so it only gets parsed once.
    final int defaultInt;
    final long defaultLong;
    final float defaultFloat;
    final double defaultDouble;
    final boolean defaultBoolean;
    /** NULL without options. */
    @Nullable
    final String defaultChoice;

    private Parameter(@NotNull Builder builder) {
        this.name = builder.name;
        this.legacyNames = List.copyOf(builder.legacyNames);
        this.type = builder.type;
        this.list = builder.list;
        this.defaultValue = builder.defaultValue;
        this.example = builder.example;
        this.optional = builder.optional;
        this.hidden = builder.hidden;
        this.min = builder.min;
        this.max = builder.max;
        this.step = builder.step;
        this.unit = builder.unit;
        this.displayScale = builder.displayScale;
        this.textKind = builder.textKind;
        this.multiLine = builder.multiLine;
        this.mediaKind = builder.mediaKind;
        this.options = List.copyOf(builder.options);
        this.lookup = builder.lookup;
        this.listFormat = builder.listFormat;
        this.relativeCoordinates = builder.relativeCoordinates;
        this.conditions = List.copyOf(builder.conditions);
        this.conditionalTypes = List.copyOf(builder.conditionalTypes);
        this.conditionalLookups = List.copyOf(builder.conditionalLookups);
        this.validator = builder.validator;
        this.localizationKey = builder.localizationKey;
        this.defaultInt = ParameterSyntax.parseInt(this.defaultValue, 0);
        this.defaultLong = ParameterSyntax.parseLong(this.defaultValue, 0L);
        this.defaultFloat = ParameterSyntax.parseFloat(this.defaultValue, 0.0F);
        this.defaultDouble = ParameterSyntax.parseDouble(this.defaultValue, 0.0D);
        this.defaultBoolean = Boolean.TRUE.equals(ParameterSyntax.parseBoolean(this.defaultValue));
        ParameterOption defaultOption = (this.defaultValue != null) ? this.findOption(this.defaultValue) : null;
        if ((defaultOption == null) && !this.options.isEmpty()) defaultOption = this.options.getFirst();
        this.defaultChoice = (defaultOption != null) ? defaultOption.value() : null;
        if (this.canHaveType(ParameterType.CHOICE) && this.options.isEmpty()) throw new IllegalArgumentException("The parameter '" + this.name + "' needs options");
        if (this.canHaveType(ParameterType.LOOKUP) && (this.lookup == null) && this.conditionalLookups.isEmpty()) throw new IllegalArgumentException("The parameter '" + this.name + "' needs a lookup");
        // Also catches NaN, which is neither lower nor higher than anything
        if (!(((this.min != null) ? this.min : Double.NEGATIVE_INFINITY) <= ((this.max != null) ? this.max : Double.POSITIVE_INFINITY))) throw new IllegalArgumentException("The parameter '" + this.name + "' has invalid limits: " + this.min + " to " + this.max);
        this.checkOptions();
        if (this.list) this.checkList();
        // Catches typos right when the game starts. Empty defaults are fine, because they mean that there is no value that always works.
        if ((this.defaultValue != null) && !this.defaultValue.isEmpty() && !this.isValid(this.defaultValue)) throw new IllegalArgumentException("The default value of the parameter '" + this.name + "' isn't valid: " + this.defaultValue);
    }

    private boolean canHaveType(@NotNull ParameterType type) {
        return (this.type == type) || this.conditionalTypes.stream().anyMatch(conditionalType -> conditionalType.value() == type);
    }

    private void checkList() {
        for (ParameterType type : ParameterType.values()) {
            if (!type.canBeInList() && this.canHaveType(type)) throw new IllegalArgumentException("The parameter '" + this.name + "' can't be a list, because that doesn't work with the type " + type);
        }
        for (ParameterOption option : this.options) {
            if (!ListEntryReader.canBeEntry(option.value()) || !option.aliases().stream().allMatch(ListEntryReader::canBeEntry)) throw new IllegalArgumentException("The parameter '" + this.name + "' is a list, so its options can't be empty or have commas in them: " + option);
        }
    }

    private void checkOptions() {
        for (ParameterOption option : this.options) {
            if (this.findOption(option.value()) != option) throw new IllegalArgumentException("The parameter '" + this.name + "' has more than one option with the value '" + option.value() + "'");
            for (String alias : option.aliases()) {
                if (this.findOption(alias) != option) throw new IllegalArgumentException("The parameter '" + this.name + "' has more than one option with the value '" + alias + "'");
            }
        }
    }

    /**
     * Creates a builder for a new parameter.
     *
     * @param name What people write in front of the value in their texts and files, like {@code slot} in <code>{"placeholder":"mymod_item","params":{"slot":"5"}}</code>. Editors don't show it, they
     *             have {@link #getDisplayName()} for that. If it has to change one day, the old one has to become one of the {@linkplain Builder#legacyNames legacy names}.
     * @throws IllegalArgumentException If the name is empty or has quotes in it.
     */
    @NotNull
    public static Builder builder(@NotNull String name, @NotNull ParameterType type) {
        return new Builder(name, type);
    }

    /**
     * Creates a copy that can get changed.
     */
    @NotNull
    public Builder toBuilder() {
        return new Builder(this);
    }

    // ---------------------------------------- Value ----------------------------------------

    @NotNull
    public String getName() {
        return this.name;
    }

    /**
     * Old names that still work, so a parameter can get a better one without breaking the texts that have an old one. Placeholders always get their values with the {@linkplain #getName() real name}. Everything else has to use {@link ParameterList#toRealNames} for that.
     */
    @NotNull
    public List<String> getLegacyNames() {
        return this.legacyNames;
    }

    /**
     * The normal type. The parameter can have another one while other parameters have certain values, see {@link Builder#typeWhen(String, String, ParameterType)}. So editors have to use
     * {@link ParameterList#getType(Parameter, ParameterValues)}, or they show the wrong control.
     */
    @NotNull
    public ParameterType getType() {
        return this.type;
    }

    /**
     * If the value can have multiple entries with commas between them, like {@code 1, 15}, so editors have to let people add more than one. Every entry is a value of the {@linkplain #getType() type}.
     * Whitespace around entries doesn't matter, and empty entries get ignored.
     *
     * <p>Code has to read lists with {@link ParameterValues#getStrings(Parameter)} and the methods around it, because all others only know single values.</p>
     */
    public boolean isList() {
        return this.list;
    }

    /**
     * What gets used if the real value is missing or invalid, see {@link ParameterValues}.
     *
     * @return An empty text if there is no value that always works.
     */
    @NotNull
    public String getDefaultValue() {
        return (this.defaultValue != null) ? this.defaultValue : "";
    }

    /**
     * The value that something new should start with, like a placeholder that someone just picked from a list. Mostly the same as {@link #getDefaultValue()}, but parameters without own default value take the first entry of their
     * {@linkplain #getLookup() normal lookup}, for example the first server of the server list. {@linkplain #isList() Lists} then start with this one entry. Only for the main thread.
     */
    @NotNull
    public String getInitialValue() {
        if ((this.defaultValue != null) || (this.lookup == null)) return this.getDefaultValue();
        for (ParameterLookup.Entry entry : this.getLookupEntries()) {
            // Something with a comma in it would become multiple entries
            if (!this.list || ListEntryReader.canBeEntry(entry.value())) return entry.value();
        }
        return "";
    }

    /**
     * A hint for the user, for parameters whose default value doesn't already show how values look.
     */
    @Nullable
    public String getExample() {
        return this.example;
    }

    /**
     * If the value can be empty or missing. {@link #getEmptyText()} tells what that means.
     */
    public boolean isOptional() {
        return this.optional;
    }

    /**
     * If editors should not show the parameter, for example because it only makes sense for code.
     */
    public boolean isHidden() {
        return this.hidden;
    }

    /**
     * Checks if the value fits to the {@linkplain #getType() normal type}, the limits, the options and the validator of the parameter, so editors can warn about wrong values. Too slow for every frame.
     *
     * <p>Nothing stops values that aren't valid. {@link ParameterValues} still returns them if it can read them, for example numbers outside of the limits. This also doesn't check if things like files or
     * servers exist.</p>
     *
     * <p>In {@linkplain #isList() lists}, every entry has to be valid.</p>
     *
     * <p>If the type can change, only {@link #isValid(String, ParameterType)} gives the right result.</p>
     *
     * @param value Without placeholders in it.
     */
    public boolean isValid(@NotNull String value) {
        return this.isValid(value, this.type);
    }

    /**
     * Checks if the value is valid while the parameter has the given type. Always use this if you know the values of the other parameters, because the type can depend on them. Everything else works like
     * in {@link #isValid(String)}.
     *
     * @param value Without placeholders in it.
     * @param type The type the parameter has right now, see {@link ParameterList#getType(Parameter, ParameterValues)}.
     */
    public boolean isValid(@NotNull String value, @NotNull ParameterType type) {
        if (this.isMissing(value, type)) return this.optional;
        if (value.isEmpty() && this.optional) return true;
        if (!this.list) return this.isValidSingleValue(value, type);
        ListEntryReader entries = new ListEntryReader(value);
        while (entries.next()) {
            if (!this.isValidSingleValue(entries.get(), type)) return false;
        }
        return true;
    }

    /**
     * If the value or entry can be right for one of the types that this parameter can have. Ignores limits and the validator, so only values of a completely different type aren't accepted.
     */
    boolean acceptsSyntax(@NotNull String value) {
        if (this.acceptsSyntax(value, this.type)) return true;
        for (ConditionalValue<ParameterType> conditionalType : this.conditionalTypes) {
            if (this.acceptsSyntax(value, conditionalType.value())) return true;
        }
        return false;
    }

    private boolean acceptsSyntax(@NotNull String value, @NotNull ParameterType type) {
        return (type == ParameterType.CHOICE) ? (this.findOption(value) != null) : type.hasValidSyntax(value);
    }

    /**
     * @param value The whole value, or one entry of a list.
     */
    private boolean isValidSingleValue(@NotNull String value, @NotNull ParameterType type) {
        if (!type.hasValidSyntax(value)) return false;
        boolean valid = switch (type) {
            case CHOICE -> this.findOption(value) != null;
            case INTEGER -> this.isWholeNumberInRange(ParameterSyntax.parseLong(value, 0L));
            case DECIMAL -> this.isInRange(ParameterSyntax.parseDouble(value, 0.0D));
            case BLOCK_POS -> this.relativeCoordinates || ((value.indexOf('~') < 0) && (value.indexOf('^') < 0));
            default -> true;
        };
        return valid && ((this.validator == null) || this.validator.test(value));
    }

    /**
     * If there is no value, or nothing in it, so only {@linkplain #isOptional() optional} parameters work with it. Whitespace counts as nothing, except for texts and regular expressions.
     * {@linkplain #isList() Lists} of all types are missing if they have no entries, like an empty text or a single comma.
     *
     * @param type See {@link #isValid(String, ParameterType)}.
     */
    public boolean isMissing(@Nullable String value, @NotNull ParameterType type) {
        if (value == null) return true;
        return this.list ? !new ListEntryReader(value).next() : type.isEmpty(value);
    }

    // ---------------------------------------- Numbers ----------------------------------------

    /**
     * The lowest valid number, or NULL if there is no limit. Only editors and {@link #isValid(String)} use it. {@link ParameterValues} also returns lower numbers.
     */
    @Nullable
    public Double getMin() {
        return this.min;
    }

    /**
     * The highest valid number, or NULL if there is no limit. Only editors and {@link #isValid(String)} use it. {@link ParameterValues} also returns higher numbers.
     */
    @Nullable
    public Double getMax() {
        return this.max;
    }

    /**
     * Most code reads whole numbers as {@code int}, so bigger ones only count as valid if the parameter clearly wants them.
     */
    private boolean isWholeNumberInRange(long number) {
        boolean wantsLong = ((this.min != null) && (this.min < Integer.MIN_VALUE)) || ((this.max != null) && (this.max > Integer.MAX_VALUE));
        return (wantsLong || (number == (int) number)) && this.isInRange(number);
    }

    /**
     * If the number is between {@link #getMin()} and {@link #getMax()}. Both limits are valid numbers too.
     */
    public boolean isInRange(double number) {
        return ((this.min == null) || (number >= this.min)) && ((this.max == null) || (number <= this.max));
    }

    /**
     * How much buttons for more and less should change the {@linkplain #toDisplayedNumber displayed number}. NULL leaves that to the editor.
     */
    @Nullable
    public Double getStep() {
        return this.step;
    }

    /**
     * What the {@linkplain #toDisplayedNumber displayed number} stands for.
     */
    @Nullable
    public NumberUnit getUnit() {
        return this.unit;
    }

    /**
     * Converts a number from the value to the one that users should see, for example {@code 0.8} to {@code 80} percent.
     */
    public double toDisplayedNumber(double number) {
        return number * this.displayScale;
    }

    /**
     * The opposite of {@link #toDisplayedNumber(double)}.
     */
    public double fromDisplayedNumber(double displayedNumber) {
        return displayedNumber / this.displayScale;
    }

    // ---------------------------------------- Text, Files and Lists ----------------------------------------

    /**
     * How the text gets shown or used later, so editors can offer fitting tools. Changes nothing about the value. Only for {@link ParameterType#TEXT}.
     */
    @NotNull
    public TextKind getTextKind() {
        return this.textKind;
    }

    /**
     * If the value can have line breaks. Only for {@link ParameterType#TEXT}.
     */
    public boolean isMultiLine() {
        return this.multiLine;
    }

    /**
     * What kind of file the value should lead to. {@link MediaKind#OTHER} means all kinds. Only for {@link ParameterType#FILE}, {@link ParameterType#URL} and {@link ParameterType#FILE_OR_URL}.
     */
    @NotNull
    public MediaKind getMediaKind() {
        return this.mediaKind;
    }

    /**
     * How the entries of the value are separated. Only for {@link ParameterType#KEY_VALUE_LIST}.
     */
    @NotNull
    public KeyValueListFormat getListFormat() {
        return this.listFormat;
    }

    /**
     * If the value can have {@code ~} and {@code ^} in it. Only for {@link ParameterType#BLOCK_POS}.
     */
    public boolean allowsRelativeCoordinates() {
        return this.relativeCoordinates;
    }

    // ---------------------------------------- Options and Lookups ----------------------------------------

    /**
     * All values that people can pick while the type is {@link ParameterType#CHOICE}. Empty if the parameter has no options.
     */
    @NotNull
    public List<ParameterOption> getOptions() {
        return this.options;
    }

    /**
     * Finds the option that a value means.
     *
     * @param value Upper and lower case and whitespace around it don't matter. Can also be an alias.
     * @return NULL if there is no such option.
     */
    @Nullable
    public ParameterOption findOption(@NotNull String value) {
        String text = value.strip();
        for (ParameterOption option : this.options) {
            if (option.matches(text)) return option;
        }
        return null;
    }

    /**
     * Where the suggestions for the value normally come from, or NULL if there are none. Like the type, it can be another one while other parameters have certain values, see
     * {@link Builder#lookupWhen(String, String, Identifier)}. So editors have to use {@link ParameterList#getLookup(Parameter, ParameterValues)}, or they show the wrong suggestions.
     */
    @Nullable
    public Identifier getLookup() {
        return this.lookup;
    }

    /**
     * Gets everything the user can pick from the {@linkplain #getLookup() normal lookup}. If the lookup can change, only {@link ParameterList#getLookupEntries(Parameter, ParameterValues)} returns the right
     * entries. Not made for every frame, because some lists have thousands of entries. Only for the main thread.
     *
     * @return Empty if the parameter has no lookup, or if there is nothing to pick right now.
     */
    @NotNull
    public List<ParameterLookup.Entry> getLookupEntries() {
        return getLookupEntries(this.lookup);
    }

    @NotNull
    static List<ParameterLookup.Entry> getLookupEntries(@Nullable Identifier id) {
        ParameterLookup lookup = (id != null) ? ParameterLookups.get(id) : null;
        return (lookup != null) ? lookup.getEntries() : List.of();
    }

    // ---------------------------------------- Other Parameters ----------------------------------------

    /**
     * All of them have to be true, otherwise the value doesn't matter. Use {@link ParameterList#isUsed(Parameter, ParameterValues)} to check that.
     */
    @NotNull
    public List<ParameterCondition> getConditions() {
        return this.conditions;
    }

    /**
     * The names of all parameters that decide if this one gets used, and which type it has. As long as one of them has a placeholder as value, nobody can know that. The ones that only decide about the
     * {@linkplain Builder#lookupWhen(String, String, Identifier) lookup} are missing here, because suggestions never make a value valid or invalid.
     */
    @NotNull
    public Set<String> getDependencies() {
        Set<String> names = new LinkedHashSet<>();
        for (ParameterCondition condition : this.conditions) names.add(condition.parameterName());
        for (ConditionalValue<ParameterType> conditionalType : this.conditionalTypes) names.add(conditionalType.condition().parameterName());
        return names;
    }

    @NotNull
    List<ConditionalValue<ParameterType>> getConditionalTypes() {
        return this.conditionalTypes;
    }

    @NotNull
    List<ConditionalValue<Identifier>> getConditionalLookups() {
        return this.conditionalLookups;
    }

    // ---------------------------------------- Texts ----------------------------------------

    /**
     * The key that all texts of the parameter start with, or NULL if it has no texts.
     */
    @Nullable
    public String getLocalizationKey() {
        return this.localizationKey;
    }

    /**
     * @return A readable version of the name if there is no translation.
     */
    @NotNull
    public String getDisplayName() {
        return Translations.getName((this.localizationKey != null) ? (this.localizationKey + ".name") : null, this.name);
    }

    /**
     * What the parameter does.
     */
    @Nullable
    public String getDescription() {
        return (this.localizationKey != null) ? Translations.find(this.localizationKey + ".desc") : null;
    }

    /**
     * What an empty value means, for example {@code All items}. Editors can show it as hint in the empty field.
     */
    @Nullable
    public String getEmptyText() {
        return (this.localizationKey != null) ? Translations.find(this.localizationKey + ".empty") : null;
    }

    @NotNull
    public String getDisplayName(@NotNull ParameterOption option) {
        return Translations.getName((this.localizationKey != null) ? (this.localizationKey + ".options." + option.value()) : null, option.value());
    }

    /**
     * Turns the value into what users should see in lists and rows, for example {@code 80%} instead of {@code 0.8}. If the type can change, only {@link #getDisplayText(String, ParameterType)} gives the right
     * result. {@link ParameterList#getDisplayText(Parameter, ParameterValues)} also knows what to show for missing and empty values.
     *
     * @return The value itself if there is no better way to show it, for example because it has placeholders in it. In {@linkplain #isList() lists}, that counts for every entry.
     */
    @NotNull
    public String getDisplayText(@NotNull String value) {
        return this.getDisplayText(value, this.type);
    }

    /**
     * Like {@link #getDisplayText(String)}, but for the type the parameter has right now.
     *
     * @param type See {@link #isValid(String, ParameterType)}.
     */
    @NotNull
    public String getDisplayText(@NotNull String value, @NotNull ParameterType type) {
        if (!this.list) return this.getSingleDisplayText(value, type);
        ListEntryReader entries = new ListEntryReader(value);
        if (!entries.next()) return value;
        StringBuilder text = new StringBuilder(this.getSingleDisplayText(entries.get(), type));
        while (entries.next()) text.append(", ").append(this.getSingleDisplayText(entries.get(), type));
        return text.toString();
    }

    /**
     * @param value The whole value, or one entry of a list.
     */
    @NotNull
    private String getSingleDisplayText(@NotNull String value, @NotNull ParameterType type) {
        switch (type) {
            case BOOLEAN -> {
                Boolean enabled = ParameterSyntax.parseBoolean(value);
                if (enabled != null) return CommonComponents.optionStatus(enabled).getString();
            }
            case CHOICE -> {
                ParameterOption option = this.findOption(value);
                if (option != null) return this.getDisplayName(option);
            }
            case INTEGER, DECIMAL -> {
                Double number = ParameterSyntax.parseDouble(value);
                if (number == null) return value;
                String text = MathUtils.formatDecimal(this.toDisplayedNumber(number), MAX_DISPLAYED_DECIMALS);
                return (this.unit != null) ? this.unit.format(text) : text;
            }
            default -> {
            }
        }
        return value;
    }

    @Override
    @NotNull
    public String toString() {
        return this.name + " (" + this.type + ")";
    }

    /**
     * @param value What the parameter has instead of the normal one while the condition is true.
     */
    record ConditionalValue<T>(@NotNull ParameterCondition condition, @NotNull T value) {

        ConditionalValue {
            Objects.requireNonNull(value);
        }

    }

    public static final class Builder {

        private final String name;
        private final List<String> legacyNames = new ArrayList<>();
        private final ParameterType type;
        private boolean list = false;
        @Nullable
        private String defaultValue;
        @Nullable
        private String example;
        private boolean optional = false;
        private boolean hidden = false;
        @Nullable
        private Double min;
        @Nullable
        private Double max;
        @Nullable
        private Double step;
        @Nullable
        private NumberUnit unit;
        private double displayScale = 1.0D;
        private TextKind textKind = TextKind.PLAIN;
        private boolean multiLine = false;
        private MediaKind mediaKind = MediaKind.OTHER;
        private final List<ParameterOption> options = new ArrayList<>();
        @Nullable
        private Identifier lookup;
        private KeyValueListFormat listFormat = new KeyValueListFormat(",", ":");
        private boolean relativeCoordinates = false;
        private final List<ParameterCondition> conditions = new ArrayList<>();
        private final List<ConditionalValue<ParameterType>> conditionalTypes = new ArrayList<>();
        private final List<ConditionalValue<Identifier>> conditionalLookups = new ArrayList<>();
        @Nullable
        private Predicate<String> validator;
        @Nullable
        private String localizationKey;

        private Builder(@NotNull String name, @NotNull ParameterType type) {
            this.name = checkName(name);
            this.type = Objects.requireNonNull(type);
            if (type == ParameterType.SERVER_ADDRESS) this.lookup = ParameterLookups.SERVERS;
        }

        private Builder(@NotNull Parameter parameter) {
            this.name = parameter.name;
            this.legacyNames.addAll(parameter.legacyNames);
            this.type = parameter.type;
            this.list = parameter.list;
            this.defaultValue = parameter.defaultValue;
            this.example = parameter.example;
            this.optional = parameter.optional;
            this.hidden = parameter.hidden;
            this.min = parameter.min;
            this.max = parameter.max;
            this.step = parameter.step;
            this.unit = parameter.unit;
            this.displayScale = parameter.displayScale;
            this.textKind = parameter.textKind;
            this.multiLine = parameter.multiLine;
            this.mediaKind = parameter.mediaKind;
            this.options.addAll(parameter.options);
            this.lookup = parameter.lookup;
            this.listFormat = parameter.listFormat;
            this.relativeCoordinates = parameter.relativeCoordinates;
            this.conditions.addAll(parameter.conditions);
            this.conditionalTypes.addAll(parameter.conditionalTypes);
            this.conditionalLookups.addAll(parameter.conditionalLookups);
            this.validator = parameter.validator;
            this.localizationKey = parameter.localizationKey;
        }

        @NotNull
        private static String checkName(@NotNull String name) {
            if (name.isEmpty() || (name.indexOf('"') >= 0)) throw new IllegalArgumentException("The names of parameters can't be empty or have quotes in them: " + name);
            return name;
        }

        /**
         * Adds old names of the parameter that should still work, so it can get a better name without breaking texts that have an old one.
         *
         * @see Parameter#getLegacyNames()
         */
        @NotNull
        public Builder legacyNames(@NotNull String... names) {
            for (String name : names) this.legacyNames.add(checkName(name));
            return this;
        }

        /**
         * Allows multiple values with commas between them, like {@code 1, 15}. Everything else in this builder then belongs to the single entries, for example the {@linkplain #range(double, double) range}
         * and the {@linkplain #validator(Predicate) validator}. Only the default value is a whole list.
         *
         * <p>There is no way to escape commas, so this isn't made for entries that can have some, like the names of worlds. It only works with {@link ParameterType#TEXT}, {@link ParameterType#INTEGER},
         * {@link ParameterType#DECIMAL}, {@link ParameterType#CHOICE}, {@link ParameterType#LOOKUP} and {@link ParameterType#SERVER_ADDRESS}. Other parameters can't depend on the value of a list.</p>
         *
         * <pre>{@code
         * private static final Parameter SLOTS = Parameter.builder("slots", ParameterType.INTEGER).list().range(0, 42).defaultValue("0, 1").build();
         *
         * boolean selected = values.containsNumber(SLOTS, selectedSlot);
         * }</pre>
         *
         * @see Parameter#isList()
         */
        @NotNull
        public Builder list() {
            this.list = true;
            return this;
        }

        /**
         * Sets the value that gets used if the real one is missing or invalid. Editors also start with it, so it should be a value that works right away, and not a hint like {@code some_text}.
         *
         * <p>Leave it out if no value always works. Editors then start with the first entry of the lookup, or empty if there is none. Set it to an empty text to always start empty.</p>
         *
         * @see Parameter#getDefaultValue()
         * @see Parameter#getInitialValue()
         */
        @NotNull
        public Builder defaultValue(@NotNull String defaultValue) {
            this.defaultValue = Objects.requireNonNull(defaultValue);
            return this;
        }

        /**
         * Sets an example that shows people how values look. Only needed if the default value doesn't already do that.
         *
         * @see Parameter#getExample()
         */
        @NotNull
        public Builder example(@NotNull String example) {
            this.example = Objects.requireNonNull(example);
            return this;
        }

        /**
         * Allows the value to be empty or missing. Without this, that counts as a mistake that editors can warn about. Only a {@link ParameterType#TEXT} and a {@link ParameterType#REGEX} can always be
         * empty.
         *
         * @see Parameter#isOptional()
         */
        @NotNull
        public Builder optional() {
            this.optional = true;
            return this;
        }

        /**
         * Hides the parameter in editors, for example because it only makes sense for code. Also makes it {@linkplain #optional() optional}, because nobody can enter a value there.
         *
         * @see Parameter#isHidden()
         */
        @NotNull
        public Builder hidden() {
            this.hidden = true;
            this.optional = true;
            return this;
        }

        /**
         * Sets the lowest valid number. That's only for editors and their warnings, so the code still gets lower numbers and has to limit them itself if they would break something.
         *
         * @see Parameter#getMin()
         */
        @NotNull
        public Builder min(double min) {
            this.min = min;
            return this;
        }

        /**
         * Sets the lowest and the highest valid number.
         *
         * <p><b>The code still gets numbers outside of the range</b>, because it's only for editors and their warnings. If they would break something, limit them yourself, for example with
         * {@link MathUtils#clamp(int, int, int)}.</p>
         *
         * @see Parameter#getMin()
         * @see Parameter#getMax()
         */
        @NotNull
        public Builder range(double min, double max) {
            this.min = min;
            this.max = max;
            return this;
        }

        /**
         * Sets how much the buttons for more and less in editors change the number that people see. With a {@link #displayScale(double)} of 100, a step of 5 changes the real value by 0.05.
         *
         * @see Parameter#getStep()
         */
        @NotNull
        public Builder step(double step) {
            this.step = step;
            return this;
        }

        /**
         * Sets the unit that people see together with the number. It doesn't convert the number, so with {@link NumberUnit#PERCENT}, values from 0 to 1 also need a {@link #displayScale(double)} of 100.
         *
         * @see Parameter#getUnit()
         */
        @NotNull
        public Builder unit(@NotNull NumberUnit unit) {
            this.unit = Objects.requireNonNull(unit);
            return this;
        }

        /**
         * Lets people see another number than the one in the value. The {@linkplain #step(double) step} and the {@linkplain #unit(NumberUnit) unit} belong to the number they see. The default value and
         * the {@linkplain #range(double, double) limits} belong to the real one.
         *
         * @param displayScale Gets multiplied with the number before users see it, for example 100 for numbers from 0 to 1 that should look like percentages.
         * @see Parameter#toDisplayedNumber(double)
         */
        @NotNull
        public Builder displayScale(double displayScale) {
            if (!Double.isFinite(displayScale) || (displayScale == 0.0D)) throw new IllegalArgumentException("The scale can't be " + displayScale);
            this.displayScale = displayScale;
            return this;
        }

        /**
         * Tells editors how the text gets shown or used later, for example as Markdown. {@link TextKind#PLAIN} by default. Only for {@link ParameterType#TEXT}.
         *
         * @see Parameter#getTextKind()
         */
        @NotNull
        public Builder textKind(@NotNull TextKind textKind) {
            this.textKind = Objects.requireNonNull(textKind);
            return this;
        }

        /**
         * Tells editors that the value can have line breaks. Only for {@link ParameterType#TEXT}.
         *
         * @see Parameter#isMultiLine()
         */
        @NotNull
        public Builder multiLine() {
            this.multiLine = true;
            return this;
        }

        /**
         * Tells editors what kind of file the value should lead to, for example an image. By default, it can be any file. Only for {@link ParameterType#FILE}, {@link ParameterType#URL} and
         * {@link ParameterType#FILE_OR_URL}.
         *
         * @see Parameter#getMediaKind()
         */
        @NotNull
        public Builder mediaKind(@NotNull MediaKind mediaKind) {
            this.mediaKind = Objects.requireNonNull(mediaKind);
            return this;
        }

        /**
         * Adds multiple values that people can pick, without aliases. Every {@link ParameterType#CHOICE} needs at least one option.
         *
         * @see Parameter#getOptions()
         */
        @NotNull
        public Builder options(@NotNull String... values) {
            for (String value : values) this.option(value);
            return this;
        }

        /**
         * Adds one value that people can pick, for a {@link ParameterType#CHOICE}.
         *
         * @param aliases Other values that mean the same, see {@link ParameterOption#aliases()}.
         */
        @NotNull
        public Builder option(@NotNull String value, @NotNull String... aliases) {
            this.options.add(new ParameterOption(value, List.of(aliases)));
            return this;
        }

        /**
         * Sets the list that editors get suggestions for the value from. Every {@link ParameterType#LOOKUP} needs one, but it works for all other types too, for example to suggest something for a text.
         * {@link #lookupWhen} can replace it while another parameter has a certain value.
         *
         * @param lookup The ID of one of the {@link ParameterLookups}. It can get registered later.
         */
        @NotNull
        public Builder lookup(@NotNull Identifier lookup) {
            this.lookup = Objects.requireNonNull(lookup);
            return this;
        }

        /**
         * Sets what stands between the entries, keys and values of a {@link ParameterType#KEY_VALUE_LIST}. By default, lists look like {@code 1:first,2:second}.
         *
         * @see Parameter#getListFormat()
         */
        @NotNull
        public Builder listFormat(@NotNull KeyValueListFormat listFormat) {
            this.listFormat = Objects.requireNonNull(listFormat);
            return this;
        }

        /**
         * Allows {@code ~} and {@code ^} in the value, like in commands. Without this, they aren't valid. Only for {@link ParameterType#BLOCK_POS}.
         *
         * @see Parameter#allowsRelativeCoordinates()
         */
        @NotNull
        public Builder relativeCoordinates() {
            this.relativeCoordinates = true;
            return this;
        }

        /**
         * Tells editors that the value only matters while another parameter has one of the given values. If this gets called more than once, all conditions have to be true.
         *
         * @param values Written the same way as {@link ParameterValues} returns them, so {@code true} or {@code false} for booleans, and the {@link ParameterOption#value()} for choices.
         */
        @NotNull
        public Builder onlyWhen(@NotNull String parameterName, @NotNull String... values) {
            this.conditions.add(new ParameterCondition(parameterName, List.of(values)));
            return this;
        }

        /**
         * Changes the type while another parameter has the given value, for example for a text that becomes a regular expression.
         *
         * @param value See {@link #onlyWhen(String, String...)}.
         */
        @NotNull
        public Builder typeWhen(@NotNull String parameterName, @NotNull String value, @NotNull ParameterType type) {
            this.conditionalTypes.add(new ConditionalValue<>(new ParameterCondition(parameterName, List.of(value)), type));
            return this;
        }

        /**
         * Changes the {@linkplain #lookup(Identifier) lookup} while another parameter has the given value, for example to suggest the tags of items instead of the ones of blocks. If more than one fits, the
         * first one wins.
         *
         * <pre>{@code
         * Parameter.builder("tag", ParameterType.LOOKUP).lookup(BLOCK_TAGS).lookupWhen("type", "item", ITEM_TAGS).build();
         * }</pre>
         *
         * <p>The normal lookup should be the one for the default value of the other parameter, because {@link Parameter#getInitialValue()} always uses it. Without a normal one, there are no suggestions while
         * no value fits.</p>
         *
         * @param value See {@link #onlyWhen(String, String...)}.
         * @see ParameterList#getLookup(Parameter, ParameterValues)
         */
        @NotNull
        public Builder lookupWhen(@NotNull String parameterName, @NotNull String value, @NotNull Identifier lookup) {
            this.conditionalLookups.add(new ConditionalValue<>(new ParameterCondition(parameterName, List.of(value)), lookup));
            return this;
        }

        /**
         * Sets an own check for values, which only runs if the type, the limits and the options already accept the value. In a {@linkplain #list() list}, it checks every entry on its own, without whitespace
         * around it. There can only be one, so a second call replaces the first check.
         *
         * <p>Like the rest of {@link Parameter#isValid(String)}, it's only for warnings, so the code still gets values that fail. The default value has to pass it too, or {@link #build()} throws an
         * exception.</p>
         */
        @NotNull
        public Builder validator(@NotNull Predicate<String> validator) {
            this.validator = Objects.requireNonNull(validator);
            return this;
        }

        /**
         * All texts of the parameter start with this key. Its name has {@code .name} behind it, its description {@code .desc}, the text for empty values {@code .empty}, and the name of an option {@code .options.} and the value of the option.
         * None of them has to exist.
         *
         * <p>Normally, whoever has the parameter sets the key on its own, like {@code mymod.placeholders.coins.params.player}. An own key is good for parameters that multiple things share.</p>
         */
        @NotNull
        public Builder localizationKey(@NotNull String localizationKey) {
            this.localizationKey = Objects.requireNonNull(localizationKey);
            return this;
        }

        /**
         * Creates the parameter. Mistakes throw an exception right away, so they show up when the game starts.
         *
         * @throws IllegalArgumentException If a {@link ParameterType#CHOICE} has no options, if a {@link ParameterType#LOOKUP} has no lookup, if two options have the same value or alias (upper and lower
         *                                  case don't matter), if the lowest number is higher than the highest one, if a {@link #list() list} can have a type that doesn't work with that, or an option with
         *                                  a comma, or if the default value isn't empty and not {@linkplain Parameter#isValid(String) valid}.
         */
        @NotNull
        public Parameter build() {
            return new Parameter(this);
        }

    }

}
