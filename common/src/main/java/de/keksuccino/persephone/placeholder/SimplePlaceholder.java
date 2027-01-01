package de.keksuccino.persephone.placeholder;

import de.keksuccino.persephone.parameter.Parameter;
import de.keksuccino.persephone.registry.Availability;
import de.keksuccino.persephone.registry.Category;
import de.keksuccino.persephone.registry.ConfigurableBuilder;
import de.keksuccino.persephone.registry.ConfigurableSettings;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;

/**
 * A placeholder that doesn't need its own class. If its code gets too long for this, extend {@link LocalizedPlaceholder} instead.
 *
 * <pre>{@code
 * PlaceholderRegistry.register("mymod", SimplePlaceholder.builder("mymod_coins", Availability.WORLD, dps -> String.valueOf(getCoins(dps.getString("player", "Steve"))))
 *         .parameter("player", "Steve")
 *         .localizationKey("mymod.placeholders.coins")
 *         .category(Category.PLAYER)
 *         .mainThreadOnly()
 *         .build());
 * }</pre>
 */
public final class SimplePlaceholder extends Placeholder {

    private final Function<DeserializedPlaceholderString, String> replacement;
    private final ConfigurableSettings settings;
    private final boolean perOccurrence;

    private SimplePlaceholder(@NotNull ConfigurableSettings settings, @NotNull Function<DeserializedPlaceholderString, String> replacement, boolean perOccurrence) {
        super(settings.id());
        this.settings = settings;
        this.replacement = replacement;
        this.perOccurrence = perOccurrence;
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
    public static Builder builder(@NotNull String id, @NotNull Availability availability, @NotNull Function<DeserializedPlaceholderString, String> replacement) {
        return builder(id, List.of(availability), replacement);
    }

    /**
     * Starts a new placeholder that works in more than one place.
     *
     * @param id Has to be unique across all mods, like {@code mymod_coins}. {@link #builder(String, Availability, Function)} has all rules for it.
     * @param availability At least one place, see {@link Placeholder#getAvailability()}.
     * @param replacement Returns the text for the placeholder. Has to be fast and thread-safe, see {@link Placeholder#getReplacementFor(DeserializedPlaceholderString)}.
     */
    @NotNull
    public static Builder builder(@NotNull String id, @NotNull List<Availability> availability, @NotNull Function<DeserializedPlaceholderString, String> replacement) {
        return new Builder(id, availability, replacement);
    }

    @Override
    @Nullable
    public String getReplacementFor(@NotNull DeserializedPlaceholderString dps) {
        return this.replacement.apply(dps);
    }

    @Override
    @NotNull
    public List<Availability> getAvailability() {
        return this.settings.availability();
    }

    @Override
    @NotNull
    public List<Parameter> getParameters() {
        return this.settings.parameters();
    }

    @Override
    @NotNull
    public String getDisplayName() {
        return this.settings.displayName().get();
    }

    @Override
    @Nullable
    public String getDescription() {
        return this.settings.description().get();
    }

    @Override
    @NotNull
    public Category getCategory() {
        return this.settings.category();
    }

    @Override
    @NotNull
    public List<String> getLegacyIdentifiers() {
        return this.settings.legacyIdentifiers();
    }

    @Override
    @Nullable
    public String getSuccessor() {
        return this.settings.successor();
    }

    @Override
    public boolean isEvaluatedPerOccurrence(@NotNull DeserializedPlaceholderString dps) {
        return this.perOccurrence;
    }

    @Override
    public boolean canRunAsync() {
        return !this.settings.mainThreadOnly();
    }

    @Override
    public boolean isClientOnly() {
        return this.settings.clientOnly();
    }

    public static final class Builder extends ConfigurableBuilder<Builder> {

        private final Function<DeserializedPlaceholderString, String> replacement;
        private boolean perOccurrence = false;

        private Builder(@NotNull String id, @NotNull List<Availability> availability, @NotNull Function<DeserializedPlaceholderString, String> replacement) {
            super(id, availability);
            this.replacement = Objects.requireNonNull(replacement);
        }

        @Override
        @NotNull
        protected Builder self() {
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
            return new SimplePlaceholder(this.createSettings(), this.replacement, this.perOccurrence);
        }

    }

}
