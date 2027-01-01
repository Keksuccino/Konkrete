package de.keksuccino.persephone.condition;

import de.keksuccino.persephone.parameter.Parameter;
import de.keksuccino.persephone.parameter.ParameterValues;
import de.keksuccino.persephone.registry.Availability;
import de.keksuccino.persephone.registry.Category;
import de.keksuccino.persephone.registry.ConfigurableBuilder;
import de.keksuccino.persephone.registry.ConfigurableSettings;
import de.keksuccino.persephone.text.Translations;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.List;
import java.util.Objects;
import java.util.function.BiPredicate;
import java.util.function.Predicate;

/**
 * A condition that doesn't need its own class. If its code gets too long for this, extend {@link LocalizedCondition} instead.
 *
 * <pre>{@code
 * // Something about the player. Also works on servers, for every player.
 * ConditionRegistry.register("mymod", SimpleCondition.forPlayer("mymod_is_burning", Player::isOnFire).localizationKey("mymod.conditions.is_burning").category(Category.PLAYER).build());
 * // Everything else
 * ConditionRegistry.register("mymod", SimpleCondition.builder("mymod_is_event_active", Availability.EVERYWHERE, (values, context) -> Events.isActive()).build());
 * }</pre>
 */
public final class SimpleCondition extends Condition {

    static final String SENTENCE_KEY = ".sentence";
    static final String NEGATED_SENTENCE_KEY = ".negated_sentence";

    private final BiPredicate<ParameterValues, ConditionContext> check;
    private final ConfigurableSettings settings;
    private final BiPredicate<ParameterValues, ConditionContext> loadingCheck;
    private final boolean sideEffects;

    private SimpleCondition(@NotNull ConfigurableSettings settings, @NotNull BiPredicate<ParameterValues, ConditionContext> check, @NotNull BiPredicate<ParameterValues, ConditionContext> loadingCheck, boolean sideEffects) {
        super(settings.id());
        this.settings = settings;
        this.check = check;
        this.loadingCheck = loadingCheck;
        this.sideEffects = sideEffects;
    }

    /**
     * Starts a new condition. {@link ConditionRegistry#register(String, Condition)} makes the finished one usable.
     *
     * @param id Has to be unique across all mods, so start it with your mod ID, like {@code mymod_has_coins}. Can only have the characters {@code a-z}, {@code 0-9}, {@code _} and {@code -}. Files of users have it, so if it changes
     *           one day, add the old one with {@link Builder#legacyIdentifiers(String...)}.
     * @param availability Where the condition works. If it's more than one place, use {@link #builder(String, List, BiPredicate)}.
     * @param check Returns if the condition is met. Gets called up to every frame and in many threads, so it has to be fast, and thread-safe unless the condition is {@link Builder#mainThreadOnly()}.
     *              {@link Condition#isMet(ParameterValues, ConditionContext)} has all rules.
     */
    @NotNull
    public static Builder builder(@NotNull String id, @NotNull Availability availability, @NotNull BiPredicate<ParameterValues, ConditionContext> check) {
        return builder(id, List.of(availability), check);
    }

    /**
     * Starts a new condition that works in more than one place.
     *
     * @param id Has to be unique across all mods, like {@code mymod_has_coins}. {@link #builder(String, Availability, BiPredicate)} has all rules for it.
     * @param availability At least one place, see {@link Condition#getAvailability()}.
     * @param check Returns if the condition is met. Has to be fast and thread-safe, see {@link Condition#isMet(ParameterValues, ConditionContext)}.
     */
    @NotNull
    public static Builder builder(@NotNull String id, @NotNull List<Availability> availability, @NotNull BiPredicate<ParameterValues, ConditionContext> check) {
        return new Builder(id, availability, check);
    }

    /**
     * Starts a new condition about the player of the {@link ConditionContext}. It works in worlds, only runs in the thread of the player, and is never met without a player. Its category is {@link Category#PLAYER}.
     *
     * @param id Has to be unique across all mods, like {@code mymod_is_burning}. {@link #builder(String, Availability, BiPredicate)} has all rules for it.
     * @param check Also gets players of servers, so it must not use classes of the client if the condition gets registered there too.
     */
    @NotNull
    public static Builder forPlayer(@NotNull String id, @NotNull Predicate<Player> check) {
        Objects.requireNonNull(check);
        return forPlayer(id, (player, values) -> check.test(player));
    }

    /**
     * Like {@link #forPlayer(String, Predicate)}, for conditions with parameters.
     */
    @NotNull
    public static Builder forPlayer(@NotNull String id, @NotNull BiPredicate<Player, ParameterValues> check) {
        Objects.requireNonNull(check);
        return builder(id, Availability.WORLD, (values, context) -> {
            Player player = context.getPlayer();
            return (player != null) && check.test(player, values);
        }).mainThreadOnly().category(Category.PLAYER);
    }

    @Override
    public boolean isMet(@NotNull ParameterValues values, @NotNull ConditionContext context) {
        return this.check.test(values, context);
    }

    @Override
    public boolean isLoading(@NotNull ParameterValues values, @NotNull ConditionContext context) {
        return this.loadingCheck.test(values, context);
    }

    @Override
    public boolean hasSideEffects() {
        return this.sideEffects;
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
    @Nullable
    public String getSentenceText() {
        return this.findText(SENTENCE_KEY);
    }

    @Override
    @Nullable
    public String getNegatedSentenceText() {
        return this.findText(NEGATED_SENTENCE_KEY);
    }

    @Nullable
    private String findText(@NotNull String key) {
        return (this.settings.localizationKey() != null) ? Translations.find(this.settings.localizationKey() + key) : null;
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
    public boolean canRunAsync() {
        return !this.settings.mainThreadOnly();
    }

    @Override
    public boolean isClientOnly() {
        return this.settings.clientOnly();
    }

    /**
     * {@link #localizationKey(String)} also sets where the sentences of the condition come from, see {@link LocalizedCondition} for all keys.
     */
    public static final class Builder extends ConfigurableBuilder<Builder> {

        private final BiPredicate<ParameterValues, ConditionContext> check;
        private BiPredicate<ParameterValues, ConditionContext> loadingCheck = (values, context) -> false;
        private boolean sideEffects = false;

        private Builder(@NotNull String id, @NotNull List<Availability> availability, @NotNull BiPredicate<ParameterValues, ConditionContext> check) {
            super(id, availability);
            this.check = Objects.requireNonNull(check);
        }

        @Override
        @NotNull
        protected Builder self() {
            return this;
        }

        /**
         * For conditions that have to wait for something, like the answer of a website. They aren't met while this returns true, also if they are negated.
         *
         * @param loadingCheck Has to start loading the value if nothing did that yet, see {@link Condition#isLoading(ParameterValues, ConditionContext)}.
         */
        @NotNull
        public Builder loadingWhile(@NotNull BiPredicate<ParameterValues, ConditionContext> loadingCheck) {
            this.loadingCheck = Objects.requireNonNull(loadingCheck);
            return this;
        }

        /**
         * For conditions that change something when they get checked, see {@link Condition#hasSideEffects()}.
         */
        @NotNull
        public Builder sideEffects() {
            this.sideEffects = true;
            return this;
        }

        @NotNull
        public SimpleCondition build() {
            return new SimpleCondition(this.createSettings(), this.check, this.loadingCheck, this.sideEffects);
        }

    }

}
