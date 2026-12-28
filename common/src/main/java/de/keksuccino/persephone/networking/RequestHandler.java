package de.keksuccino.persephone.networking;

import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Answers requests of clients. Runs in the main thread of the server, also in singleplayer.
 */
@FunctionalInterface
public interface RequestHandler<Q, A> {

    /**
     * @param request Comes from the client, so never trust it: every field can be NULL or have a value that makes no sense, and modified clients can send it at any time.
     * Check if the player is allowed to know the answer.
     * @param player The player that sent the request.
     * @return The answer, or NULL if there is none. The request of the client then fails right away.
     * @throws Exception Gets logged, and the request of the client fails right away. The player stays connected.
     */
    @Nullable
    A answer(@NotNull Q request, @NotNull ServerPlayer player) throws Exception;

}
