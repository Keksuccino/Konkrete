package de.keksuccino.persephone.web;

import org.jetbrains.annotations.NotNull;

/**
 * Gets told what happens with a {@link WebSocketConnection}. Never gets called by multiple threads at the same time.
 */
public interface WebSocketListener {

    /**
     * Also gets called every time the connection is back after it was lost.
     */
    default void onOpen(@NotNull WebSocketConnection connection) {
    }

    default void onText(@NotNull WebSocketConnection connection, @NotNull String text) {
    }

    default void onBinary(@NotNull WebSocketConnection connection, byte @NotNull [] data) {
    }

    /**
     * One side closed the connection on purpose.
     *
     * @param statusCode Why the connection got closed, like {@link WebSocketConnection#NORMAL_CLOSURE}. Servers can also use their own codes between 4000 and 4999.
     * @param reconnects If the connection tries to come back. {@link WebSocketConnection#close()} still stops that.
     */
    default void onClosed(@NotNull WebSocketConnection connection, int statusCode, @NotNull String reason, boolean reconnects) {
    }

    /**
     * The connection got lost, or the server could not be reached.
     *
     * @param reconnects If the connection tries to come back. {@link WebSocketConnection#close()} still stops that.
     */
    default void onFailure(@NotNull WebSocketConnection connection, @NotNull Throwable failure, boolean reconnects) {
    }

}
