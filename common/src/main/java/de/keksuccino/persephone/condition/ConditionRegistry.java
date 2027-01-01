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
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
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
    /** The mods of conditions that only exist on the client, by the identifier of the condition. */
    private static final Map<String, String> CLIENT_ONLY_MODS = new ConcurrentHashMap<>();
    private static final AtomicLong DECLARATIONS = new AtomicLong();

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
     * Tells dedicated servers which conditions your mod only registers on the client. Without that, a server can't tell them from the conditions of missing mods if a file doesn't say which mod they belong to, like most files that people
     * write by hand. They would get {@linkplain ConditionResult#SKIPPED skipped} then, and with it, they are never met.
     *
     * <p>Call this on both sides, or only on dedicated servers. It doesn't matter if it happens before or after registering the conditions.</p>
     *
     * @param modId The mod that the conditions belong to.
     * @param identifiers Also the {@linkplain Condition#getLegacyIdentifiers() legacy ones}.
     */
    public static void declareClientOnly(@NotNull String modId, @NotNull Collection<String> identifiers) {
        Objects.requireNonNull(modId);
        for (String identifier : identifiers) CLIENT_ONLY_MODS.putIfAbsent(identifier, modId);
        DECLARATIONS.incrementAndGet();
    }

    /**
     * @return The mod that said that it only registers this condition on the client, or NULL if there is none.
     */
    @Nullable
    static String getClientOnlyMod(@NotNull String identifier) {
        return CLIENT_ONLY_MODS.get(identifier);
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
     * Increases with every registration and declaration, so instances can tell when they have to look for their condition again.
     */
    static long getRevision() {
        return REGISTRY.getRevision() + DECLARATIONS.get();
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
        if (getClientOnlyMod(identifier) != null) {
            LOGGER.warn("[PERSEPHONE] The condition '{}' of the mod '{}' only exists on the client, so it's never met here.", identifier, modId);
            return;
        }
        LOGGER.warn("[PERSEPHONE] There is no condition with the identifier '{}'. {}", identifier, (modId != null) ? ("It belongs to the mod '" + modId + "'.") : "Maybe a mod is missing.");
    }

}
