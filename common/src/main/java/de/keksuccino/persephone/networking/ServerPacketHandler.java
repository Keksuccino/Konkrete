package de.keksuccino.persephone.networking;

import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.NotNull;

/**
 * Handles packets that a client sent to the server. Runs in the main thread of the server, also in singleplayer.
 */
@FunctionalInterface
public interface ServerPacketHandler<T> {

    /**
     * @param packet Comes from the client, so never trust it: every field can be NULL or have a value that makes no sense, and modified clients can send it at any time.
     * Check if the player is allowed to do what the packet asks for.
     * @param player The player that sent the packet.
     * @throws Exception Gets logged. The player stays connected.
     */
    void handle(@NotNull T packet, @NotNull ServerPlayer player) throws Exception;

}
