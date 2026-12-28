package de.keksuccino.persephone.networking;

import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;

/**
 * Sends payloads through one connection with the API of the loader.
 */
@ApiStatus.Internal
public interface PacketTransport {

    /**
     * @return If the other side told the loader that it knows this payload. Other payloads must never get sent, because that can kick players that don't have the mod.
     */
    boolean canSend(@NotNull CustomPacketPayload.Type<?> type);

    void send(@NotNull CustomPacketPayload payload);

}
