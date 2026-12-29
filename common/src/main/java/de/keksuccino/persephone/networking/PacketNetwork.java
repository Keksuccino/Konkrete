package de.keksuccino.persephone.networking;

import com.google.common.collect.MapMaker;
import de.keksuccino.persephone.networking.wire.ByteBudget;
import de.keksuccino.persephone.threading.ClientExecutor;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.LongSupplier;

/**
 * Connects the {@link PacketChannel}s with the events of the loaders. Only the loader modules may call the public methods, always in the main thread, except for the methods that end a connection.
 *
 * <p>Connections are known by the identity of their packet listener, because it stays the same when a player respawns, but changes when a player joins again or when the server sends the player back to
 * the configuration phase.</p>
 */
@ApiStatus.Internal
public final class PacketNetwork {

    public static final PacketNetwork INSTANCE = new PacketNetwork(System::nanoTime, ClientExecutor.INSTANCE);

    private static final long MAX_INCOMPLETE_BYTES = 64L * 1024L * 1024L;
    private static final long CLEANUP_INTERVAL_NANOS = TimeUnit.SECONDS.toNanos(5L);

    private final LongSupplier clock;
    private final Executor clientExecutor;
    private final ByteBudget budget = new ByteBudget(MAX_INCOMPLETE_BYTES, null);
    private final List<PacketChannel> channels = new ArrayList<>();
    /** Weak keys make the map compare its keys by identity. */
    private final Map<Object, PacketConnection> players = new MapMaker().weakKeys().makeMap();
    /** Contains NULL while the client isn't connected to a server. */
    private final AtomicReference<ClientSide> clientSide = new AtomicReference<>();
    private volatile boolean frozen;
    private long nextCleanupNanos;

    /**
     * @param clock The current time in nanoseconds.
     * @param clientExecutor Runs tasks in the main thread of the client.
     */
    PacketNetwork(@NotNull LongSupplier clock, @NotNull Executor clientExecutor) {
        this.clock = clock;
        this.clientExecutor = clientExecutor;
        this.nextCleanupNanos = clock.getAsLong() + CLEANUP_INTERVAL_NANOS;
    }

    synchronized void addChannel(@NotNull PacketChannel channel) {
        this.checkNotFrozen("the packet channel of the mod '" + channel.getModId() + "'");
        for (PacketChannel other : this.channels) {
            // The loaders only know one codec and handler for each payload ID, which come from the ID of the mod
            if (channel.getModId().equals(other.getModId())) throw new IllegalArgumentException("The mod '" + channel.getModId() + "' already has a packet channel. Create only one and share it.");
        }
        this.channels.add(channel);
    }

    void checkNotFrozen(@NotNull String what) {
        if (this.frozen) throw new IllegalStateException("It's too late to register " + what + ". This has to happen while the game loads, on clients and on dedicated servers: in onInitialize() on Fabric, or in the constructor of the @Mod class on NeoForge.");
    }

    /**
     * Has to get called when all mods had the chance to register their channels, but before the first connection. Nothing can get registered anymore after that, because the loaders and the other side
     * would never know about it.
     *
     * @return All channels, whose payloads now have to get registered. Empty if this isn't the first call.
     */
    @NotNull
    public synchronized List<PacketChannel> freeze() {
        if (this.frozen) return List.of();
        this.frozen = true;
        return List.copyOf(this.channels);
    }

    /**
     * Call this when the client joined a server or a singleplayer world.
     */
    public void onServerJoined(@NotNull Object listener, @NotNull PacketTransport transport) {
        PacketConnection connection = this.createConnection(null, transport, "the server");
        ClientSide old = this.clientSide.getAndSet(new ClientSide(listener, connection));
        if (old != null) this.close(old);
        connection.sendHandshakes();
    }

    /**
     * Call this when the client isn't in a world anymore.
     */
    public void onServerLeft() {
        ClientSide old = this.clientSide.getAndSet(null);
        if (old != null) this.close(old);
    }

    /**
     * Like {@link #onServerLeft()}, but does nothing if the client already joined another server.
     */
    public void onServerLeft(@NotNull Object listener) {
        ClientSide current = this.clientSide.get();
        if ((current != null) && (current.listener == listener) && this.clientSide.compareAndSet(current, null)) this.close(current);
    }

