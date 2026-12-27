package de.keksuccino.persephone.web;

import de.keksuccino.persephone.Persephone;
import de.keksuccino.persephone.file.FileTaskProgress;
import de.keksuccino.persephone.platform.Services;
import de.keksuccino.persephone.threading.BackgroundTask;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.net.MalformedURLException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.CancellationException;

/**
 * A request to a web server. Most simple cases have a shortcut in {@link WebUtils}.
 *
 * <pre>{@code
 * // Blocks, so never do this in the main thread
 * JsonElement project = WebRequest.get("https://api.example.com/projects").query("name", name).bearerAuth(token).fetch(WebResponse::readJson);
 *
 * // Runs in the background and continues in the main thread
 * WebRequest.post(url).body(WebBody.json(settings)).fetchAsync(WebResponse::readText).thenAcceptAsync(answer -> ..., ClientExecutor.INSTANCE);
 * }</pre>
 *
 * <ul>
 *     <li>Redirects get followed, but never from {@code https} to {@code http}. Logins never get sent to another server.</li>
 *     <li>Temporary failures get tried again, see {@link #retry(WebRetry)}.</li>
 *     <li>Domains with an underscore don't work, because Java's HTTP client doesn't support them.</li>
 *     <li>All requests stop when their thread gets interrupted, and when the game closes.</li>
 *     <li>Invalid URLs don't throw exceptions before the request gets sent, so there is only one place that has to handle failures.</li>
 * </ul>
 */
public final class WebRequest {

    /** These get set automatically. Java doesn't allow to change them. */
    private static final Set<String> RESTRICTED_HEADERS = createNameSet("Connection", "Content-Length", "Expect", "Host", "Upgrade");
    static final String ACCEPT_ENCODING = "Accept-Encoding";

    final WebMethod method;
    private final String url;
    private final List<Map.Entry<String, Object>> queryParameters = new ArrayList<>();
    final Map<String, List<String>> headers = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
    /** Only get sent to the server of the original URL. */
    final Set<String> secretHeaders = createNameSet("Authorization", "Cookie", "Proxy-Authorization");
    @Nullable
    WebBody body;
    WebLimits limits = WebLimits.GENERAL;
    @Nullable
    private WebRetry retry;
    boolean followsRedirects = true;
    boolean blocksLocalAddresses = false;
    /** Compressed answers have no size, and can't get continued if the connection breaks. */
    boolean allowsCompression = true;
    @Nullable
    FileTaskProgress progress;
    /** Only for requests that are a part of something bigger. All others get their own one. */
    @Nullable
    WebOperation operation;

    private WebRequest(@NotNull WebMethod method, @NotNull String url) {
        this.method = Objects.requireNonNull(method);
        this.url = Objects.requireNonNull(url);
    }

    /**
     * @param url A {@code http://} or {@code https://} URL. Characters that are not allowed in URLs get escaped automatically.
     */
    @NotNull
    public static WebRequest of(@NotNull WebMethod method, @NotNull String url) {
        return new WebRequest(method, url);
    }

    @NotNull
    public static WebRequest get(@NotNull String url) {
        return of(WebMethod.GET, url);
    }

    /**
     * Only asks for the headers, for example to check the size of a file. See {@link RemoteFileInfo} for that.
     */
    @NotNull
    public static WebRequest head(@NotNull String url) {
        return of(WebMethod.HEAD, url);
    }

    @NotNull
    public static WebRequest post(@NotNull String url) {
        return of(WebMethod.POST, url);
    }

    @NotNull
    public static WebRequest put(@NotNull String url) {
        return of(WebMethod.PUT, url);
    }

    @NotNull
    public static WebRequest patch(@NotNull String url) {
        return of(WebMethod.PATCH, url);
    }

    @NotNull
    public static WebRequest delete(@NotNull String url) {
        return of(WebMethod.DELETE, url);
    }

    // ---------------------------------------- Options ----------------------------------------

