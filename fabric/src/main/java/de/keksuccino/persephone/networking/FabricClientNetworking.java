package de.keksuccino.persephone.networking;

import de.keksuccino.persephone.lifecycle.ClientHooks;
import de.keksuccino.persephone.networking.wire.PayloadFormat;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientConfigurationConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import org.jetbrains.annotations.NotNull;

/**
 * The part of {@link FabricNetworking} that only exists on clients.
 */
final class FabricClientNetworking {

    private FabricClientNetworking() {
    }

    static void init() {

        ClientLifecycleEvents.CLIENT_STARTED.register(minecraft -> FabricNetworking.registerPayloads());

        ClientPlayConnectionEvents.JOIN.register((listener, sender, minecraft) -> PacketNetwork.INSTANCE.onServerJoined(listener, new ClientTransport(listener)));
        ClientPlayConnectionEvents.DISCONNECT.register((listener, minecraft) -> PacketNetwork.INSTANCE.onServerLeft(listener));

        // If the server sends the client back to the configuration phase, there is no DISCONNECT for the old connection
        ClientConfigurationConnectionEvents.INIT.register((listener, minecraft) -> PacketNetwork.INSTANCE.onServerLeft());

        ClientHooks.TICK_END.register(PacketNetwork.INSTANCE::tickClient);

    }

    static void registerReceivers(@NotNull PacketChannel channel) {
        PayloadFormat format = channel.getPayloadFormat();
        ClientPlayNetworking.registerGlobalReceiver(format.messageType(), (payload, context) -> receive(channel, payload, context));
        ClientPlayNetworking.registerGlobalReceiver(format.chunkType(), (payload, context) -> receive(channel, payload, context));
    }

    private static void receive(@NotNull PacketChannel channel, @NotNull CustomPacketPayload payload, @NotNull ClientPlayNetworking.Context context) {
        ClientPacketListener listener = context.player().connection;
        PacketNetwork.INSTANCE.receiveOnClient(channel, payload, listener, listener.getConnection());
    }

    private record ClientTransport(@NotNull ClientPacketListener listener) implements PacketTransport {

        @Override
        public boolean canSend(@NotNull CustomPacketPayload.Type<?> type) {
            // Fabric always checks the current connection, which can already be a different one
            return (Minecraft.getInstance().getConnection() == this.listener) && ClientPlayNetworking.canSend(type);
        }

        @Override
        public void send(@NotNull CustomPacketPayload payload) {
            this.listener.send(ClientPlayNetworking.createServerboundPacket(payload));
        }

    }

}
