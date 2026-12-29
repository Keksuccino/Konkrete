package de.keksuccino.persephone.networking;

import de.keksuccino.persephone.networking.wire.PayloadFormat;
import de.keksuccino.persephone.networking.wire.WireLimits;
import de.keksuccino.persephone.networking.wire.WireTestSupport;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import org.jetbrains.annotations.NotNull;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/**
 * A client and a server that send real bytes to each other. Everything waits until {@link #deliver()}, like in a real network. Handlers get NULL as player and connection, because both can't exist without a
 * running game.
 */
final class TestConnection {

    final AtomicLong clock = new AtomicLong();
    final PacketNetwork clientNetwork = new PacketNetwork(this.clock::get, Runnable::run);
    final PacketNetwork serverNetwork;
    final PacketChannel client;
    final PacketChannel server;
    final Object minecraftServer = new Object();
    final Side toServer = new Side(true);
    final Side toClient = new Side(false);
    Object clientListener = new Object();
    Object serverListener = new Object();

    TestConnection(@NotNull PacketChannel.Builder client, @NotNull PacketChannel.Builder server) {
        this.serverNetwork = new PacketNetwork(this.clock::get, Runnable::run);
        this.client = client.build(this.clientNetwork);
        this.server = server.build(this.serverNetwork);
    }

    /**
     * Like in singleplayer and for the host of a LAN world, where both sides run in the same process and share everything.
     */
    TestConnection(@NotNull PacketChannel.Builder shared) {
        this.serverNetwork = this.clientNetwork;
        this.client = shared.build(this.clientNetwork);
        this.server = this.client;
    }

    /**
     * The server always notices the join first.
     */
    TestConnection join() {
        this.clientListener = new Object();
        this.serverListener = new Object();
        this.serverNetwork.addPlayer(this.serverListener, this.minecraftServer, this.toClient, "Player");
        this.clientNetwork.onServerJoined(this.clientListener, this.toServer);
        return this;
    }

    void deliver() {
        while (this.toClient.deliverNext() || this.toServer.deliverNext()) {
        }
    }

    PacketSendResult sendToClient(@NotNull Object packet) {
        return this.server.send(this.server.getClientbound(), packet, WireLimits.MAX_MESSAGE_BYTES, this.serverSession());
    }

    /**
     * Sends something that the API would never send.
     */
    void sendRawToServer(@NotNull String message) {
        this.sendRaw(this.client, this.toServer, message);
    }

    void sendRawToClient(@NotNull String message) {
        this.sendRaw(this.server, this.toClient, message);
    }

    private void sendRaw(@NotNull PacketChannel channel, @NotNull Side side, @NotNull String message) {
        try {
            channel.getPayloadFormat().split(message, WireLimits.MAX_MESSAGE_BYTES).forEach(side::send);
        } catch (Exception ex) {
            throw new AssertionError(ex);
        }
    }

    ChannelSession serverSession() {
        return this.serverNetwork.getPlayerSession(this.server, this.serverListener);
    }

    void addSeconds(double seconds) {
        this.clock.addAndGet((long) (seconds * TimeUnit.SECONDS.toNanos(1L)));
    }

    final class Side implements PacketTransport {

        private final boolean receiverIsServer;
        private final Queue<Sent> waiting = new ArrayDeque<>();
        final List<byte[]> sent = new ArrayList<>();
        boolean receiverKnowsPayloads = true;

        private Side(boolean receiverIsServer) {
            this.receiverIsServer = receiverIsServer;
        }

        @Override
        public boolean canSend(@NotNull CustomPacketPayload.Type<?> type) {
            return this.receiverKnowsPayloads;
        }

        @Override
        public void send(@NotNull CustomPacketPayload payload) {
            PayloadFormat format = (this.receiverIsServer ? TestConnection.this.client : TestConnection.this.server).getPayloadFormat();
            byte[] bytes = WireTestSupport.encode(format, payload);
            this.sent.add(bytes);
            this.waiting.add(new Sent(payload.type(), bytes));
        }

        private boolean deliverNext() {
            Sent next = this.waiting.poll();
            if (next == null) return false;
            PacketChannel receiver = this.receiverIsServer ? TestConnection.this.server : TestConnection.this.client;
            CustomPacketPayload payload = WireTestSupport.decode(receiver.getPayloadFormat(), next.type, next.bytes);
            if (this.receiverIsServer) {
                ChannelSession session = TestConnection.this.serverSession();
                if (session != null) receiver.getServerReceiver().receive(payload, null, session);
            } else {
                TestConnection.this.clientNetwork.receiveOnClient(receiver, payload, TestConnection.this.clientListener, null);
            }
            return true;
        }

    }

    private record Sent(@NotNull CustomPacketPayload.Type<?> type, byte @NotNull [] bytes) {
    }

}
