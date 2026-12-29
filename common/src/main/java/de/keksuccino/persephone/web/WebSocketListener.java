package de.keksuccino.persephone.web;

import org.jetbrains.annotations.NotNull;

/**
 * Gets the messages of a {@link WebSocketConnection} and gets told what happens with it.
 *
 * <p><b>By default, all methods run in background threads</b>, so they must not change anything in the game, like a screen or the world. {@link WebSocketConnection.Builder#executor} with
 * {@link de.keksuccino.persephone.threading.ClientExecutor#INSTANCE} runs them in the main thread instead.</p>
 *
 * <p>The events always come one after another and in the right order. If a method takes long, all following events have to wait, and at some point the server too.</p>
 */
public interface WebSocketListener {

    /**
     * The connection is open now. Also gets called every time it is back after it was lost.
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
     * @param reason What the side that closed the connection says about it. Can be empty.
     * @param reconnects If the connection tries to come back. {@link WebSocketConnection#close()} still stops that. With FALSE, it is closed for good.
     */
    default void onClosed(@NotNull WebSocketConnection connection, int statusCode, @NotNull String reason, boolean reconnects) {
    }

    /**
     * The connection got lost, or the server could not be reached. Persephone doesn't log this.
     *
     * <p>This gets called for every single failed try to connect, also if the connection was never open before. Without a server, that happens again and again, so only tell the user about the first
     * one.</p>
     *
     * @param failure What went wrong.
     * @param reconnects If the connection tries to come back. {@link WebSocketConnection#close()} still stops that. With FALSE, it is closed for good.
     */
    default void onFailure(@NotNull WebSocketConnection connection, @NotNull Throwable failure, boolean reconnects) {
    }

}
