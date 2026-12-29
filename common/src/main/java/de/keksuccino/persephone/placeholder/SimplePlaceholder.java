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
 * A placeholder that doesn't need its own class. If its code gets too long for this, extend {@link LocalizedPlaceholder} instead.
 *
 * <pre>{@code
 * PlaceholderRegistry.register("mymod", SimplePlaceholder.builder("mymod_coins", PlaceholderAvailability.WORLD, dps -> String.valueOf(getCoins(dps.getString("player", "Steve"))))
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
     * Starts a new placeholder. {@link PlaceholderRegistry#register(String, Placeholder)} makes the finished one usable in texts.
     *
     * @param id Has to be unique across all mods, so start it with your mod ID, like {@code mymod_coins}. Can only have the characters {@code a-z}, {@code 0-9}, {@code _} and {@code -}. Users write
     *           it in their texts, so if it changes one day, add the old one with {@link Builder#legacyIdentifiers(String...)}.
     * @param availability Where the placeholder works. If it's more than one place, use {@link #builder(String, List, Function)}.
     * @param replacement Returns the text for the placeholder. Gets called up to every frame and in many threads, so it has to be fast, and thread-safe unless the placeholder is
     *                    {@link Builder#mainThreadOnly()}. NULL keeps the placeholder as it stands in the text. {@link Placeholder#getReplacementFor(DeserializedPlaceholderString)} has all rules,
     *                    also the one for texts that other people wrote.
     */
    @NotNull
    public static Builder builder(@NotNull String id, @NotNull PlaceholderAvailability availability, @NotNull Function<DeserializedPlaceholderString, String> replacement) {
        return builder(id, List.of(availability), replacement);
    }

    /**
     * Starts a new placeholder that works in more than one place.
     *
     * @param id Has to be unique across all mods, like {@code mymod_coins}. {@link #builder(String, PlaceholderAvailability, Function)} has all rules for it.
     * @param availability At least one place, see {@link Placeholder#getAvailability()}.
     * @param replacement Returns the text for the placeholder. Has to be fast and thread-safe, see {@link Placeholder#getReplacementFor(DeserializedPlaceholderString)}.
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
         * Adds a parameter that people can write in the placeholder. The placeholder only gets the values of parameters that got added here. If you forget one, its value is always missing, and its text
         * becomes a part of the value in front of it. Nothing warns about that.
         *
         * <p>Keep the parameter in a constant. Then {@code dps.getString(PLAYER)} can read its value, and returns its default value if it's missing in the text.</p>
         */
        @NotNull
        public Builder parameter(@NotNull Parameter parameter) {
            this.parameters.add(Objects.requireNonNull(parameter));
            return this;
        }

        /**
         * Adds a parameter whose value can be any text.
         *
         * @param defaultValue What new placeholders start with, for example when someone picks this one from a list, see {@link Parameter.Builder#defaultValue(String)}. <b>It isn't the fallback for
         *                     missing values</b>, because {@code dps.getString(name, fallback)} only knows its own one. To write the value only once, use {@link #parameter(Parameter)} with a
         *                     constant.
         */
        @NotNull
        public Builder parameter(@NotNull String name, @NotNull String defaultValue) {
            return this.parameter(Parameter.builder(name, ParameterType.TEXT).defaultValue(defaultValue).build());
        }

        /**
         * Adds old identifiers of this placeholder that still work in texts. Needed if the identifier changes, or the texts of users would break. If another placeholder has one of them as its normal
         * identifier, that one wins.
         *
         * @see Placeholder#getLegacyIdentifiers()
         */
        @NotNull
        public Builder legacyIdentifiers(@NotNull String... identifiers) {
            this.legacyIdentifiers.addAll(List.of(identifiers));
            return this;
        }

        /**
         * Takes the name, the description and the texts of all parameters from the language files. With the key {@code mymod.placeholders.coins} and a parameter {@code player}, these are:
         *
         * <ul>
         *     <li>{@code mymod.placeholders.coins.name} and {@code mymod.placeholders.coins.desc}</li>
         *     <li>{@code mymod.placeholders.coins.params.player.name} and {@code mymod.placeholders.coins.params.player.desc}. {@link Parameter.Builder#localizationKey(String)} explains the other
         *     texts of parameters.</li>
         * </ul>
         *
         * <p>None of them has to exist. Without a name, it's a readable version of the identifier. An own {@link #displayName} or {@link #description} still wins.</p>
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
         * Marks the placeholder as deprecated. It still works, but user interfaces can warn about it.
         *
         * @param identifier The placeholder that people should use instead.
         * @see Placeholder#getSuccessor()
         */
        @NotNull
        public Builder successor(@NotNull String identifier) {
            this.successor = Objects.requireNonNull(identifier);
            return this;
        }

        /**
         * Limits the placeholder to the main thread. Needed for everything that reads the world, the player, entities or screens, because that isn't safe in other threads. All other threads then keep
         * the placeholder as it stands in the text.
         *
         * @see Placeholder#canRunAsync()
         */
        @NotNull
        public Builder mainThreadOnly() {
            this.mainThreadOnly = true;
            return this;
        }

        /**
         * Limits the placeholder to the client. Dedicated servers then keep it as it stands in the text. If its code uses classes of the client, also don't register it there, because dedicated
         * servers crash as soon as they load such a class.
         *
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
