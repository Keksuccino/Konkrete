package de.keksuccino.persephone.web;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.net.URI;
import java.time.Duration;
import java.util.Set;

/**
 * Thrown when a server answers a request with an error, so with any status code that isn't between 200 and 299. {@link #getStatusCode()} tells what went wrong, for example 404 if there is nothing
 * at the URL.
 */
public final class WebStatusException extends IOException {

    private static final Set<Integer> TEMPORARY_ERRORS = Set.of(408, 425, 429, 500, 502, 503, 504);

    private final URI url;
    private final int statusCode;
    private final String body;
    @Nullable
    private final Duration retryDelay;

    WebStatusException(@NotNull WebMethod method, @NotNull URI url, int statusCode, @NotNull String body, @Nullable Duration retryDelay) {
        super("The server answered with status " + statusCode + ": " + method + " " + WebUrls.hideSecrets(url));
        this.url = url;
        this.statusCode = statusCode;
        this.body = body;
        this.retryDelay = retryDelay;
    }

    static boolean isTemporary(int statusCode) {
        return TEMPORARY_ERRORS.contains(statusCode);
    }

    /**
     * @return The URL that got requested last, which can be a different one if the server redirected the request.
     */
    @NotNull
    public URI getUrl() {
        return this.url;
    }

    public int getStatusCode() {
        return this.statusCode;
    }

    /**
     * @return The start of the error page, up to 64 KB, or an empty text if there is none. APIs often explain here what went wrong.
     */
    @NotNull
    public String getBody() {
        return this.body;
    }

    /**
     * @return If the same request could work later, for example because the server is overloaded or there were too many requests.
     */
    public boolean isTemporary() {
        return isTemporary(this.statusCode);
    }

    /**
     * @return How long the server wants everyone to wait before trying it again, or NULL if it didn't tell that.
     */
    @Nullable
    public Duration getRetryDelay() {
        return this.retryDelay;
    }

}
