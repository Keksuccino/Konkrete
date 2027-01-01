package de.keksuccino.persephone.condition;

import de.keksuccino.persephone.placeholder.LocalVariables;
import de.keksuccino.persephone.threading.MainThread;
import net.minecraft.client.Minecraft;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.context.ContextKey;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * What conditions get checked for: the player and the level they are about, and everything else that they can only know from the code that checks them.
 *
 * <pre>{@code
 * // On the client, for the player in front of the screen
 * boolean met = conditions.isMet();
 * // On a server, for one of its players. Has to run in the thread of the server.
 * boolean met = conditions.isMet(ConditionContext.of(serverPlayer));
 * // With variables that people can use as $$coins in the parameters of the conditions
 * boolean met = conditions.isMet(ConditionContext.of(LocalVariables.of("coins", () -> String.valueOf(coins))));
 * }</pre>
 *
 * <p>Placeholders in the parameters don't know the context. They always return what the current side knows, so on a server, they never know for which player something gets checked. Use variables for such values.</p>
 *
 * <p>Instances never change. Don't keep the ones with a player or level longer than these exist, because both would stay in memory.</p>
 */
public final class ConditionContext {

    /** On the client, this is about its player and the world they are in. On dedicated servers, there is no player and no level. */
    public static final ConditionContext DEFAULT = builder().build();

    @Nullable
    private final Player player;
    @Nullable
    private final Level level;
    private final LocalVariables variables;
    private final Map<ContextKey<?>, Object> data;
    @Nullable
    private final ConditionInstance instance;

    private ConditionContext(@Nullable Player player, @Nullable Level level, @NotNull LocalVariables variables, @NotNull Map<ContextKey<?>, Object> data, @Nullable ConditionInstance instance) {
        this.player = player;
        this.level = level;
        this.variables = variables;
        this.data = data;
        this.instance = instance;
    }

    /**
     * For conditions about a certain player, and the level they are in at the moment of the check. That's mostly a player of a server, because {@link #DEFAULT} already is about the own player on the client.
     */
    @NotNull
    public static ConditionContext of(@NotNull Player player) {
        return builder().player(player).build();
    }

    /**
     * Like {@link #DEFAULT}, but with variables, see {@link #getVariables()}.
     */
    @NotNull
    public static ConditionContext of(@NotNull LocalVariables variables) {
        return builder().variables(variables).build();
    }

    @NotNull
    public static Builder builder() {
        return new Builder();
    }

    /**
     * Creates a copy that can get changed.
     */
    @NotNull
    public Builder toBuilder() {
        Builder builder = new Builder();
        builder.player = this.player;
        builder.level = this.level;
        builder.variables = this.variables;
        builder.data.putAll(this.data);
        return builder;
    }

    /**
     * Gets called for every check of an instance.
     */
    @NotNull
    ConditionContext withInstance(@NotNull ConditionInstance instance) {
        return new ConditionContext(this.player, this.level, this.variables, this.data, instance);
    }

    // ---------------------------------------- Content ----------------------------------------

    /**
     * The player that conditions are about. Without an own one, that's the player in front of the screen on the client.
     *
     * @return NULL if there is none, for example outside of worlds.
     */
    @Nullable
    public Player getPlayer() {
        if (this.hasOwnSubject()) return this.player;
        return MainThread.isClient() ? ClientState.getPlayer() : null;
    }

    /**
     * The level that conditions are about. Without an own one, it's the one the player is in.
     *
     * @return NULL if there is none, for example outside of worlds.
     */
    @Nullable
    public Level getLevel() {
        if (this.hasOwnSubject()) return this.getOwnLevel();
        return MainThread.isClient() ? ClientState.getLevel() : null;
    }

    @Nullable
    private Level getOwnLevel() {
        return ((this.level == null) && (this.player != null)) ? this.player.level() : this.level;
    }

    /**
     * Variables that people can use as {@code $$name} in the parameters of the conditions, together with the ones of all mods.
     */
    @NotNull
    public LocalVariables getVariables() {
        return this.variables;
    }

    /**
     * Something that only some conditions need, for example the quest of a mod that checks the conditions. Both have to use the same key object.
     *
     * @return NULL if the context has no value for the key.
     */
    @Nullable
    @SuppressWarnings("unchecked")
    public <T> T get(@NotNull ContextKey<T> key) {
        return (T) this.data.get(key);
    }

    /**
     * The instance that gets checked right now, for conditions that have to remember something for every single instance of them, see {@link ConditionInstance#getIdentifier()}.
     *
     * @return NULL if code checks a {@link Condition} without an instance.
     */
    @Nullable
    public ConditionInstance getInstance() {
        return this.instance;
    }

    // ---------------------------------------- Side and Thread ----------------------------------------

    /**
     * If the context has an own player or level, instead of the ones of the client.
     */
    private boolean hasOwnSubject() {
        return (this.player != null) || (this.level != null);
    }

    /**
     * If this is about the client. That's not the case for players and levels of a server, also if it's the server of a singleplayer world, and for everything on dedicated servers.
     */
    public boolean isClientSide() {
        Level ownLevel = this.getOwnLevel();
        return (ownLevel != null) ? ownLevel.isClientSide() : MainThread.isClient();
    }

    /**
     * If the current thread is the one that the player and the level belong to, so it's safe to read them. For players and levels of a server, that's the thread of this server, and the {@linkplain MainThread main thread} for
     * everything else.
     */
    public boolean isOnOwnThread() {
        Level ownLevel = this.getOwnLevel();
        MinecraftServer server = (ownLevel != null) ? ownLevel.getServer() : null;
        return (server != null) ? server.isSameThread() : MainThread.isCurrent();
    }

    public static final class Builder {

        @Nullable
        private Player player;
        @Nullable
        private Level level;
        private LocalVariables variables = LocalVariables.EMPTY;
        private final Map<ContextKey<?>, Object> data = new IdentityHashMap<>();

        private Builder() {
        }

        /**
         * Sets the player that the conditions are about. Without a {@link #level(Level)}, they are also about the level of the player.
         */
        @NotNull
        public Builder player(@NotNull Player player) {
            this.player = Objects.requireNonNull(player);
            return this;
        }

        /**
         * Sets the level that the conditions are about. Only needed if there is no player, or if it's another level than the one the player is in. Without a player, all conditions about a player are never met.
         */
        @NotNull
        public Builder level(@NotNull Level level) {
            this.level = Objects.requireNonNull(level);
            return this;
        }

        /**
         * Sets the variables that people can use as {@code $$name}, see {@link ConditionContext#getVariables()}.
         */
        @NotNull
        public Builder variables(@NotNull LocalVariables variables) {
            this.variables = Objects.requireNonNull(variables);
            return this;
        }

        /**
         * Adds something for own conditions, see {@link ConditionContext#get(ContextKey)}.
         *
         * @param key Keep it in a constant, because every key object is its own key, also if the names are the same.
         */
        @NotNull
        public <T> Builder with(@NotNull ContextKey<T> key, @NotNull T value) {
            this.data.put(Objects.requireNonNull(key), Objects.requireNonNull(value));
            return this;
        }

        @NotNull
        public ConditionContext build() {
            return new ConditionContext(this.player, this.level, this.variables, this.data.isEmpty() ? Map.of() : new IdentityHashMap<>(this.data), null);
        }

    }

    /**
     * Its own class, so dedicated servers never load classes of the client.
     */
    private static final class ClientState {

        @Nullable
        private static Player getPlayer() {
            return Minecraft.getInstance().player;
        }

        @Nullable
        private static Level getLevel() {
            return Minecraft.getInstance().level;
        }

    }

}
