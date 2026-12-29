package de.keksuccino.persephone.web;

import com.google.gson.JsonElement;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;

/**
 * Loads text, JSON and other data from the web with a single call. This is also the place to start for everything else about the web, see the list below.
 *
 * <p><b>Everything in here that connects to a server blocks until it is done, so never use it in the main thread</b>, because the game would freeze for that long.</p>
 *
 * <pre>{@code
 * // Only in a background thread
 * List<String> names = WebUtils.readLinesOrDefault("https://example.com/names.txt", List.of());
 * }</pre>
 *
 * <p>Other classes are the right ones for everything that needs more than that:</p>
 * <ul>
 *     <li>{@link WebRequest} sends data, logs in and has all other options. Its {@link WebRequest#fetchAsync(WebResponse.Reader)} loads something in the background.</li>
 *     <li>{@link WebCache} is for content that is needed again and again, also in the main thread and in every frame. {@link WebDiskCache} keeps it for the next launch.</li>
 *     <li>{@link WebDownload} downloads a file to the drive.</li>
 *     <li>{@link RemoteFileInfo} tells the size, type and name of a file without downloading it.</li>
 *     <li>{@link WebSocketConnection} is a connection that stays open, so both sides can send messages at any time.</li>
 *     <li>{@link de.keksuccino.persephone.rendering.texture.ImageTexture#ofUrl(String)} loads images that get shown in the game.</li>
 *     <li>{@link WebUrls} checks and reads URLs, {@link UrlBuilder} builds them, and {@link LinkOpener} opens them in the browser of the user.</li>
 *     <li>{@link InternetStatus} tells if there is an internet connection.</li>
 *     <li>{@link de.keksuccino.persephone.web.mojang.MojangProfiles} finds players and their skins, and {@link de.keksuccino.persephone.web.update.UpdateChecker} finds new versions of a mod.</li>
 * </ul>
 *
 * <p><b>Never use the methods in here for URLs that come from other players, servers or downloaded content.</b> Such a URL could lead to the router or other devices of the user. Use a
 * {@link WebRequest} with {@link WebRequest#blockLocalAddresses()} and fitting {@link WebLimits} for them.</p>
 */
public final class WebUtils {

    private static final Logger LOGGER = LogManager.getLogger();

    private WebUtils() {
    }

    // ---------------------------------------- Reading ----------------------------------------

    /**
     * Loads a text from the web. Blocks until it is there, so never use this in the main thread. {@link WebRequest#fetchAsync(WebResponse.Reader)} does it in the background, and {@link WebCache} is
     * better for text that is needed again and again.
     *
     * <p>Uses the encoding the server told, or UTF-8 if it didn't tell one. The text can have up to 8 MB, and loading it can take up to 1 minute, see {@link WebLimits#TEXT}.</p>
     *
     * @throws IOException If the server can't be reached, answers with an error, takes too long or sends too much.
     */
    @NotNull
    public static String readText(@NotNull String url) throws IOException {
        return WebRequest.get(url).limits(WebLimits.TEXT).fetch(WebResponse::readText);
    }

    /**
     * Loads a text from the web like {@link #readText(String)}, but logs failures instead of throwing them. Also blocks until the text is there, so never use this in the main thread.
     *
     * @return The text, or the fallback if it can't get loaded.
     */
    @NotNull
    public static String readTextOrDefault(@NotNull String url, @NotNull String fallback) {
        try {
            return readText(url);
        } catch (IOException ex) {
            logFailure(url, ex);
            return fallback;
        }
    }

    /**
     * Loads a text from the web and splits it into lines. Blocks until it is there, so never use this in the main thread. Has the same limits as {@link #readText(String)}.
     *
     * @return A mutable list with all lines of the text.
     * @throws IOException If the server can't be reached, answers with an error, takes too long or sends too much.
     */
    @NotNull
    public static List<String> readLines(@NotNull String url) throws IOException {
        return WebRequest.get(url).limits(WebLimits.TEXT).fetch(WebResponse::readLines);
    }

    /**
     * Loads the lines of a text from the web like {@link #readLines(String)}, but logs failures instead of throwing them. Also blocks until the text is there, so never use this in the main thread.
     *
     * @return The lines, or the fallback if they can't get loaded.
     */
    @NotNull
    public static List<String> readLinesOrDefault(@NotNull String url, @NotNull List<String> fallback) {
        try {
            return readLines(url);
        } catch (IOException ex) {
            logFailure(url, ex);
            return fallback;
        }
    }

