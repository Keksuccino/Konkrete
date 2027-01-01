package de.keksuccino.persephone.event.client;

import de.keksuccino.persephone.event.EventType;
import de.keksuccino.persephone.level.LevelTopicClient;
import de.keksuccino.persephone.threading.ClientExecutor;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;

/**
 * For events that happen in the middle of Minecraft's own code, which still needs the player and the world after that. A listener can leave the world, and the game would crash then, so this lets the listeners run after the tick.
 */
@ApiStatus.Internal
public final class EndOfTick {

    private EndOfTick() {
    }

    /**
     * Fires the event at the end of the current tick, or of the next one if no tick runs right now. If the player leaves the world before that, the event doesn't happen. Only call this in the main thread.
     *
     * @param data Has to be from right now, see {@link EventType#fire}.
     */
    public static <T> void fire(@NotNull EventType<T> event, @NotNull T data) {
        if (!event.hasListeners()) return;
        Object session = LevelTopicClient.getSession();
        ClientExecutor.TICK_END.execute(() -> {
            // The listener of another event could have left the world
            if ((session != null) && (session == LevelTopicClient.getSession())) event.fire(data);
        });
    }

}
