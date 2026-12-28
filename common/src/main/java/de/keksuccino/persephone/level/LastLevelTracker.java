package de.keksuccino.persephone.level;

import de.keksuccino.persephone.file.PersephoneDirectories;
import de.keksuccino.persephone.threading.BackgroundTask;
import de.keksuccino.persephone.threading.SerialExecutor;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Remembers which local world or server the player joined last, also after the game got restarted. Only works on the client, but in every thread.
 *
 * <p>The game only starts to write this into a file after something asked for it for the first time. So the first time a mod asks, it only knows levels that got joined since the game started.</p>
 */
public final class LastLevelTracker {

    private static final LastLevelStore STORE = new LastLevelStore(PersephoneDirectories.getDataDirectory().resolve("last_level.json"), new SerialExecutor(task -> BackgroundTask.start("Persephone-LastLevel", () -> {
        task.run();
        return null;
    })));

    private LastLevelTracker() {
    }

    /**
     * The level counts as joined as soon as the player starts to join it, no matter if that works.
     *
     * @return NULL if no level is known yet.
     */
    @Nullable
    public static LastLevel get() {
        return STORE.get();
    }

    /**
     * Normally, this happens on its own. Only needed to take over the last level from somewhere else.
     */
    public static void set(@NotNull LastLevel level) {
        STORE.set(level);
    }

    /**
     * Gets called by the game, never call this yourself.
     */
    @ApiStatus.Internal
    public static void onJoining(@NotNull LastLevel level) {
        STORE.onJoining(level);
    }

}