    /**
     * Loads JSON from the web. Blocks until it is there, so never use this in the main thread. Has the same limits as {@link #readText(String)}.
     *
     * @throws IOException If the server can't be reached, answers with an error, takes too long, sends too much, or sends no valid JSON.
     */
    @NotNull
    public static JsonElement readJson(@NotNull String url) throws IOException {
        return WebRequest.get(url).limits(WebLimits.TEXT).header("Accept", "application/json").fetch(WebResponse::readJson);
    }

    /**
     * Loads any data from the web into the memory. Blocks until everything is there, so never use this in the main thread. {@link WebDownload} is better for files that belong on the drive, and
     * {@link #openStream(String, WebLimits)} for data that is too big for the memory.
     *
     * @param limits How big the content can be and how long loading it can take.
     * @throws IOException If the server can't be reached, answers with an error, or goes over the limits.
     */
    public static byte @NotNull [] readBytes(@NotNull String url, @NotNull WebLimits limits) throws IOException {
        return WebRequest.get(url).limits(limits).fetch(WebResponse::readBytes);
    }

    /**
     * Opens content from the web that is too big for the memory or gets processed while it loads. Blocks until the server starts to answer, and reading blocks until the next data arrives, so never
     * use this in the main thread.
     *
     * <p>If the connection breaks while reading, the stream fails and nothing tries it again. {@link WebDownload} can continue broken downloads.</p>
     *
     * @param limits How big the content can be and how long reading it can take. Reading fails if it goes over the limits.
     * @return Has to get closed, which also stops the download if it isn't done. Otherwise, the connection stays open.
     * @throws IOException If the server can't be reached, answers with an error, or already says that the content is too big.
     */
    @NotNull
    public static InputStream openStream(@NotNull String url, @NotNull WebLimits limits) throws IOException {
        return WebRequest.get(url).limits(limits).send().requireSuccess().openStream();
    }

    // ---------------------------------------- Status ----------------------------------------

    /**
     * Asks the server if something exists at the URL. Blocks for up to 10 seconds, so never use this in the main thread. {@link WebUrls#isWebUrl(String)} only checks if a text is a URL.
     *
     * <p>There is no need for this right before loading something, because loading already fails by itself if there is nothing.</p>
     *
     * @return TRUE if the server answered without an error. FALSE doesn't always mean that nothing exists there: the text could also be no web URL, there could be no internet connection, or the
     * server could have a problem. {@link RemoteFileInfo#fetch(String)} throws an exception with the reason.
     */
    public static boolean isReachable(@Nullable String url) {
        if (!WebUrls.isWebUrl(url)) return false;
        try {
            RemoteFileInfo.fetch(url);
            return true;
        } catch (IOException ex) {
            LOGGER.debug("[PERSEPHONE] URL is not reachable: {}", WebUrls.hideSecrets(url), ex);
            return false;
        }
    }

    /**
     * Tells if Java exits and stopped all requests. Failures of requests are normal then and don't have to get logged.
     *
     * <p>This is not the way to find out if the game is closing. It is still FALSE while the window closes and the actions of
     * {@link de.keksuccino.persephone.lifecycle.ClientHooks#onShutdown(Runnable)} run, and it stays FALSE if nothing sent a request before. Use
     * {@link de.keksuccino.persephone.lifecycle.ClientHooks#isShuttingDown()} for that.</p>
     */
    public static boolean isShutDown() {
        return WebOperation.isShutDown();
    }

    /**
     * Tells if a request only failed because it got stopped, by interrupting its thread or because Java exits. That is normal and doesn't have to get logged.
     *
     * <ul>
     *     <li>Only looks at the exception itself and not at its cause. Futures often wrap the real exception into a {@link java.util.concurrent.CompletionException} or
     *     {@link java.util.concurrent.ExecutionException}, so pass its {@code getCause()} then.</li>
     *     <li>Cancelled tasks and progresses cause a {@link java.util.concurrent.CancellationException}, which returns FALSE here.</li>
     *     <li>Only made for failures of Persephone's requests. Timeouts of other code would count as stopped too if they are a {@link java.net.SocketTimeoutException}.</li>
     * </ul>
     */
    public static boolean isStopped(@NotNull Throwable failure) {
        return WebFailures.isStopped(failure);
    }

    private static void logFailure(@NotNull String url, @NotNull IOException failure) {
        if (!WebFailures.isStopped(failure)) LOGGER.error("[PERSEPHONE] Failed to read: {}", WebUrls.hideSecrets(url), failure);
    }

}
