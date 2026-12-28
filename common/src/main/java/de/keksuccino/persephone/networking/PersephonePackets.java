package de.keksuccino.persephone.networking;

import de.keksuccino.persephone.Persephone;
import de.keksuccino.persephone.level.LevelPackets;
import de.keksuccino.persephone.placeholder.placeholders.remote.ServerValueRequests;

/**
 * The channel for the packets of Persephone itself. Other mods need their own {@link PacketChannel}.
 */
public final class PersephonePackets {

    /** Clients only send small packets, so there is no reason to accept large ones from them. */
    private static final int MAX_BYTES_FROM_CLIENTS = 64 * 1024;

    public static final PacketChannel CHANNEL = PacketChannel.builder(Persephone.MOD_ID).maxBytesFromClients(MAX_BYTES_FROM_CLIENTS).build();

    private PersephonePackets() {
    }

    /**
     * Runs when the game starts, on clients and on dedicated servers. Everything that uses {@link #CHANNEL} has to register its packets from here, because it would be too late later.
     */
    public static void registerAll() {
        LevelPackets.register();
        ServerValueRequests.registerAll();
    }

}
