package de.keksuccino.persephone.networking;

import de.keksuccino.persephone.lifecycle.ClientHooks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.jetbrains.annotations.NotNull;

/**
 * The part of {@link NeoForgeNetworking} that only exists on clients.
 */
final class NeoForgeClientNetworking {

    private NeoForgeClientNetworking() {
    }

    static void init() {

        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingIn.class, event -> {
            ClientPacketListener listener = event.getPlayer().connection;
            PacketNetwork.INSTANCE.onServerJoined(listener, new Transport(listener));
        });
        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingOut.class, event -> {
            // There is no player if the client leaves while the server has it in the configuration phase, or if it wasn't in a world at all. Either way, there is no connection left that could be used.
            LocalPlayer player = event.getPlayer();
            if (player != null) {
                PacketNetwork.INSTANCE.onServerLeft(player.connection);
            } else {
                PacketNetwork.INSTANCE.onServerLeft();
            }
        });

        ClientHooks.TICK_END.register(PacketNetwork.INSTANCE::tickClient);

    }

    private record Transport(@NotNull ClientPacketListener listener) implements PacketTransport {

        @Override
        public boolean canSend(@NotNull CustomPacketPayload.Type<?> type) {
            // The listener still knows its channels after the server sent the client back to the configuration phase, but sending something would close the connection then
            return (Minecraft.getInstance().getConnection() == this.listener) && this.listener.hasChannel(type);
        }

        @Override
        public void send(@NotNull CustomPacketPayload payload) {
            this.listener.send(payload);
        }

    }

}
