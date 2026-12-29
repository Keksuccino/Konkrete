package de.keksuccino.persephone.networking;

/**
 * What happened to a packet that got sent. Can get ignored in most cases, because sending never throws exceptions if the other side can't get the packet.
 */
public enum PacketSendResult {

    /** The packet is on its way. */
    SENT,
    /** There is no connection, for example because the client isn't in a world, or because the player already left. */
    NOT_CONNECTED,
    /** The other side doesn't have the mod, or it didn't tell yet that it has it, which takes a moment after joining. */
    NOT_INSTALLED,
    /** The packet is larger than 8 MiB, or larger than what {@link PacketChannel.Builder#maxBytesFromClients(int)} allows. */
    TOO_LARGE,
    /** The packet couldn't get turned into text. The reason is in the log. */
    FAILED;

    public boolean isSent() {
        return this == SENT;
    }

}