    /**
     * Adds a parameter to the URL and escapes it.
     */
    @NotNull
    public WebRequest query(@NotNull String name, @NotNull Object value) {
        this.queryParameters.add(Map.entry(name, value));
        return this;
    }

    /**
     * Sets a header and replaces existing ones with the same name.
     *
     * @throws IllegalArgumentException If the name or value isn't allowed.
     */
    @NotNull
    public WebRequest header(@NotNull String name, @NotNull String value) {
        this.headers.remove(name);
        return this.addHeader(name, value);
    }

    /**
     * Adds a header. Existing ones with the same name stay.
     *
     * @throws IllegalArgumentException If the name or value isn't allowed.
     */
    @NotNull
    public WebRequest addHeader(@NotNull String name, @NotNull String value) {
        requireValidHeader(name, value);
        this.headers.computeIfAbsent(name, key -> new ArrayList<>(1)).add(value);
        return this;
    }

    /**
     * For headers that users can choose. Not allowed are headers that get set automatically, like {@code Host}, and characters that have a special meaning or are no ASCII.
     *
     * @return If {@link #header(String, String)} accepts this.
     */
    public static boolean isHeaderAllowed(@NotNull String name, @NotNull String value) {
        return findHeaderProblem(name, value) == null;
    }

    static void requireValidHeader(@NotNull String name, @NotNull String value) {
        String problem = findHeaderProblem(name, value);
        if (problem != null) throw new IllegalArgumentException(problem);
    }

    /**
     * Java also checks most of this, but its exceptions have the value in them, which can be a password that would end up in the log. It also replaces everything that is no ASCII with question marks.
     *
     * @return NULL if the header is fine.
     */
    @Nullable
    private static String findHeaderProblem(@NotNull String name, @NotNull String value) {
        if (RESTRICTED_HEADERS.contains(name)) return "This header gets set automatically: " + name;
        if (name.isEmpty() || !name.chars().allMatch(c -> (c > ' ') && (c < 127) && ("()<>@,;:\\\"/[]?={}".indexOf(c) < 0))) return "Invalid header name: " + name;
        return value.chars().allMatch(c -> (c == '\t') || ((c >= ' ') && (c < 127))) ? null : ("The value of this header has characters that are not allowed: " + name);
    }

    /**
     * Logs in with a username and password.
     */
    @NotNull
    public WebRequest basicAuth(@NotNull String username, @NotNull String password) {
        return this.header("Authorization", createBasicAuth(username + ":" + password));
    }

