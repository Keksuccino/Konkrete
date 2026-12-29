package de.keksuccino.persephone.placeholder;

import de.keksuccino.persephone.parameter.Parameter;
import de.keksuccino.persephone.parameter.ParameterType;
import de.keksuccino.persephone.registry.Category;
import de.keksuccino.persephone.text.Translations;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * A placeholder that doesn't need its own class.
 *
 * <pre>{@code
 * PlaceholderRegistry.register("mymod", SimplePlaceholder.builder("mymod_coins", PlaceholderAvailability.WORLD, dps -> String.valueOf(getCoins(dps.getString("player", ""))))
 *         .parameter("player", "Steve")
 *         .localizationKey("mymod.placeholders.coins")
 *         .category(Category.PLAYER)
 *         .mainThreadOnly()
 *         .build());
 * }</pre>
 */
public final class SimplePlaceholder extends Placeholder {

    private final Function<DeserializedPlaceholderString, String> replacement;
    private final List<PlaceholderAvailability> availability;
    private final List<Parameter> parameters;
    private final List<String> legacyIdentifiers;
    private final Supplier<String> displayName;
    private final Supplier<String> description;
    private final Category category;
    @Nullable
    private final String successor;
    private final boolean mainThreadOnly;
    private final boolean clientOnly;
    private final boolean perOccurrence;

    private SimplePlaceholder(@NotNull Builder builder) {
        super(builder.id);
        this.replacement = builder.replacement;
        this.availability = builder.availability;
        this.parameters = (builder.localizationKey != null) ? LocalizedPlaceholder.localize(builder.localizationKey, builder.parameters) : List.copyOf(builder.parameters);
        this.legacyIdentifiers = List.copyOf(builder.legacyIdentifiers);
        String key = builder.localizationKey;
        String nameKey = (key != null) ? (key + ".name") : null;
        this.displayName = (builder.displayName != null) ? builder.displayName : () -> Translations.getName(nameKey, this.id);
        this.description = (builder.description != null) ? builder.description : () -> (key != null) ? Translations.find(key + ".desc") : null;
        this.category = builder.category;
        this.successor = builder.successor;
        this.mainThreadOnly = builder.mainThreadOnly;
        this.clientOnly = builder.clientOnly;
        this.perOccurrence = builder.perOccurrence;
    }

    /**
     * @param availability Where the placeholder works. If it's more than one place, use {@link #builder(String, List, Function)}.
     * @param replacement See {@link Placeholder#getReplacementFor(DeserializedPlaceholderString)}. NULL keeps the placeholder as it stands in the text.
     */
    @NotNull
    public static Builder builder(@NotNull String id, @NotNull PlaceholderAvailability availability, @NotNull Function<DeserializedPlaceholderString, String> replacement) {
        return builder(id, List.of(availability), replacement);
    }

    /**
     * @param availability See {@link Placeholder#getAvailability()}.
     * @see #builder(String, PlaceholderAvailability, Function)
     */
    @NotNull
    public static Builder builder(@NotNull String id, @NotNull List<PlaceholderAvailability> availability, @NotNull Function<DeserializedPlaceholderString, String> replacement) {
        return new Builder(id, availability, replacement);
    }

    @Override
    @Nullable
    public String getReplacementFor(@NotNull DeserializedPlaceholderString dps) {
        return this.replacement.apply(dps);
    }

    @Override
    @NotNull
    public List<PlaceholderAvailability> getAvailability() {
        return this.availability;
    }

    @Override
    @NotNull
    public List<Parameter> getParameters() {
        return this.parameters;
    }

    @Override
    @NotNull
    public String getDisplayName() {
        return this.displayName.get();
    }

    @Override
    @Nullable
    public String getDescription() {
        return this.description.get();
    }

    @Override
    @NotNull
    public Category getCategory() {
        return this.category;
    }

    @Override
    @NotNull
    public List<String> getLegacyIdentifiers() {
        return this.legacyIdentifiers;
    }

    @Override
    @Nullable
    public String getSuccessor() {
        return this.successor;
    }

