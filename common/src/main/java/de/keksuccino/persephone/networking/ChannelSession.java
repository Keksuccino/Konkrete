package de.keksuccino.persephone.networking;

import de.keksuccino.persephone.networking.wire.ByteBudget;
import de.keksuccino.persephone.networking.wire.ChunkAssembler;
import de.keksuccino.persephone.networking.wire.ChunkPayload;
import de.keksuccino.persephone.networking.wire.WireLimits;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.LongSupplier;

/**
 * Everything a channel knows about one connection. Every join creates a new one, so nothing from an old connection can ever count for a new one.
 *
 * <p>Sending and closing works in every thread, receiving only in the main thread.</p>
 */
final class ChannelSession {

    private static final Logger LOGGER = LogManager.getLogger();

    /** The other side normally sends exactly one handshake. This many are allowed in a row as long as none of them was valid, after that one every {@link #SECONDS_PER_HANDSHAKE}. */
    private static final int MAX_HANDSHAKES = 4;
    private static final double SECONDS_PER_HANDSHAKE = 2.5D;
    private static final double MAX_BYTES_FROM_CLIENTS_PER_SECOND = 16.0D * 1024.0D * 1024.0D;
    private static final double MAX_BYTE_BURST_FROM_CLIENTS = 128.0D * 1024.0D * 1024.0D;
    /** Makes tiny packets count more than their size, because handling a packet is always some work. */
    private static final int BYTES_PER_PACKET = 512;
    private static final int MAX_LOG_BURST = 5;
    private static final double SECONDS_PER_LOG = 60.0D;

    private final PacketChannel channel;
    private final PacketTransport transport;
    private final String remoteName;
    private final boolean onServer;
    private final LongSupplier clock;
    private final ChunkAssembler assembler;
    private final PendingRequests requests = new PendingRequests();
    private final RateLimit handshakeLimit;
    private final RateLimit logLimit;
    private final RateLimit byteLimit;
    private final Map<String, RateLimit> packetLimits = new HashMap<>();
    /** NULL until the other side told that it has the mod. */
    @Nullable
    private volatile Handshake handshake;
    private volatile boolean closed;
    private volatile boolean handshakeSent;

    /**
     * @param remoteName Who is on the other side, for the log.
     * @param onServer If this side of the connection is the server.
     */
    ChannelSession(@NotNull PacketChannel channel, @NotNull PacketTransport transport, @NotNull String remoteName, boolean onServer, @NotNull ByteBudget budget, @NotNull LongSupplier clock) {
        this.channel = channel;
        this.transport = transport;
        this.remoteName = remoteName;
        this.onServer = onServer;
        this.clock = clock;
        this.assembler = new ChunkAssembler(this::allowsMessage, budget, clock);
        long now = clock.getAsLong();
        this.handshakeLimit = new RateLimit(MAX_HANDSHAKES, 1.0D / SECONDS_PER_HANDSHAKE, now);
        this.logLimit = new RateLimit(MAX_LOG_BURST, 1.0D / SECONDS_PER_LOG, now);
        this.byteLimit = new RateLimit(MAX_BYTE_BURST_FROM_CLIENTS, MAX_BYTES_FROM_CLIENTS_PER_SECOND, now);
    }

    long now() {
        return this.clock.getAsLong();
    }

    @NotNull
    String getRemoteName() {
        return this.remoteName;
    }

    /**
     * Tells the other side that this side has the mod. Only does something until it worked once.
     *
     * <p>Normally that's right after joining. If the other side tells the loader too late that it knows the payloads, it doesn't work yet, so it gets tried again before everything else gets sent.</p>
     */
    void sendHandshake() {
        if (this.handshakeSent) return;
        synchronized (this) {
            if (!this.handshakeSent) this.handshakeSent = this.transmit(this.onServer ? this.channel.getHandshakeToClient() : this.channel.getHandshakeToServer()).isSent();
        }
    }

