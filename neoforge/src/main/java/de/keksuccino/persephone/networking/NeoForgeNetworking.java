package de.keksuccino.persephone.networking;

import de.keksuccino.persephone.networking.wire.PayloadFormat;
import de.keksuccino.persephone.platform.Services;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.extensions.ICommonPacketListener;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import org.jetbrains.annotations.NotNull;

/**
 * Connects the {@link PacketChannel}s with the networking API of NeoForge. Also runs on dedicated servers, so everything that needs client classes is in {@link NeoForgeClientNetworking}.
 */
public final class NeoForgeNetworking {

    /** Never change this. NeoForge refuses to connect two sides with different versions, even if everything else fits. Mods tell their version with {@link PacketChannel.Builder#protocolVersion(int)}. */
    private static final String PAYLOAD_VERSION = "1";

    private NeoForgeNetworking() {
    }

    public static void init(@NotNull IEventBus modEventBus) {

        // NeoForge runs all listeners of all mods with a higher priority first, so mods can even create their channel in their own listener of this event
        modEventBus.addListener(EventPriority.LOWEST, RegisterPayloadHandlersEvent.class, NeoForgeNetworking::registerPayloads);

        if (Services.PLATFORM.isOnClient()) NeoForgeClientNetworking.init();

        NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerLoggedInEvent.class, event -> {
            if (event.getEntity() instanceof ServerPlayer player) PacketNetwork.INSTANCE.onPlayerJoined(player, new Transport(player.connection));
        });
        NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerLoggedOutEvent.class, event -> {
            if (event.getEntity() instanceof ServerPlayer player) PacketNetwork.INSTANCE.onPlayerLeft(player);
        });

        // STOPPED doesn't always run after STOPPING if the server crashes, and the other way around
        NeoForge.EVENT_BUS.addListener(ServerStoppingEvent.class, event -> PacketNetwork.INSTANCE.onServerStopped(event.getServer()));
        NeoForge.EVENT_BUS.addListener(ServerStoppedEvent.class, event -> PacketNetwork.INSTANCE.onServerStopped(event.getServer()));

    }

    private static void registerPayloads(@NotNull RegisterPayloadHandlersEvent event) {
        for (PacketChannel channel : PacketNetwork.INSTANCE.freeze()) {
            PayloadFormat format = channel.getPayloadFormat();
            // Without optional(), NeoForge kicks everyone who doesn't have the mod
            PayloadRegistrar registrar = event.registrar(PAYLOAD_VERSION).optional();
            registrar.playBidirectional(format.messageType(), format.messageCodec(), (payload, context) -> receiveOnServer(channel, payload, context), (payload, context) -> receiveOnClient(channel, payload, context));
            registrar.playBidirectional(format.chunkType(), format.chunkCodec(), (payload, context) -> receiveOnServer(channel, payload, context), (payload, context) -> receiveOnClient(channel, payload, context));
        }
    }

    private static void receiveOnServer(@NotNull PacketChannel channel, @NotNull CustomPacketPayload payload, @NotNull IPayloadContext context) {
        if (context.player() instanceof ServerPlayer player) PacketNetwork.INSTANCE.receiveOnServer(channel, payload, player);
    }

    private static void receiveOnClient(@NotNull PacketChannel channel, @NotNull CustomPacketPayload payload, @NotNull IPayloadContext context) {
        PacketNetwork.INSTANCE.receiveOnClient(channel, payload, context.listener(), context.connection());
    }

    record Transport(@NotNull ICommonPacketListener listener) implements PacketTransport {

        @Override
        public boolean canSend(@NotNull CustomPacketPayload.Type<?> type) {
            return this.listener.hasChannel(type);
        }

        @Override
        public void send(@NotNull CustomPacketPayload payload) {
            this.listener.send(payload);
        }

    }

}
