package de.keksuccino.persephone.web;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import javax.net.ssl.SSLException;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.net.ConnectException;
import java.net.UnknownHostException;
import java.net.http.HttpConnectTimeoutException;
import java.net.http.HttpTimeoutException;
import java.nio.channels.UnresolvedAddressException;

/**
 * Creates the exceptions of all requests and knows what they mean. Java's HTTP client has no messages for most of its exceptions, and only the type of some of them tells what happened.
 */
final class WebFailures {

    private WebFailures() {
    }

    // ---------------------------------------- Creating ----------------------------------------

    /**
     * @param request A description of the request without secrets.
     */
    @NotNull
    static IOException createConnectionException(@Nullable Throwable cause, @NotNull String request) {
        String reason;
        Problem problem;
        if ((cause instanceof UnknownHostException) || ((cause instanceof ConnectException) && (cause.getCause() instanceof UnresolvedAddressException))) {
            reason = "the domain doesn't exist or there is no internet connection";
            problem = Problem.UNREACHABLE;
        } else if ((cause instanceof ConnectException) || (cause instanceof HttpConnectTimeoutException)) {
            reason = "the server can't be reached";
            problem = Problem.UNREACHABLE;
        } else {
            reason = "of an error (" + (((cause != null) && (cause.getMessage() != null)) ? cause.getMessage() : ((cause != null) ? cause.getClass().getSimpleName() : "unknown")) + ")";
            // Wrong certificates don't get better by trying it again
            problem = ((cause instanceof IOException) && !(cause instanceof SSLException)) ? Problem.BROKEN : Problem.PERMANENT;
        }
        return new ConnectionException("Request failed because " + reason + ": " + request, cause, problem);
    }

    /**
     * For answers that ended too early without any error.
     */
    @NotNull
    static IOException createIncompleteException(@NotNull String request) {
        return new ConnectionException("The server didn't send everything: " + request, null, Problem.BROKEN);
    }

    @NotNull
    static IOException createOverallTimeoutException() {
        return new OverallTimeoutException();
    }

    @NotNull
    static IOException createStoppedException() {
        return new StoppedException();
    }

    /**
     * The interrupt status of the thread has to stay set, so the code that waits for the request can notice it as well.
     */
    @NotNull
    static InterruptedIOException createInterruptedException() {
        return new InterruptedIOException("The thread got interrupted while waiting for a server");
    }

    // ---------------------------------------- Understanding ----------------------------------------

    /**
     * @return If the request got stopped on purpose, so nothing is wrong and nothing should get tried again.
     */
    static boolean isStopped(@NotNull Throwable failure) {
        return (failure instanceof StoppedException) || (failure instanceof InterruptedIOException);
    }

    /**
     * @return If the overall timeout is over, so there is no time left to try anything again.
     */
    static boolean isOverallTimeout(@NotNull Throwable failure) {
        return failure instanceof OverallTimeoutException;
    }

    /**
     * @return If the connection broke or the server got too slow, so a new connection could work.
     */
    static boolean isTemporary(@NotNull Throwable failure) {
        if (failure instanceof ConnectionException connectionFailure) return connectionFailure.problem == Problem.BROKEN;
        return (failure instanceof HttpTimeoutException) && !isOverallTimeout(failure);
    }

    /**
     * @return If there was no connection at all. That most likely is a wrong URL, but can also mean that the internet connection is gone if it worked before.
     */
    static boolean isUnreachable(@NotNull Throwable failure) {
        return (failure instanceof ConnectionException connectionFailure) && (connectionFailure.problem == Problem.UNREACHABLE);
    }

    private enum Problem {
        UNREACHABLE, BROKEN, PERMANENT
    }

    private static final class ConnectionException extends IOException {

        private final Problem problem;

        private ConnectionException(@NotNull String message, @Nullable Throwable cause, @NotNull Problem problem) {
            super(message, cause);
            this.problem = problem;
        }

    }

    private static final class OverallTimeoutException extends HttpTimeoutException {

        private OverallTimeoutException() {
            super("The request took too long");
        }

    }

    private static final class StoppedException extends IOException {

        private StoppedException() {
            super("The request got stopped");
        }

    }

}