    private void close(@NotNull ClientSide old) {
        List<PendingRequests.Pending<?>> requests = old.connection.close();
        if (!requests.isEmpty()) this.clientExecutor.execute(() -> requests.forEach(request -> request.fail(PacketRequestException.Reason.DISCONNECTED)));
    }

    /**
     * Call this in every tick of the client.
     */
    public void tickClient() {
        ClientSide current = this.clientSide.get();
        if (current != null) current.connection.failExpiredRequests(this.clock.getAsLong());
    }

    /**
     * Call this when a player joined and can get packets.
     */
    public void onPlayerJoined(@NotNull ServerPlayer player, @NotNull PacketTransport transport) {
        this.addPlayer(player.connection, player.level().getServer(), transport, player.getScoreboardName());
    }

    void addPlayer(@NotNull Object listener, @NotNull Object server, @NotNull PacketTransport transport, @NotNull String playerName) {
        PacketConnection connection = this.createConnection(server, transport, playerName);
        PacketConnection old = this.players.put(listener, connection);
        if (old != null) old.close();
        connection.sendHandshakes();
    }

    /**
     * Call this when a player left the world. Does nothing if that already happened.
     */
    public void onPlayerLeft(@NotNull ServerPlayer player) {
        if (player.connection != null) this.removePlayer(player.connection);
    }

    void removePlayer(@NotNull Object listener) {
        PacketConnection connection = this.players.remove(listener);
        if (connection != null) connection.close();
    }

    /**
     * Removes all players that are left, in case the loader didn't tell that they are gone.
     */
    public void onServerStopped(@NotNull MinecraftServer server) {
        this.removePlayersOf(server);
    }

    void removePlayersOf(@NotNull Object server) {
        this.players.values().removeIf(connection -> {
            if (!connection.isFrom(server)) return false;
            connection.close();
            return true;
        });
    }

    @NotNull
    private PacketConnection createConnection(@Nullable Object server, @NotNull PacketTransport transport, @NotNull String remoteName) {
        List<PacketChannel> current;
        synchronized (this) {
            current = List.copyOf(this.channels);
        }
        return new PacketConnection(server, transport, remoteName, current, this.budget, this.clock);
    }

    public void receiveOnServer(@NotNull PacketChannel channel, @NotNull CustomPacketPayload payload, @NotNull ServerPlayer player) {
        this.removeStaleMessages();
        ChannelSession session = this.getPlayerSession(channel, player);
        if (session != null) channel.getServerReceiver().receive(payload, player, session);
    }

    /**
     * @param listener The one that received the payload. Payloads of old connections get ignored.
     */
    public void receiveOnClient(@NotNull PacketChannel channel, @NotNull CustomPacketPayload payload, @NotNull Object listener, @NotNull Connection connection) {
        this.removeStaleMessages();
        ClientSide current = this.clientSide.get();
        if ((current == null) || (current.listener != listener)) return;
        ChannelSession session = current.connection.getSession(channel);
        if (session != null) channel.getClientReceiver().receive(payload, connection, session);
    }

    /**
     * Incomplete messages of players that don't send anything anymore would take away the memory that all connections share.
     */
    private void removeStaleMessages() {
        long now = this.clock.getAsLong();
        synchronized (this) {
            if ((now - this.nextCleanupNanos) < 0L) return;
            this.nextCleanupNanos = now + CLEANUP_INTERVAL_NANOS;
        }
        this.players.values().forEach(PacketConnection::removeStaleMessages);
        ClientSide current = this.clientSide.get();
        if (current != null) current.connection.removeStaleMessages();
    }

    /**
     * @return NULL if the client isn't connected to a server.
     */
    @Nullable
    ChannelSession getServerSession(@NotNull PacketChannel channel) {
        ClientSide current = this.clientSide.get();
        return (current != null) ? current.connection.getSession(channel) : null;
    }

    /**
     * @return NULL if the player isn't connected.
     */
    @Nullable
    ChannelSession getPlayerSession(@NotNull PacketChannel channel, @NotNull ServerPlayer player) {
        // Fake players of other mods don't always have a connection
        return (player.connection != null) ? this.getPlayerSession(channel, (Object) player.connection) : null;
    }

    @Nullable
    ChannelSession getPlayerSession(@NotNull PacketChannel channel, @NotNull Object listener) {
        PacketConnection connection = this.players.get(listener);
        return (connection != null) ? connection.getSession(channel) : null;
    }

    private record ClientSide(@NotNull Object listener, @NotNull PacketConnection connection) {
    }

}
