package de.keksuccino.persephone.parameter.lookup;

import de.keksuccino.persephone.level.SessionValue;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.NotNull;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

/**
 * Remembers the structures of the server the player is on, because lookups can't wait until the server tells them.
 */
final class ServerStructures {

    private final Supplier<CompletableFuture<List<Identifier>>> fetcher;
    /** Belongs to the session that asked, so a late answer of the last server can never end up in the next session. */
    private final SessionValue<CompletableFuture<List<Identifier>>> request;

    /**
     * @param session See {@link de.keksuccino.persephone.level.LevelTopicClient#getSession()}.
     * @param fetcher Asks the server for all structures.
     */
    ServerStructures(@NotNull Supplier<Object> session, @NotNull Supplier<CompletableFuture<List<Identifier>>> fetcher) {
        this.fetcher = fetcher;
        this.request = new SessionValue<>(session);
    }

    /**
     * The first call in every session asks the server. If that fails, the next call tries it again, because the connection isn't ready for it right after joining.
     *
     * @return Empty until the server answered. Never waits for it, because the answer arrives in the main thread, so the game would freeze forever.
     */
    @NotNull
    List<Identifier> get() {
        CompletableFuture<List<Identifier>> current = this.request.get();
        if ((current == null) || current.isCompletedExceptionally()) {
            current = this.fetcher.get();
            this.request.set(current);
        }
        return current.exceptionally(ex -> List.of()).getNow(List.of());
    }

}
