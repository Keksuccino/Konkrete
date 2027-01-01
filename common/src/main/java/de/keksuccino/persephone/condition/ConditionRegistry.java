package de.keksuccino.persephone.condition;

import de.keksuccino.persephone.parameter.ParameterList;
import de.keksuccino.persephone.parameter.ParameterSentence;
import de.keksuccino.persephone.registry.Category;
import de.keksuccino.persephone.registry.DescribableRegistry;
import de.keksuccino.persephone.registry.SkipListeners;
import de.keksuccino.persephone.util.LogCooldownTracker;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * All conditions of all mods. Everything that uses conditions can use all of them, no matter which mod it belongs to.
 */
public final class ConditionRegistry {

    private static final Logger LOGGER = LogManager.getLogger();
    private static final long LOG_COOLDOWN_MILLIS = 600_000L;
    private static final LogCooldownTracker LOG_COOLDOWN = new LogCooldownTracker(LOG_COOLDOWN_MILLIS, 256, 100_000L);

    private static final DescribableRegistry<Condition> REGISTRY = new DescribableRegistry<>("condition");
    private static final SkipListeners<Condition> SKIP_LISTENERS = new SkipListeners<>();

    private ConditionRegistry() {
    }

    /**
     * Makes a condition usable for all mods. Call this once for every condition while the game starts, for example in the initializer of your mod.
     *
     * <ul>
     *     <li><b>Never register conditions that use classes of the client on dedicated servers</b>, because these crash as soon as they load such a class. {@link Condition#isClientOnly()} doesn't prevent that.</li>
     *     <li>Conditions stay registered until the game closes, so they can't get removed or replaced.</li>
     *     <li>Instances that already got loaded find the new condition too.</li>
     * </ul>
     *
     * @param modId The mod that adds the condition.
     * @throws IllegalArgumentException If the identifier has characters that aren't allowed, if the parameters aren't valid, or if the condition has no {@linkplain Condition#getAvailability() place where it works}.
     * @throws IllegalStateException If there already is a condition with the same identifier.
     */
    public static void register(@NotNull String modId, @NotNull Condition condition) {
        if (condition.getAvailability().isEmpty()) throw new IllegalArgumentException("[PERSEPHONE] The condition '" + condition.getIdentifier() + "' has to work somewhere!");
        REGISTRY.register(modId, condition);
    }

    /**
     * @return A new list with all conditions, in the order they got registered.
     */
    @NotNull
    public static List<Condition> getConditions() {
        return REGISTRY.getAll();
    }

    /**
     * Collects all conditions for a list where someone can pick one. Skips the ones that don't want to show up there, see {@link Condition#isShownInLists()}.
     *
     * @return Categories and conditions are sorted by their name in the current language, with {@link Category#OTHER} at the end.
     */
    @NotNull
    public static Map<Category, List<Condition>> getConditionsByCategory() {
        return REGISTRY.getByCategory();
    }

    /**
     * @return The condition with that identifier or, if there is none, the first registered one that has it as {@linkplain Condition#getLegacyIdentifiers() legacy identifier}.
     */
    @Nullable
    public static Condition getCondition(@Nullable String identifier) {
        return REGISTRY.get(identifier);
    }

    /**
     * @return Everything the registry knows about the condition that {@link #getCondition(String)} finds, like the mod that added it.
     */
    @Nullable
    public static DescribableRegistry.Registration<Condition> getRegistration(@Nullable String identifier) {
        return REGISTRY.getRegistration(identifier);
    }

    /**
     * Returns the parameters of the condition. They get read once when the condition gets registered. Conditions that aren't registered get asked directly.
     */
    @NotNull
    public static ParameterList getParameters(@NotNull Condition condition) {
        return REGISTRY.getParameters(condition);
    }

    /**
     * Increases with every registration, so instances can tell when they have to look for their condition again.
     */
    static long getRevision() {
        return REGISTRY.getRevision();
    }

    // ---------------------------------------- Problems ----------------------------------------

    /**
     * Adds a listener for conditions that can't get checked because they only work in the main thread or on the client, for example to show an error to the user.
     *
     * <p>It runs in the thread that tried to check the condition, which mostly isn't the main thread. So use {@link de.keksuccino.persephone.threading.ClientExecutor#INSTANCE} to open a screen or dialog.</p>
     *
     * <p>Every condition only gets reported once until the game closes. Add the listener while the game starts, because it never hears about conditions that got reported before.</p>
     */
    public static void addSkipListener(@NotNull Consumer<Condition> listener) {
        SKIP_LISTENERS.add(listener);
    }

    public static void removeSkipListener(@NotNull Consumer<Condition> listener) {
        SKIP_LISTENERS.remove(listener);
    }

    static void notifySkipListeners(@NotNull Condition condition) {
        SKIP_LISTENERS.notifyAbout(condition);
    }

    /**
     * Logs typos in the sentences of a condition. Languages load after the conditions got registered, so this only works when something shows the sentence.
     */
    static void reportUnknownSlots(@NotNull Condition condition, @NotNull ParameterSentence sentence) {
        List<String> unknownNames = sentence.findUnknownNames(getParameters(condition));
        if (unknownNames.isEmpty()) return;
        if (!LOG_COOLDOWN.tryAcquire("sentence:" + condition.getIdentifier(), System.currentTimeMillis())) return;
        LOGGER.warn("[PERSEPHONE] The sentence of the condition '{}' uses parameters that don't exist: {}", condition.getIdentifier(), unknownNames);
    }

    /**
     * Gets called every time something checks such a condition.
     */
    static void reportUnknownCondition(@NotNull String identifier, @Nullable String modId) {
        if (!LOG_COOLDOWN.tryAcquire(identifier, System.currentTimeMillis())) return;
        LOGGER.warn("[PERSEPHONE] There is no condition with the identifier '{}'. {}", identifier, (modId != null) ? ("It belongs to the mod '" + modId + "'.") : "Maybe a mod is missing.");
    }

}