    /**
     * @param login The username and password with a colon between them.
     */
    @NotNull
    static String createBasicAuth(@NotNull String login) {
        return "Basic " + Base64.getEncoder().encodeToString(login.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Logs in with a token.
     */
    @NotNull
    public WebRequest bearerAuth(@NotNull String token) {
        return this.header("Authorization", "Bearer " + token);
    }

    /**
     * Logs in with a header like {@code X-API-Key}. Unlike with {@link #header(String, String)}, the key never gets sent to another server if the request gets redirected.
     */
    @NotNull
    public WebRequest apiKey(@NotNull String headerName, @NotNull String key) {
        this.secretHeaders.add(headerName);
        return this.header(headerName, key);
    }

    /**
     * Tells the server which mod sends the request. Many APIs want that, so they can contact the developer if something goes wrong.
     *
     * @param modId The ID of a loaded mod.
     */
    @NotNull
    public WebRequest userAgentOfMod(@NotNull String modId) {
        return this.userAgent(modId + "/" + Services.PLATFORM.getModVersion(modId) + " " + DefaultUserAgent.VALUE);
    }

    /**
     * Without this, requests use the name and version of Persephone.
     */
    @NotNull
    public WebRequest userAgent(@NotNull String userAgent) {
        return this.header("User-Agent", userAgent);
    }

    /**
     * Sets the data to send. Also sets the {@code Content-Type} header, but only if there is none yet.
     */
    @NotNull
    public WebRequest body(@NotNull WebBody body) {
        this.body = Objects.requireNonNull(body);
        return this;
    }

    /**
     * {@link WebLimits#GENERAL} by default.
     */
    @NotNull
    public WebRequest limits(@NotNull WebLimits limits) {
        this.limits = Objects.requireNonNull(limits);
        return this;
    }

    /**
     * How often to try it again if the connection breaks, the server is overloaded or there were too many requests. By default, requests use {@link WebRetry#DEFAULT} if it is safe to send
     * them twice (see {@link WebMethod#isRepeatable()}), and never get tried again otherwise. Setting this also allows it for all other methods. Independent of this, Java itself repeats safe
     * requests once if the server closes the connection without any answer.
     */
    @NotNull
    public WebRequest retry(@NotNull WebRetry retry) {
        this.retry = Objects.requireNonNull(retry);
        return this;
    }

    @NotNull
    WebRetry getRetry() {
        return this.getRetry(this.method.isRepeatable() ? WebRetry.DEFAULT : WebRetry.NONE);
    }

    /**
     * @param fallback What to use if nobody changed the setting.
     */
    @NotNull
    WebRetry getRetry(@NotNull WebRetry fallback) {
        return (this.retry != null) ? this.retry : fallback;
    }

    /**
     * By default, redirects get followed.
     */
    @NotNull
    public WebRequest followRedirects(boolean followRedirects) {
        this.followsRedirects = followRedirects;
        return this;
    }

    /**
     * Blocks URLs that lead to the computer or network of the user, also after redirects. Always use this for URLs that come from other players, servers or downloaded content.
     */
    @NotNull
    public WebRequest blockLocalAddresses() {
        this.blocksLocalAddresses = true;
        return this;
    }

    /**
     * @param progress Counts the bytes of the {@link #body(WebBody)} that got sent, and can stop the request at any time. Reading the answer doesn't count.
     */
    @NotNull
    public WebRequest progress(@NotNull FileTaskProgress progress) {
        this.progress = Objects.requireNonNull(progress);
        return this;
    }

    /**
     * @return An independent request with the same options.
     */
    @NotNull
    public WebRequest copy() {
        WebRequest copy = this.copyOptions(this.method, this.url);
        copy.queryParameters.addAll(this.queryParameters);
        copy.body = this.body;
        return copy;
    }

    /**
     * @return An independent request without a body, but with the same URL and options.
     */
    @NotNull
    WebRequest copyFor(@NotNull WebMethod method) {
        WebRequest copy = this.copyOptions(method, this.url);
        copy.queryParameters.addAll(this.queryParameters);
        return copy;
    }

    /**
     * @return A {@code GET} request for another URL with the same options. The query parameters are missing, because they can have secrets in them that belong to the original URL. Like with redirects,
     * the logins only are there if both URLs lead to the same server.
     */
    @NotNull
    WebRequest copyForUrl(@NotNull String url) {
        if (url.equals(this.url)) return this.copyFor(WebMethod.GET);
        WebRequest copy = this.copyOptions(WebMethod.GET, url);
        URI originalUrl = WebUrls.parse(this.url);
        URI newUrl = WebUrls.parse(url);
        if ((originalUrl == null) || (newUrl == null) || !WebClient.isSameOrigin(originalUrl, newUrl)) copy.headers.keySet().removeAll(copy.secretHeaders);
        return copy;
    }

    @NotNull
    private WebRequest copyOptions(@NotNull WebMethod method, @NotNull String url) {
        WebRequest copy = new WebRequest(method, url);
        this.headers.forEach((name, values) -> copy.headers.put(name, new ArrayList<>(values)));
        copy.secretHeaders.addAll(this.secretHeaders);
        copy.limits = this.limits;
        copy.retry = this.retry;
        copy.followsRedirects = this.followsRedirects;
        copy.blocksLocalAddresses = this.blocksLocalAddresses;
        copy.allowsCompression = this.allowsCompression;
        copy.progress = this.progress;
        return copy;
    }

    // ---------------------------------------- Sending ----------------------------------------

    /**
     * Sends the request and waits for the answer. {@link #fetch(WebResponse.Reader)} is easier in most cases.
     *
     * @return The answer, also if it is an error page. Has to get closed, best with try-with-resources.
     * @throws IOException If there is no answer.
     * @throws CancellationException If the progress got cancelled.
     */
    @NotNull
    public WebResponse send() throws IOException {
        return this.send(response -> response);
    }

    /**
     * @param reader Gets the answer, also if it is an error page, and has to close it.
     */
    private <T> T send(@NotNull WebResponse.Reader<T> reader) throws IOException {
        return WebClient.execute(this, reader);
    }

    /**
     * Sends the request, waits for the answer and reads it.
     *
     * @param reader Reads the answer, like {@code WebResponse::readText}. The answer gets closed after that. If the connection breaks while reading and the request gets tried again,
     * the reader starts again with a new answer.
     * @throws WebStatusException If the server answers with an error.
     * @throws IOException If there is no answer or it can't get read.
     * @throws CancellationException If the progress got cancelled.
     */
    public <T> T fetch(@NotNull WebResponse.Reader<T> reader) throws IOException {
        return this.send(response -> {
            try (response) {
                return reader.read(response.requireSuccess());
            }
        });
    }

    /**
     * Only downloads the content if the server has another version than the known one.
     *
     * @param known The version that is there already, or NULL if there is none.
     * @return NULL if the known version still is up to date.
     */
    @Nullable
    WebContent fetchIfChanged(@Nullable WebContent known) throws IOException {
        WebRequest request = this.copy();
        if ((known != null) && (known.etag() != null)) request.header("If-None-Match", known.etag());
        if ((known != null) && (known.lastModified() != null)) request.header("If-Modified-Since", known.lastModified());
        return request.send(response -> {
            try (response) {
                return ((known != null) && (response.getStatusCode() == 304)) ? null : response.requireSuccess().readContent();
            }
        });
    }

    /**
     * Like {@link #fetch(WebResponse.Reader)}, but runs in the background. Cancelling the returned task stops the request.<br>
     * Changing the options after this has no effect.
     */
    @NotNull
    public <T> BackgroundTask<T> fetchAsync(@NotNull WebResponse.Reader<T> reader) {
        WebRequest request = this.copy();
        return BackgroundTask.start("Persephone-WebRequest", () -> request.fetch(reader));
    }

    @NotNull
    String getUrl() {
        return this.url;
    }

    /**
     * @return The complete URL with all query parameters.
     */
    @NotNull
    URI buildUrl() throws IOException {
        URI parsed = WebUrls.parse(this.url);
        if (parsed == null) throw new MalformedURLException("Not a valid web URL: " + WebUrls.hideSecrets(this.url));
        // Java only accepts domains that follow the official rules here
        if (parsed.getHost() == null) throw new MalformedURLException("The domain of this URL is not supported: " + WebUrls.hideSecrets(parsed));
        UrlBuilder builder = UrlBuilder.of(parsed).fragment(null);
        for (Map.Entry<String, Object> parameter : this.queryParameters) {
            builder.query(parameter.getKey(), parameter.getValue());
        }
        return builder.build();
    }

    @NotNull
    static String getDefaultUserAgent() {
        return DefaultUserAgent.VALUE;
    }

    @NotNull
    private static Set<String> createNameSet(@NotNull String... names) {
        Set<String> set = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        set.addAll(List.of(names));
        return set;
    }

    @Override
    public String toString() {
        return this.method + " " + WebUrls.hideSecrets(this.url);
    }

    /**
     * Gets created on first use, because the mod loader doesn't know the version of Minecraft earlier.
     */
    private static final class DefaultUserAgent {

        private static final String VALUE = "Persephone/" + Persephone.VERSION + " (Minecraft " + Services.PLATFORM.getModVersion("minecraft") + "; " + Services.PLATFORM.getPlatformDisplayName() + ")";

    }

}
