package de.keksuccino.persephone.networking;

import de.keksuccino.persephone.networking.wire.ByteBudget;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.LongSupplier;

/**
 * One side of a connection between a client and a server, from joining until leaving.
 */
final class PacketConnection {

    private static final long MAX_INCOMPLETE_BYTES = 16L * 1024L * 1024L;

    @Nullable
    private final Object server;
    /** Never changes after creating it, so it's safe in all threads. */
    private final Map<PacketChannel, ChannelSession> sessions = new IdentityHashMap<>();

    /**
     * @param server The server if this is its side of the connection, or NULL if this is the side of the client.
     * @param remoteName Who is on the other side, for the log.
     */
    PacketConnection(@Nullable Object server, @NotNull PacketTransport transport, @NotNull String remoteName, @NotNull List<PacketChannel> channels, @NotNull ByteBudget budget, @NotNull LongSupplier clock) {
        this.server = server;
        // All channels share the memory, so installing more mods doesn't allow clients to use more of it
        ByteBudget connectionBudget = new ByteBudget(MAX_INCOMPLETE_BYTES, budget);
        for (PacketChannel channel : channels) {
            this.sessions.put(channel, new ChannelSession(channel, transport, remoteName, server != null, connectionBudget, clock));
        }
    }

    void sendHandshakes() {
        this.sessions.values().forEach(ChannelSession::sendHandshake);
    }

    @Nullable
    ChannelSession getSession(@NotNull PacketChannel channel) {
        return this.sessions.get(channel);
    }

    boolean isFrom(@NotNull Object server) {
        return this.server == server;
    }

    void removeStaleMessages() {
        this.sessions.values().forEach(ChannelSession::removeStaleMessages);
    }

    void failExpiredRequests(long nowNanos) {
        for (ChannelSession session : this.sessions.values()) {
            for (PendingRequests.Pending<?> request : session.getRequests().removeExpired(nowNanos)) {
                request.fail(PacketRequestException.Reason.TIMEOUT);
            }
        }
    }

    /**
     * @return The requests that will never get an answer anymore.
     */
    @NotNull
    List<PendingRequests.Pending<?>> close() {
        List<PendingRequests.Pending<?>> requests = new ArrayList<>();
        this.sessions.values().forEach(session -> requests.addAll(session.close()));
        return requests;
    }

}
