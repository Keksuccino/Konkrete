package de.keksuccino.persephone.networking.wire;

import org.jetbrains.annotations.ApiStatus;

/**
 * The fixed numbers of the network format. Changing any of them makes different versions of a mod incompatible to each other.
 */
@ApiStatus.Internal
public final class WireLimits {

    /** The version of {@link ChunkPayload}. */
    public static final int CHUNK_VERSION = 1;
    /** Messages up to this size get sent as one {@link MessagePayload}, larger ones as {@link ChunkPayload}s. */
    public static final int MAX_SINGLE_MESSAGE_BYTES = 30 * 1024;
    public static final int MAX_CHUNK_DATA_BYTES = 30 * 1024;
    public static final int MAX_MESSAGE_BYTES = 8 * 1024 * 1024;
    static final int MAX_DIRECTION_BYTES = 32;

    public static final String TO_SERVER = "server";
    public static final String TO_CLIENT = "client";

    private WireLimits() {
    }

}
