package de.keksuccino.persephone.event.client;

import de.keksuccino.persephone.event.EventType;
import de.keksuccino.persephone.level.LevelHook;
import de.keksuccino.persephone.level.LevelTopicClient;
import de.keksuccino.persephone.lifecycle.ClientHook;
import de.keksuccino.persephone.lifecycle.ClientHooks;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * For events about things that only the server knows, like structures. The server first answers with everything that is already the case. If that's only because something started to listen in the middle of the game, it's no event. After joining
 * a world, it is one. These are the same rules as the ones of {@link ChangeDetector}.
 *
 * <p>Only gets used in the main thread after creating it.</p>
 */
final class FirstAnswerFilter {

    private final BooleanSupplier known;
    private boolean started = false;
    private boolean open = false;
    /** The world that the player was in at the start. Only as long as the filter waits for the answer, so an old connection doesn't stay in memory. */
    @Nullable
    private Object firstSession;

    /**
     * @param known If the server already answered in the current world.
     */
    FirstAnswerFilter(@NotNull BooleanSupplier known) {
        this.known = known;
    }

    /**
     * Creates the source of an event that comes from a hook. The hook only has a listener while the event has some, so the server doesn't have to do anything for events that nobody uses.
     *
     * @param hook Only gets called when the source starts.
     * @param known See {@link #FirstAnswerFilter(BooleanSupplier)}.
     * @param data Creates the data of the event, or returns NULL if this is something else.
     */
    @NotNull
    static <T, H> EventType.Source<T> createSource(@NotNull Supplier<LevelHook<H>> hook, @NotNull BooleanSupplier known, @NotNull Function<H, T> data) {
        return event -> {
            FirstAnswerFilter filter = new FirstAnswerFilter(known);
            ClientHook.Listener tickListener = ClientHooks.TICK_END.register(() -> filter.tick(LevelTopicClient.getSession()));
            LevelHook.Listener<H> hookListener = hook.get().register(value -> {
                T created = filter.isOpen() ? data.apply(value) : null;
                if (created != null) event.fire(created);
            });
            return () -> {
                hookListener.remove();
                tickListener.remove();
            };
        };
    }

    /**
     * Has to get called after every tick, also while the player is in no world.
     *
     * @param session See {@link LevelTopicClient#getSession()}.
     */
    void tick(@Nullable Object session) {
        if (this.open) return;
        if (!this.started) {
            this.started = true;
            this.firstSession = session;
        }
        // Everything that the server tells in a world that the player joined later is new
        if ((session != null) && (session == this.firstSession) && !this.known.getAsBoolean()) return;
        this.open = true;
        this.firstSession = null;
    }

    /**
     * @return If everything that the server tells from now on is new.
     */
    boolean isOpen() {
        return this.open;
    }

}
