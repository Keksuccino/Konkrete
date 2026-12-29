package de.keksuccino.persephone.web;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.time.Duration;

/**
 * Sends all requests and takes care of redirects and retries. This only is the inner part of {@link WebRequest}, which is what everything outside of this package has to use.
 */
final class WebClient {

    private static final Logger LOGGER = LogManager.getLogger();

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(10L);
    private static final int MAX_REDIRECTS = 10;

    static {
        try {
            Runtime.getRuntime().addShutdownHook(new Thread(WebClient::shutDown, "Persephone-WebShutdown"));
        } catch (IllegalStateException ex) {
            WebOperation.shutDown();
        }
    }

    private WebClient() {
    }

    /**
     * Creating the client takes a moment, so that only happens if something really needs it.
     *
     * <p>Only uses HTTP/1.1, because it has one connection per request. With HTTP/2, all requests to a server share one connection. Java keeps using it for a while after it died, for example
     * because the user switched to another network, so everything runs into timeouts. It also fails if there are too many requests at once, and doesn't notice if an answer is incomplete.</p>
     */
    private static final class ClientHolder {

        private static final HttpClient CLIENT = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).connectTimeout(CONNECT_TIMEOUT).followRedirects(HttpClient.Redirect.NEVER).build();

    }

    @NotNull
    static HttpClient getHttpClient() {
        return ClientHolder.CLIENT;
    }

    static void shutDown() {
        WebOperation.shutDown();
        // Has to happen last, so every exchange either gets aborted here or notices by itself that its operation got stopped
        WebExchange.abortAll();
    }

    // ---------------------------------------- Sending ----------------------------------------

    /**
     * Sends the request, and tries it again if that makes sense. Blocks the calling thread until the reader is done.
     *
     * @param reader Gets the answer in the same thread, no matter which status it has, and has to close it. If the connection breaks while reading, everything starts again.
     * @throws IOException If there is no answer, or if the last try to read it failed.
     */
    static <T> T execute(@NotNull WebRequest request, @NotNull WebResponse.Reader<T> reader) throws IOException {
        WebOperation operation = (request.operation != null) ? request.operation : new WebOperation(request.limits.overallTimeout(), request.progress);
        WebRetry retry = request.getRetry();
        URI url = request.buildUrl();
        for (int retries = 0; ; retries++) {
            Duration delay;
            try {
                WebResponse response = followRedirects(request, url, operation);
                delay = response.hasTemporaryError() ? retry.getDelay(retries, response.getRetryDelay()) : null;
                if ((delay == null) || !operation.allowsDelay(delay)) return reader.read(response);
                response.discard();
                LOGGER.debug("[PERSEPHONE] Trying a request again in {} ms, because the server answered with status {}: {}", delay.toMillis(), response.getStatusCode(), request);
            } catch (IOException ex) {
                // If a server didn't answer in time, waiting for it again would most likely only double the time until it fails
                boolean temporary = WebFailures.isTemporary(ex) && !(ex instanceof HttpTimeoutException);
                delay = temporary ? retry.getDelay(retries, null) : null;
                if ((delay == null) || !operation.allowsDelay(delay)) throw ex;
                LOGGER.debug("[PERSEPHONE] Trying a request again in {} ms: {}", delay.toMillis(), request, ex);
            }
            operation.sleep(delay);
        }
    }

    /**
     * Java could follow redirects by itself, but it would send logins and API keys to every server, and couldn't check the address of every single one.
     */
    @NotNull
    private static WebResponse followRedirects(@NotNull WebRequest request, @NotNull URI firstUrl, @NotNull WebOperation operation) throws IOException {
        URI url = firstUrl;
        WebMethod method = request.method;
        WebBody body = request.body;
        boolean trusted = true;
        for (int redirects = 0; ; redirects++) {
            WebExchange exchange = new WebExchange(method, url, request.limits, operation);
            HttpResponse<InputStream> answer;
            try {
                // Has to happen after creating the exchange, so closing the game either aborts the exchange or gets noticed here
                operation.requireActive();
                if (request.blocksLocalAddresses) exchange.requirePublicAddress();
                answer = exchange.send(getHttpClient(), createHttpRequest(request, method, url, body, trusted, exchange));
            } catch (IOException | RuntimeException ex) {
                exchange.close();
                throw ex;
            }
            int status = answer.statusCode();
            String location = (request.followsRedirects && isRedirect(status)) ? answer.headers().firstValue("Location").orElse(null) : null;
            if (location == null) return new WebResponse(request, method, url, status, answer.headers(), exchange);
            exchange.discard(HeaderText.parseLength(answer.headers()));
            URI target = WebUrls.resolve(url, HeaderText.decode(location));
            if ((target == null) || (target.getHost() == null)) throw new UnsafeUrlException("The server redirected to something that is no web URL: " + WebUrls.hideSecrets(url));
            if (url.getScheme().equals("https") && !target.getScheme().equals("https")) throw new UnsafeUrlException("The server redirected to an unencrypted URL: " + WebUrls.hideSecrets(target));
            if (redirects >= MAX_REDIRECTS) throw new IOException("The server redirected too often: " + WebUrls.hideSecrets(firstUrl));
            // Once the request left the original server, nothing after it can get trusted anymore, even if it redirects back
            trusted &= isSameOrigin(url, target);
            // Only the newer 307 and 308 keep the method. Everyone, including browsers, changes POST to GET for the older ones.
            boolean becomesGet = (status == 303) ? (method != WebMethod.HEAD) : ((status < 307) && (method == WebMethod.POST));
            if (becomesGet) {
                method = WebMethod.GET;
                body = null;
            }
            url = target;
        }
    }

    @NotNull
    private static HttpRequest createHttpRequest(@NotNull WebRequest request, @NotNull WebMethod method, @NotNull URI url, @Nullable WebBody body, boolean trusted, @NotNull WebExchange exchange) throws IOException {
        HttpRequest.Builder builder = HttpRequest.newBuilder(url);
        request.headers.forEach((name, values) -> {
            if ((trusted || !request.secretHeaders.contains(name)) && ((body == request.body) || !name.equalsIgnoreCase("Content-Type"))) values.forEach(value -> builder.header(name, value));
        });
        // Java ignores logins like in "https://user:password@example.com"
        if ((url.getRawUserInfo() != null) && !request.headers.containsKey("Authorization")) builder.header("Authorization", WebRequest.createBasicAuth(WebUrls.decode(url.getRawUserInfo())));
        if (!request.headers.containsKey("User-Agent")) builder.header("User-Agent", WebRequest.getDefaultUserAgent());
        if (!request.headers.containsKey(WebRequest.ACCEPT_ENCODING)) builder.header(WebRequest.ACCEPT_ENCODING, request.allowsCompression ? "gzip" : "identity");
        if (body != null) {
            if (!request.headers.containsKey("Content-Type")) builder.header("Content-Type", body.getContentType());
            return builder.method(method.name(), exchange.openUpload(body)).build();
        }
        // The special methods don't send the size of a body that doesn't exist, which strict servers don't expect here
        return switch (method) {
            case GET -> builder.GET().build();
            case HEAD -> builder.HEAD().build();
            case DELETE -> builder.DELETE().build();
            default -> builder.method(method.name(), HttpRequest.BodyPublishers.noBody()).build();
        };
    }

    private static boolean isRedirect(int status) {
        return (status == 301) || (status == 302) || (status == 303) || (status == 307) || (status == 308);
    }

    static boolean isSameOrigin(@NotNull URI first, @NotNull URI second) {
        return first.getScheme().equalsIgnoreCase(second.getScheme()) && WebUrls.getHost(first).equals(WebUrls.getHost(second)) && (getPort(first) == getPort(second));
    }

    private static int getPort(@NotNull URI url) {
        if (url.getPort() >= 0) return url.getPort();
        return url.getScheme().equalsIgnoreCase("https") ? 443 : 80;
    }

}