    /**
     * Has to get called before reading a handshake, so invalid ones can't cause much work.
     */
    boolean allowsHandshake() {
        return (this.handshake == null) && this.handshakeLimit.tryTake(1.0D, this.now());
    }

    /**
     * @return False if the connection is already closed, or if there already was a handshake.
     */
    synchronized boolean accept(@NotNull Handshake handshake) {
        if (this.closed || (this.handshake != null)) return false;
        this.handshake = handshake;
        return true;
    }

    /**
     * @return If the other side has the mod, so it can get packets.
     */
    boolean isReady() {
        return this.handshake != null;
    }

    @Nullable
    PacketPeer getPeer() {
        Handshake current = this.handshake;
        return ((current != null) && !this.closed) ? current.peer() : null;
    }

    /**
     * @return The complete message if this was its last missing part, otherwise NULL.
     */
    @Nullable
    String assemble(@NotNull ChunkPayload chunk) {
        return this.supportsChunks() ? this.assembler.accept(chunk) : null;
    }

    void removeStaleMessages() {
        this.assembler.removeStaleMessages();
    }

    private boolean supportsChunks() {
        Handshake current = this.handshake;
        return (current != null) && current.supportsChunks();
    }

    /**
     * Protects the server from clients that send too much, and has to get called before doing any work for a message. Clients always accept everything, because the server they are connected to can slow
     * them down in many other ways anyway.
     */
    boolean allowsMessage(int bytes) {
        if (!this.onServer) return true;
        if (bytes > this.channel.getMaxBytesFromClients()) return false;
        if (this.byteLimit.tryTake((double) bytes + BYTES_PER_PACKET, this.now())) return true;
        if (this.allowsLog()) LOGGER.warn("[PERSEPHONE] Ignoring packets of the mod '{}' from {}, because there are too many!", this.channel.getModId(), this.remoteName);
        return false;
    }

    boolean allowsPacket(@NotNull MessageRegistry.Incoming<?> type) {
        if (type.maxPerSecond() <= 0) return true;
        long now = this.now();
        return this.packetLimits.computeIfAbsent(type.name(), name -> new RateLimit(type.maxPerSecond(), type.maxPerSecond(), now)).tryTake(1.0D, now);
    }

    /**
     * Has to get called before logging anything that the other side can cause, so nobody can fill the disk with log files.
     */
    boolean allowsLog() {
        return this.logLimit.tryTake(1.0D, this.now());
    }

    @NotNull
    PacketSendResult send(@NotNull List<CustomPacketPayload> payloads) {
        this.sendHandshake();
        return this.transmit(payloads);
    }

    @NotNull
    private PacketSendResult transmit(@NotNull List<CustomPacketPayload> payloads) {
        if (this.closed) return PacketSendResult.NOT_CONNECTED;
        try {
            if ((payloads.size() > 1) && !this.supportsChunks()) {
                LOGGER.warn("[PERSEPHONE] A packet of the mod '{}' is too large to get sent, because the other side has an old version of the mod that only supports packets up to {} bytes!", this.channel.getModId(), WireLimits.MAX_SINGLE_MESSAGE_BYTES);
                return PacketSendResult.TOO_LARGE;
            }
            for (CustomPacketPayload payload : payloads) {
                if (!this.transport.canSend(payload.type())) return PacketSendResult.NOT_INSTALLED;
                this.transport.send(payload);
            }
            return PacketSendResult.SENT;
        } catch (RuntimeException ex) {
            LOGGER.error("[PERSEPHONE] Failed to send a packet of the mod '{}'!", this.channel.getModId(), ex);
            return PacketSendResult.FAILED;
        }
    }

    @NotNull
    PendingRequests getRequests() {
        return this.requests;
    }

    /**
     * @return The requests that will never get an answer anymore.
     */
    @NotNull
    synchronized List<PendingRequests.Pending<?>> close() {
        this.closed = true;
        this.assembler.close();
        return this.requests.removeAll();
    }

}
