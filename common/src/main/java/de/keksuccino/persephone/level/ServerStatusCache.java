package de.keksuccino.persephone.level;

import de.keksuccino.persephone.threading.RefreshingCache;
import net.minecraft.client.Minecraft;
import net.minecraft.server.network.EventLoopGroupHolder;
import org.jetbrains.annotations.NotNull;
import java.time.Duration;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;

/**
 * Pings servers in the background, to show if they are online, how many players they have and so on. Only works on the client, but in every thread.
 *
 * <pre>{@code
 * ServerInfo info = ServerStatusCache.get("mc.example.com");
 * if (info.isOnline()) drawText(info.motd());
 * }</pre>
 */
public final class ServerStatusCache {

    private static final Duration REFRESH_INTERVAL = Duration.ofSeconds(30L);
    private static final RefreshingCache<String, ServerInfo> CACHE = RefreshingCache.<String, ServerInfo>builder("Persephone-ServerPing", (address, previous) -> ServerPinger.ping(address, EventLoopGroupHolder.remote(Minecraft.getInstance().options.useNativeTransport()))).refreshAfter(REFRESH_INTERVAL).retryAfter(REFRESH_INTERVAL).maxEntries(64).maxParallelLoads(4).build();

    private ServerStatusCache() {
    }

    /**
     * Never blocks, so it can get called in every frame. Servers get pinged again every 30 seconds, but only while something asks for them. The old info stays available until the new one is there.
     *
     * @param address The address like players enter it in the server list, with or without port.
     */
    @NotNull
    public static ServerInfo get(@NotNull String address) {
        return Objects.requireNonNullElse(CACHE.get(address.strip()), ServerInfo.PINGING);
    }

    /**
     * Pings the server right away, no matter when it got pinged the last time. {@link #get(String)} also returns the new info after that.
     *
     * @return Completes in a background thread. Also completes normally if the server is offline.
     */
    @NotNull
    public static CompletableFuture<ServerInfo> refresh(@NotNull String address) {
        return CACHE.refresh(address.strip());
    }

}
