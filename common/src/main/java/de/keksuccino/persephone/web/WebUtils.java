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
 * Shortcuts for the most common web tasks. Everything here that connects to a server blocks until it is done, so don't use it in the main thread.
 *
 * <ul>
 *     <li>{@link WebRequest} for everything that needs more options, sends data, logs in, or runs in the background.</li>
 *     <li>{@link WebDownload} for downloading files to the drive.</li>
 *     <li>{@link WebCache} for content that gets used often, also in the main thread. {@link WebDiskCache} keeps it for the next launch.</li>
 *     <li>{@link WebUrls} for checking and changing URLs, and {@link LinkOpener} for opening them in the browser.</li>
 *     <li>{@link InternetStatus} for checking if there is an internet connection.</li>
 * </ul>
 */
public final class WebUtils {

    private static final Logger LOGGER = LogManager.getLogger();

    private WebUtils() {
    }

    // ---------------------------------------- Reading ----------------------------------------

    /**
     * Uses the encoding the server told, or UTF-8 if it didn't tell one. The text can have up to 8 MB.
     *
     * @throws IOException If the server doesn't answer or answers with an error.
     */
    @NotNull
    public static String readText(@NotNull String url) throws IOException {
        return WebRequest.get(url).limits(WebLimits.TEXT).fetch(WebResponse::readText);
    }

    /**
     * Like {@link #readText(String)}, but logs failures instead of throwing them.
     *
     * @return The text, or the fallback if it can't get read.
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
     * @return A mutable list with all lines of the text.
     * @see #readText(String)
     */
    @NotNull
    public static List<String> readLines(@NotNull String url) throws IOException {
        return WebRequest.get(url).limits(WebLimits.TEXT).fetch(WebResponse::readLines);
    }

    /**
     * Like {@link #readLines(String)}, but logs failures instead of throwing them.
     *
     * @return The lines, or the fallback if they can't get read.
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
     * @throws IOException If the server doesn't answer, answers with an error, or sends no valid JSON.
     */
    @NotNull
    public static JsonElement readJson(@NotNull String url) throws IOException {
        return WebRequest.get(url).limits(WebLimits.TEXT).header("Accept", "application/json").fetch(WebResponse::readJson);
    }

    /**
     * @param limits How big the content can be and how long loading it can take.
     */
    public static byte @NotNull [] readBytes(@NotNull String url, @NotNull WebLimits limits) throws IOException {
        return WebRequest.get(url).limits(limits).fetch(WebResponse::readBytes);
    }

    /**
     * Opens content that is too big for the memory or gets processed while it loads.
     *
     * @param limits How big the content can be and how long reading it can take. Reading fails if it goes over the limits.
     * @return Has to get closed, which also stops the download if it isn't done.
     * @throws IOException If the server doesn't answer or answers with an error.
     */
    @NotNull
    public static InputStream openStream(@NotNull String url, @NotNull WebLimits limits) throws IOException {
        return WebRequest.get(url).limits(limits).send().requireSuccess().openStream();
    }

    // ---------------------------------------- Status ----------------------------------------

    /**
     * Really asks the server. Use {@link WebUrls#isWebUrl(String)} to only check if a text is a URL.
     *
     * @return If something exists at the URL.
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
     * Stops all requests and downloads of all mods that run right now, so their threads don't have to wait for them anymore. New ones still work.
     */
    public static void stopAllRequests() {
        WebClient.stopAll();
    }

    /**
     * @return If the game is closing. That stops all requests, so their failures are normal then and don't have to get logged.
     */
    public static boolean isShutDown() {
        return WebOperation.isShutDown();
    }

    /**
     * @return If a request only failed because it got stopped, for example with {@link #stopAllRequests()}, by interrupting its thread, or because the game is closing. That is normal and
     * doesn't have to get logged.
     */
    public static boolean isStopped(@NotNull Throwable failure) {
        return WebFailures.isStopped(failure);
    }

    private static void logFailure(@NotNull String url, @NotNull IOException failure) {
        if (!WebFailures.isStopped(failure)) LOGGER.error("[PERSEPHONE] Failed to read: {}", WebUrls.hideSecrets(url), failure);
    }

}
