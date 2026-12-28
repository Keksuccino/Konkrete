package de.keksuccino.persephone.networking;

import org.jetbrains.annotations.NotNull;
import java.io.IOException;

/**
 * The reason why a {@link RequestType request} got no answer.
 */
public final class PacketRequestException extends IOException {

    private final Reason reason;

    PacketRequestException(@NotNull String requestName, @NotNull Reason reason) {
        // Requests fail all the time on servers without the mod, so this doesn't collect a stack trace, which would be slow and always look the same
        super("The request '" + requestName + "' got no answer: " + reason);
        this.reason = reason;
    }

    @NotNull
    public Reason getReason() {
        return this.reason;
    }

    @Override
    public synchronized Throwable fillInStackTrace() {
        return this;
    }

    public enum Reason {

        /** The request couldn't get sent, most of the time because the client isn't connected to a server that has the mod. */
        NOT_SENT,
        /** There are already too many requests that wait for their answer. */
        TOO_MANY_REQUESTS,
        /** The server didn't answer in time. */
        TIMEOUT,
        /** The server got the request, but has no answer. */
        NO_ANSWER,
        /** The client left the server before the answer came. */
        DISCONNECTED

    }

}
