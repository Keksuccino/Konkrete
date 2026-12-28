package de.keksuccino.persephone.placeholder;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * A placeholder that doesn't need its own class.
 *
 * <pre>{@code
 * PlaceholderRegistry.register(SimplePlaceholder.builder("mymod_coins", dps -> String.valueOf(getCoins(dps.getString("player", ""))))
 *         .value("player", "Steve")
 *         .displayName(() -> I18n.get("mymod.placeholders.coins"))
 *         .category(PlaceholderCategory.PLAYER)
 *         .mainThreadOnly()
 *         .build());
 * }</pre>
 */
public final class SimplePlaceholder extends Placeholder {

    private final Function<DeserializedPlaceholderString, String> replacement;
    private final Map<String, String> exampleValues;
    private final List<String> valueNames;
    private final List<String> alternativeIdentifiers;
    private final Supplier<String> displayName;
    private final Supplier<List<String>> description;
    private final Supplier<String> category;
    private final boolean mainThreadOnly;
    private final boolean clientOnly;
    private final boolean perOccurrence;

    private SimplePlaceholder(@NotNull Builder builder) {
        super(builder.id);
        this.replacement = builder.replacement;
        this.exampleValues = new LinkedHashMap<>(builder.exampleValues);
        this.valueNames = List.copyOf(builder.exampleValues.keySet());
        this.alternativeIdentifiers = List.copyOf(builder.alternativeIdentifiers);
        this.displayName = builder.displayName;
        this.description = builder.description;
        this.category = builder.category;
        this.mainThreadOnly = builder.mainThreadOnly;
        this.clientOnly = builder.clientOnly;
        this.perOccurrence = builder.perOccurrence;
    }

    /**
     * @param id See {@link Placeholder#Placeholder(String)}.
     * @param replacement See {@link Placeholder#getReplacementFor(DeserializedPlaceholderString)}. NULL keeps the placeholder as it stands in the text.
     */
    @NotNull
    public static Builder builder(@NotNull String id, @NotNull Function<DeserializedPlaceholderString, String> replacement) {
        return new Builder(id, replacement);
    }

    @Override
    @Nullable
    public String getReplacementFor(@NotNull DeserializedPlaceholderString dps) {
        return this.replacement.apply(dps);
    }

    @Override
    @NotNull
    public List<String> getValueNames() {
        return this.valueNames;
    }

    @Override
    @NotNull
    public String getDisplayName() {
        return this.displayName.get();
    }

    @Override
    @Nullable
    public List<String> getDescription() {
        return this.description.get();
    }

    @Override
    @Nullable
    public String getCategory() {
        return this.category.get();
    }

    @Override
    @NotNull
    public DeserializedPlaceholderString getDefaultPlaceholderString() {
        return DeserializedPlaceholderString.build(this.getIdentifier(), this.exampleValues);
    }

    @Override
    @NotNull
    public List<String> getAlternativeIdentifiers() {
        return this.alternativeIdentifiers;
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
        private final Function<DeserializedPlaceholderString, String> replacement;
        private final Map<String, String> exampleValues = new LinkedHashMap<>();
        private final List<String> alternativeIdentifiers = new ArrayList<>();
        private Supplier<String> displayName;
        private Supplier<List<String>> description = () -> null;
        private Supplier<String> category = () -> null;
        private boolean mainThreadOnly = false;
        private boolean clientOnly = false;
        private boolean perOccurrence = false;

        private Builder(@NotNull String id, @NotNull Function<DeserializedPlaceholderString, String> replacement) {
            this.id = Objects.requireNonNull(id);
            this.replacement = Objects.requireNonNull(replacement);
            this.displayName = () -> id;
        }

        /**
         * Adds a value that the placeholder supports.
         *
         * @param example The content of the value when someone picks the placeholder from a list.
         */
        @NotNull
        public Builder value(@NotNull String name, @NotNull String example) {
            this.exampleValues.put(Objects.requireNonNull(name), Objects.requireNonNull(example));
            return this;
        }

        /**
         * @see Placeholder#getAlternativeIdentifiers()
         */
        @NotNull
        public Builder alternativeIdentifier(@NotNull String identifier) {
            this.alternativeIdentifiers.add(Objects.requireNonNull(identifier));
            return this;
        }

        /**
         * Gets asked every time, so the name can follow the language of the game. By default, it's the identifier.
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
        public Builder description(@NotNull Supplier<List<String>> description) {
            this.description = Objects.requireNonNull(description);
            return this;
        }

        @NotNull
        public Builder category(@NotNull PlaceholderCategory category) {
            return this.category(category::getDisplayName);
        }

        /**
         * Gets asked every time, so the name of the category can follow the language of the game.
         */
        @NotNull
        public Builder category(@NotNull Supplier<String> category) {
            this.category = Objects.requireNonNull(category);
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
