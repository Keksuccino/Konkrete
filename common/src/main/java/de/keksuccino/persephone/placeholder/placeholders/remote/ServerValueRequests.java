package de.keksuccino.persephone.placeholder.placeholders.remote;

import de.keksuccino.persephone.networking.PersephonePackets;
import de.keksuccino.persephone.networking.RequestHandler;
import de.keksuccino.persephone.networking.RequestType;
import de.keksuccino.persephone.placeholder.placeholders.nbt.NbtQuery;
import de.keksuccino.persephone.placeholder.placeholders.nbt.ServerNbtReader;
import org.jetbrains.annotations.NotNull;

import java.time.Duration;
import java.util.concurrent.CompletableFuture;

/**
 * The requests that placeholders send to servers with Persephone. Dedicated servers load this class too.
 */
public final class ServerValueRequests {

    /** Longer than the client waits before it asks again, so very slow connections still get their answers. */
    private static final Duration TIMEOUT = Duration.ofSeconds(10L);
    /** Every placeholder asks up to 10 times per second. If there are too many of them, the ones without an answer ask less often, so they only update slower. */
    private static final int MAX_PER_SECOND = 500;

    public static final ServerValueSource<GameruleQuery> GAMERULES = register("placeholder_gamerule", GameruleQuery.class, (query, player) -> ServerGameruleReader.read(player, query));
    public static final ServerValueSource<NbtQuery> NBT = register("placeholder_nbt", NbtQuery.class, (query, player) -> ServerNbtReader.read(player, query));

    private ServerValueRequests() {
    }

    /**
     * Has to get called while the game loads. The work already happens when Java loads this class, so this only makes sure that it does.
     */
    public static void registerAll() {
    }

    @NotNull
    private static <Q> ServerValueSource<Q> register(@NotNull String name, @NotNull Class<Q> queryClass, @NotNull RequestHandler<Q, ServerValue> handler) {
        return new PersephoneSource<>(PersephonePackets.CHANNEL.request(name, queryClass, ServerValue.class).timeout(TIMEOUT).maxPerSecond(MAX_PER_SECOND).register(handler));
    }

    private record PersephoneSource<Q>(@NotNull RequestType<Q, ServerValue> type) implements ServerValueSource<Q> {

        @Override
        public boolean isAvailable() {
            return PersephonePackets.CHANNEL.isServerReady();
        }

        @Override
        @NotNull
        public CompletableFuture<String> request(@NotNull Q query) {
            return this.type.send(query).thenApply(ServerValue::text);
        }

    }

}
