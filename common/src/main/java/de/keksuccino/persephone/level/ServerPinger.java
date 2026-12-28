package de.keksuccino.persephone.level;

import net.minecraft.ChatFormatting;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.ServerStatusPinger;
import net.minecraft.network.chat.Component;
import net.minecraft.server.network.EventLoopGroupHolder;
import org.jetbrains.annotations.NotNull;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Pings a server with the code of Minecraft's server list, but waits for the result.
 */
final class ServerPinger {

    private static final long TIMEOUT_NANOS = TimeUnit.SECONDS.toNanos(20L);
    /**
     * How long to wait for the rest after there is a status or an error. Some servers send their status, but never answer the ping. After an error, Minecraft tries the ping for very old servers,
     * but never tells if that fails too.
     */
    private static final long LAST_ANSWER_TIMEOUT_NANOS = TimeUnit.SECONDS.toNanos(3L);
    private static final long TICK_MILLIS = 50L;

    private ServerPinger() {
    }

    /**
     * Takes up to a minute if the server is very slow or doesn't exist, so never call this in the main thread.
     */
    @NotNull
    static ServerInfo ping(@NotNull String address, @NotNull EventLoopGroupHolder network) throws InterruptedException {
        ServerData data = new ServerData(address, address, ServerData.Type.OTHER);
        data.ping = -1L;
        // Every ping needs its own one, because it only gets ticked while something waits for it
        ServerStatusPinger pinger = new ServerStatusPinger();
        CountDownLatch answered = new CountDownLatch(1);
        try {
            pinger.pingServer(data, () -> {}, answered::countDown, network);
            // Connections can only fail while the pinger ticks, so this means that there is no connection at all, because the address is unknown
            if (hasFailed(data)) return offline();
            waitForAnswer(pinger, data, answered);
        } catch (InterruptedException ex) {
            throw ex;
        } catch (Exception ex) {
            // Servers that are offline are nothing special. Can also be a checked exception, because Netty throws them without declaring them.
            return offline();
        } finally {
            pinger.removeAll();
        }
        return toInfo(data);
    }

    private static void waitForAnswer(@NotNull ServerStatusPinger pinger, @NotNull ServerData data, @NotNull CountDownLatch answered) throws InterruptedException {
        long startNanos = System.nanoTime();
        long timeoutNanos = TIMEOUT_NANOS;
        while (!answered.await(TICK_MILLIS, TimeUnit.MILLISECONDS)) {
            if ((System.nanoTime() - startNanos) >= timeoutNanos) return;
            // Minecraft only notices closed connections in its ticks
            pinger.tick();
            // The ping for very old servers sets the state first and the players last, so without checking both, the rest could still be missing
            if ((data.state() == ServerData.State.INCOMPATIBLE) && (data.players != null)) return;
            if ((data.status != null) && (timeoutNanos != LAST_ANSWER_TIMEOUT_NANOS)) {
                startNanos = System.nanoTime();
                timeoutNanos = LAST_ANSWER_TIMEOUT_NANOS;
            }
        }
    }

    /**
     * The pinger only sets an empty status if the ping failed.
     */
    private static boolean hasFailed(@NotNull ServerData data) {
        return (data.status != null) && data.status.getString().isEmpty();
    }

    @NotNull
    private static ServerInfo toInfo(@NotNull ServerData data) {
        if ((data.status == null) || (data.motd == null) || hasFailed(data)) return offline();
        int onlinePlayers = (data.players != null) ? data.players.online() : -1;
        int maxPlayers = (data.players != null) ? data.players.max() : -1;
        // Very old servers don't tell their protocol, so the value still is the one of this Minecraft version then
        int protocol = (data.state() == ServerData.State.INCOMPATIBLE) ? 0 : data.protocol;
        return new ServerInfo(ServerInfo.State.ONLINE, data.motd, data.version, protocol, data.status, onlinePlayers, maxPlayers, List.copyOf(data.playerList), data.ping, data.getIconBytes());
    }

    @NotNull
    private static ServerInfo offline() {
        return ServerInfo.withoutStatus(ServerInfo.State.OFFLINE, Component.translatable("multiplayer.status.cannot_connect").withStyle(ChatFormatting.DARK_RED));
    }

}
