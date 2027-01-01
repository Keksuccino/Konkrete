package de.keksuccino.persephone.registry;

import de.keksuccino.persephone.parameter.Parameter;
import de.keksuccino.persephone.parameter.ParameterType;
import de.keksuccino.persephone.text.Translations;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * Everything that the builders of simple placeholders, conditions and so on have in common, see {@link de.keksuccino.persephone.placeholder.SimplePlaceholder#builder} and
 * {@link de.keksuccino.persephone.condition.SimpleCondition#builder}.
 *
 * @param <B> The builder itself, so all methods can return it.
 */
public abstract class ConfigurableBuilder<B extends ConfigurableBuilder<B>> {

    private final String id;
    private final List<Availability> availability;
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

    protected ConfigurableBuilder(@NotNull String id, @NotNull List<Availability> availability) {
        this.id = Objects.requireNonNull(id);
        this.availability = List.copyOf(availability);
    }

    /**
     * @return This builder.
     */
    @NotNull
    protected abstract B self();

    /**
     * Adds a parameter that people can set. The code only gets the values of parameters that got added here. If you forget one, its value is always missing, and nothing warns about that.
     *
     * <p>Keep the parameter in a constant. Then {@code values.getString(PLAYER)} can read its value, and returns its default value if it's missing.</p>
     */
    @NotNull
    public B parameter(@NotNull Parameter parameter) {
        this.parameters.add(Objects.requireNonNull(parameter));
        return this.self();
    }

    /**
     * Adds a parameter whose value can be any text.
     *
     * @param defaultValue What the value is at first when someone picks this from a list, see {@link Parameter.Builder#defaultValue(String)}. <b>It isn't the fallback for missing values</b>, because
     *                     {@code values.getString(name, fallback)} only knows its own one. To write the value only once, use {@link #parameter(Parameter)} with a constant.
     */
    @NotNull
    public B parameter(@NotNull String name, @NotNull String defaultValue) {
        return this.parameter(Parameter.builder(name, ParameterType.TEXT).defaultValue(defaultValue).build());
    }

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
     * Takes the name, the description and the texts of all parameters from the language files. With the key {@code mymod.placeholders.coins} and a parameter {@code player}, these are:
     *
     * <ul>
     *     <li>{@code mymod.placeholders.coins.name} and {@code mymod.placeholders.coins.desc}</li>
     *     <li>{@code mymod.placeholders.coins.params.player.name} and {@code mymod.placeholders.coins.params.player.desc}. {@link Parameter.Builder#localizationKey(String)} explains the other texts of
     *     parameters.</li>
     * </ul>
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

    /**
     * Limits this to the thread of the game, so all other threads skip it. Needed for everything that reads the world, the player, entities or screens, because that isn't safe in other threads. It's the main thread, and for conditions
     * about players of a server the thread of that server.
     *
     * @see Configurable#canRunAsync()
     */
    @NotNull
    public B mainThreadOnly() {
        this.mainThreadOnly = true;
        return this.self();
    }

    /**
     * Limits this to the client, so dedicated servers skip it. If its code uses classes of the client, also don't register it there, because dedicated servers crash as soon as they load such a class.
     *
     * @see Configurable#isClientOnly()
     */
    @NotNull
    public B clientOnly() {
        this.clientOnly = true;
        return this.self();
    }

    @NotNull
    protected final ConfigurableSettings createSettings() {
        String id = this.id;
        String key = this.localizationKey;
        String nameKey = (key != null) ? (key + ".name") : null;
        String descriptionKey = (key != null) ? (key + ".desc") : null;
        List<Parameter> localizedParameters = (key != null) ? Configurable.localizeParameters(key, this.parameters) : this.parameters;
        Supplier<String> displayName = (this.displayName != null) ? this.displayName : () -> Translations.getName(nameKey, id);
        Supplier<String> description = (this.description != null) ? this.description : () -> (descriptionKey != null) ? Translations.find(descriptionKey) : null;
        return new ConfigurableSettings(id, this.availability, localizedParameters, this.legacyIdentifiers, key, displayName, description, this.category, this.successor, this.mainThreadOnly, this.clientOnly);
    }

}