    @Override
    public boolean isEvaluatedPerOccurrence(@NotNull DeserializedPlaceholderString dps) {
        return this.perOccurrence;
    }

    @Override
    public boolean canRunAsync() {
        return !this.mainThreadOnly;
    }

    @Override
    public boolean isClientOnly() {
        return this.clientOnly;
    }

    public static final class Builder {

        private final String id;
        private final List<PlaceholderAvailability> availability;
        private final Function<DeserializedPlaceholderString, String> replacement;
        private final List<Parameter> parameters = new ArrayList<>();
        private final List<String> legacyIdentifiers = new ArrayList<>();
        @Nullable
        private String localizationKey;
        @Nullable
        private Supplier<String> displayName;
        @Nullable
        private Supplier<String> description;
        private Category category = Category.OTHER;
        @Nullable
        private String successor;
        private boolean mainThreadOnly = false;
        private boolean clientOnly = false;
        private boolean perOccurrence = false;

        private Builder(@NotNull String id, @NotNull List<PlaceholderAvailability> availability, @NotNull Function<DeserializedPlaceholderString, String> replacement) {
            this.id = Objects.requireNonNull(id);
            this.availability = List.copyOf(availability);
            this.replacement = Objects.requireNonNull(replacement);
        }

        /**
         * Adds a parameter that the placeholder supports. All others get ignored.
         */
        @NotNull
        public Builder parameter(@NotNull Parameter parameter) {
            this.parameters.add(Objects.requireNonNull(parameter));
            return this;
        }

        /**
         * Adds a parameter whose value can be any text.
         *
         * @param defaultValue See {@link Parameter.Builder#defaultValue(String)}.
         */
        @NotNull
        public Builder parameter(@NotNull String name, @NotNull String defaultValue) {
            return this.parameter(Parameter.builder(name, ParameterType.TEXT).defaultValue(defaultValue).build());
        }

        /**
         * @see Placeholder#getLegacyIdentifiers()
         */
        @NotNull
        public Builder legacyIdentifiers(@NotNull String... identifiers) {
            this.legacyIdentifiers.addAll(List.of(identifiers));
            return this;
        }

        /**
         * Takes the name, the description and the texts of all parameters from the language files, like {@link LocalizedPlaceholder} does it. An own {@link #displayName} or {@link #description} still wins.
         */
        @NotNull
        public Builder localizationKey(@NotNull String localizationKey) {
            this.localizationKey = Objects.requireNonNull(localizationKey);
            return this;
        }

        /**
         * Gets asked every time, so the name can follow the language of the game. By default, it's a readable version of the identifier.
         */
        @NotNull
        public Builder displayName(@NotNull Supplier<String> displayName) {
            this.displayName = Objects.requireNonNull(displayName);
            return this;
        }

        /**
         * Gets asked every time, so the description can follow the language of the game.
         */
        @NotNull
        public Builder description(@NotNull Supplier<String> description) {
            this.description = Objects.requireNonNull(description);
            return this;
        }

        /**
         * {@link Category#OTHER} by default.
         */
        @NotNull
        public Builder category(@NotNull Category category) {
            this.category = Objects.requireNonNull(category);
            return this;
        }

        /**
         * Marks the placeholder as deprecated.
         *
         * @see Placeholder#getSuccessor()
         */
        @NotNull
        public Builder successor(@NotNull String identifier) {
            this.successor = Objects.requireNonNull(identifier);
            return this;
        }

        /**
         * @see Placeholder#canRunAsync()
         */
        @NotNull
        public Builder mainThreadOnly() {
            this.mainThreadOnly = true;
            return this;
        }

        /**
         * @see Placeholder#isClientOnly()
         */
        @NotNull
        public Builder clientOnly() {
            this.clientOnly = true;
            return this;
        }

        /**
         * For placeholders that return a new value on every call, see {@link Placeholder#isEvaluatedPerOccurrence(DeserializedPlaceholderString)}.
         */
        @NotNull
        public Builder perOccurrence() {
            this.perOccurrence = true;
            return this;
        }

        @NotNull
        public SimplePlaceholder build() {
            return new SimplePlaceholder(this);
        }

    }

}
