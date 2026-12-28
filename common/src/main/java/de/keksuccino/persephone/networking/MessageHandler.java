package de.keksuccino.persephone.networking;

import org.jetbrains.annotations.NotNull;

/**
 * Handles the text of a received message, without the name in front of it.
 *
 * @param <S> Where the message came from: the player on the server, the connection on the client.
 */
@FunctionalInterface
interface MessageHandler<S> {

    void handle(@NotNull String data, @NotNull S source, @NotNull ChannelSession session) throws Exception;

}
