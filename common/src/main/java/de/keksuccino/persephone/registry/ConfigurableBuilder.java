package de.keksuccino.persephone.registry;

import de.keksuccino.persephone.parameter.Parameter;
import de.keksuccino.persephone.parameter.ParameterType;
import org.jetbrains.annotations.NotNull;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Everything that the builders of simple placeholders, conditions and so on have in common, see {@link de.keksuccino.persephone.placeholder.SimplePlaceholder#builder} and
 * {@link de.keksuccino.persephone.condition.SimpleCondition#builder}.
 *
 * @param <B> The builder itself, so all methods can return it.
 */
public abstract class ConfigurableBuilder<B extends ConfigurableBuilder<B>> extends DescribableBuilder<B> {

    private final List<Parameter> parameters = new ArrayList<>();
    private boolean mainThreadOnly = false;
    private boolean clientOnly = false;

    protected ConfigurableBuilder(@NotNull String id, @NotNull List<Availability> availability) {
        super(id, availability);
    }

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
    @Override
    @NotNull
    public B localizationKey(@NotNull String localizationKey) {
        return super.localizationKey(localizationKey);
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
        return this.createSettings(this.parameters, this.mainThreadOnly, this.clientOnly);
    }

}
