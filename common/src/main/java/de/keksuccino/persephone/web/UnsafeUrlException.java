package de.keksuccino.persephone.web;

import org.jetbrains.annotations.NotNull;
import java.io.IOException;

/**
 * Thrown when a URL gets blocked, because it could do something nobody expects from a normal web link, like starting a program or reaching devices in the network of the user. This can happen in
 * three cases:
 *
 * <ul>
 *     <li>A request or WebSocket with {@link WebRequest#blockLocalAddresses()} or {@link WebSocketConnection.Builder#blockLocalAddresses()} leads to a local address.</li>
 *     <li>A server redirects any request from {@code https} to {@code http}, or to something that is no web URL. That is a mistake or an attack on the side of the server, and not a wrong URL of the
 *     user.</li>
 *     <li>{@link LinkOpener#open(String)} gets a link that isn't a web link or simple mail link.</li>
 * </ul>
 */
public final class UnsafeUrlException extends IOException {

    UnsafeUrlException(@NotNull String message) {
        super(message);
    }

}
