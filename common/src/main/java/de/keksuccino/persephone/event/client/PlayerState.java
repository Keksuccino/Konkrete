package de.keksuccino.persephone.event.client;

import de.keksuccino.persephone.event.EventType;
import de.keksuccino.persephone.level.LevelTopicClient;
import de.keksuccino.persephone.lifecycle.ClientHooks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Objects;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Sources for events about the player that the game doesn't tell about, like when they start to burn. They compare a value after every tick, and only run while someone listens to the event.
 *
 * <pre>{@code
 * EventType.<LocalPlayer>builder("mymod_started_sneaking", Availability.WORLD)
 *         .source(PlayerState.started(LocalPlayer::isShiftKeyDown, player -> player))
 *         .build();
 * }</pre>
 *
 * <p>What counts as a change is the same for all of them:</p>
 * <ul>
 *     <li>If the player already is in a world when the first listener gets added, the first value there is no change.</li>
 *     <li>After joining a world, the first value is a change without an old value.</li>
 *     <li>Leaving a world is no change. Everything starts from the beginning in the next one.</li>
 * </ul>
 */
public final class PlayerState {

    private PlayerState() {
    }

    /**
     * For events that happen when a value changes.
     *
     * @param value Has to be fast and has to return an immutable object with {@code equals}. NULL if nobody knows the value right now, which is no change.
     * @param data Creates the data of the event from the change, or returns NULL if this change is no event.
     */
    @NotNull
    public static <T, V> EventType.Source<T> changed(@NotNull Function<LocalPlayer, V> value, @NotNull ChangeHandler<T, V> data) {
        Objects.requireNonNull(value);
        return changedFrom((player, previous) -> value.apply(player), data);
    }

    /**
     * Like {@link #changed}, but for values that depend on the last one. That one is NULL if there is none in this world yet.
     */
    @NotNull
    static <T, V> EventType.Source<T> changedFrom(@NotNull BiFunction<LocalPlayer, V, V> value, @NotNull ChangeHandler<T, V> data) {
        Objects.requireNonNull(data);
        return event -> {
            ChangeDetector<V> detector = new ChangeDetector<>();
            return ClientHooks.TICK_END.register(() -> {
                LocalPlayer player = Minecraft.getInstance().player;
                Object session = LevelTopicClient.getSession();
                ChangeDetector.Change<V> change = detector.update(session, (player != null) ? value.apply(player, detector.getValue(session)) : null);
                if ((change == null) || (player == null)) return;
                T created = data.createData(player, change.previous(), change.current());
                if (created != null) event.fire(created);
            })::remove;
        };
    }

    /**
     * For events that happen when something starts to be true. That's also the case if it's already true when the player joins a world.
     */
    @NotNull
    public static <T> EventType.Source<T> started(@NotNull Predicate<LocalPlayer> state, @NotNull Function<LocalPlayer, T> data) {
        return changed(state::test, (player, previous, current) -> current ? data.apply(player) : null);
    }

    /**
     * For events that happen when something isn't true anymore. Leaving the world is no reason for that.
     */
    @NotNull
    public static <T> EventType.Source<T> stopped(@NotNull Predicate<LocalPlayer> state, @NotNull Function<LocalPlayer, T> data) {
        return changed(state::test, (player, previous, current) -> ((previous != null) && !current) ? data.apply(player) : null);
    }

    @FunctionalInterface
    public interface ChangeHandler<T, V> {

        /**
         * @param previous NULL if it's the first value after joining a world.
         */
        @Nullable
        T createData(@NotNull LocalPlayer player, @Nullable V previous, @NotNull V current);

    }

}
