package de.keksuccino.persephone.networking;

import de.keksuccino.persephone.networking.wire.PayloadFormat;
import de.keksuccino.persephone.platform.Services;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.jetbrains.annotations.NotNull;

/**
 * Connects the {@link PacketChannel}s with the networking API of Fabric. Also runs on dedicated servers, so everything that needs client classes is in {@link FabricClientNetworking}.
 */
public final class FabricNetworking {

    private FabricNetworking() {
    }

    public static void init() {

        if (Services.PLATFORM.isOnClient()) FabricClientNetworking.init();

        ServerLifecycleEvents.SERVER_STARTING.register(server -> registerPayloads());

        ServerPlayConnectionEvents.JOIN.register((listener, sender, server) -> PacketNetwork.INSTANCE.onPlayerJoined(listener.getPlayer(), new ServerTransport(listener)));

        // Both events are needed. DISCONNECT doesn't run if the server sends a player back to the configuration phase, and LEAVE only runs after the server noticed that the player is gone.
        ServerPlayConnectionEvents.DISCONNECT.register((listener, server) -> PacketNetwork.INSTANCE.onPlayerLeft(listener.getPlayer()));
        ServerPlayerEvents.LEAVE.register(PacketNetwork.INSTANCE::onPlayerLeft);

        // STOPPED doesn't always run after STOPPING if the server crashes, and the other way around
        ServerLifecycleEvents.SERVER_STOPPING.register(PacketNetwork.INSTANCE::onServerStopped);
        ServerLifecycleEvents.SERVER_STOPPED.register(PacketNetwork.INSTANCE::onServerStopped);

    }

    /**
     * Has to run after all mods are initialized, because Fabric doesn't initialize them in a certain order, but before the first connection. NeoForge does the same at a similar time, so mods that
     * register their packets too late fail on both loaders.
     */
    static void registerPayloads() {
        for (PacketChannel channel : PacketNetwork.INSTANCE.freeze()) {
            PayloadFormat format = channel.getPayloadFormat();
            PayloadTypeRegistry.serverboundPlay().register(format.messageType(), format.messageCodec());
            PayloadTypeRegistry.clientboundPlay().register(format.messageType(), format.messageCodec());
            PayloadTypeRegistry.serverboundPlay().register(format.chunkType(), format.chunkCodec());
            PayloadTypeRegistry.clientboundPlay().register(format.chunkType(), format.chunkCodec());
            ServerPlayNetworking.registerGlobalReceiver(format.messageType(), (payload, context) -> PacketNetwork.INSTANCE.receiveOnServer(channel, payload, context.player()));
            ServerPlayNetworking.registerGlobalReceiver(format.chunkType(), (payload, context) -> PacketNetwork.INSTANCE.receiveOnServer(channel, payload, context.player()));
            if (Services.PLATFORM.isOnClient()) FabricClientNetworking.registerReceivers(channel);
        }
    }

    private record ServerTransport(@NotNull ServerGamePacketListenerImpl listener) implements PacketTransport {

        @Override
        public boolean canSend(@NotNull CustomPacketPayload.Type<?> type) {
            return ServerPlayNetworking.canSend(this.listener, type);
        }

        @Override
        public void send(@NotNull CustomPacketPayload payload) {
            this.listener.send(ServerPlayNetworking.createClientboundPacket(payload));
        }

    }

}
