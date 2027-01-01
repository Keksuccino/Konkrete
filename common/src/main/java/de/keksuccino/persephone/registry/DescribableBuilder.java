package de.keksuccino.persephone.registry;

import de.keksuccino.persephone.parameter.Parameter;
import de.keksuccino.persephone.text.Translations;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * Everything that the builders of {@link Describable} things have in common: their identifier, texts and category. {@link ConfigurableBuilder} adds what placeholders and conditions need, and
 * {@link de.keksuccino.persephone.event.EventType.Builder} what events need.
 *
 * @param <B> The builder itself, so all methods can return it.
 */
public abstract class DescribableBuilder<B extends DescribableBuilder<B>> {

    private final String id;
    private final List<Availability> availability;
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

    protected DescribableBuilder(@NotNull String id, @NotNull List<Availability> availability) {
        this.id = Objects.requireNonNull(id);
        this.availability = List.copyOf(availability);
    }

    /**
     * @return This builder.
     */
    @NotNull
    protected abstract B self();

    /**
     * Adds old identifiers that still work. Needed if the identifier changes, or the texts and files of users would break. If something else has one of them as its normal identifier, that one wins.
     *
     * @see Describable#getLegacyIdentifiers()
     */
    @NotNull
    public B legacyIdentifiers(@NotNull String... identifiers) {
        this.legacyIdentifiers.addAll(List.of(identifiers));
        return this.self();
    }

    /**
     * Takes all texts from the language files. With the key {@code mymod.events.coins_changed}, the name is {@code mymod.events.coins_changed.name} and the description {@code mymod.events.coins_changed.desc}.
     *
     * <p>None of them has to exist. Without a name, it's a readable version of the identifier. An own {@link #displayName} or {@link #description} still wins.</p>
     */
    @NotNull
    public B localizationKey(@NotNull String localizationKey) {
        this.localizationKey = Objects.requireNonNull(localizationKey);
        return this.self();
    }

    /**
     * Gets asked every time, so the name can follow the language of the game. By default, it's a readable version of the identifier.
     */
    @NotNull
    public B displayName(@NotNull Supplier<String> displayName) {
        this.displayName = Objects.requireNonNull(displayName);
        return this.self();
    }

    /**
     * Gets asked every time, so the description can follow the language of the game.
     */
    @NotNull
    public B description(@NotNull Supplier<String> description) {
        this.description = Objects.requireNonNull(description);
        return this.self();
    }

    /**
     * {@link Category#OTHER} by default.
     */
    @NotNull
    public B category(@NotNull Category category) {
        this.category = Objects.requireNonNull(category);
        return this.self();
    }

    /**
     * Marks this as deprecated. It still works, but user interfaces can warn about it.
     *
     * @param identifier What people should use instead.
     * @see Describable#getSuccessor()
     */
    @NotNull
    public B successor(@NotNull String identifier) {
        this.successor = Objects.requireNonNull(identifier);
        return this.self();
    }

    @NotNull
    protected final ConfigurableSettings createSettings(@NotNull List<Parameter> parameters, boolean mainThreadOnly, boolean clientOnly) {
        String id = this.id;
        String key = this.localizationKey;
        String nameKey = (key != null) ? (key + ".name") : null;
        String descriptionKey = (key != null) ? (key + ".desc") : null;
        List<Parameter> localizedParameters = (key != null) ? Configurable.localizeParameters(key, parameters) : parameters;
        Supplier<String> displayName = (this.displayName != null) ? this.displayName : () -> Translations.getName(nameKey, id);
        Supplier<String> description = (this.description != null) ? this.description : () -> (descriptionKey != null) ? Translations.find(descriptionKey) : null;
        return new ConfigurableSettings(id, this.availability, localizedParameters, this.legacyIdentifiers, key, displayName, description, this.category, this.successor, mainThreadOnly, clientOnly);
    }

}
