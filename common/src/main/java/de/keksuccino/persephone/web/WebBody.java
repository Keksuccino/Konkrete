package de.keksuccino.persephone.web;

import com.google.gson.JsonElement;
import de.keksuccino.persephone.file.PathUtils;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublisher;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.function.Consumer;
import java.util.stream.Collectors;

/**
 * The data that gets sent with a {@link WebRequest}. Use {@link MultipartBody} to send multiple files, or files together with form fields.
 */
public final class WebBody {

    private static final Logger LOGGER = LogManager.getLogger();

    private final String contentType;
    private final PublisherFactory publisherFactory;

    WebBody(@NotNull String contentType, @NotNull PublisherFactory publisherFactory) {
        this.contentType = contentType;
        this.publisherFactory = publisherFactory;
    }

    /**
     * Sends any data from the memory.
     *
     * @param data Doesn't get copied, so don't change it until the request is done.
     * @param contentType The type of the data, like {@code image/png}.
     */
    @NotNull
    public static WebBody bytes(byte @NotNull [] data, @NotNull String contentType) {
        return new WebBody(contentType, resources -> HttpRequest.BodyPublishers.ofByteArray(data));
    }

    @NotNull
    public static WebBody text(@NotNull String text) {
        return bytes(text.getBytes(StandardCharsets.UTF_8), "text/plain; charset=utf-8");
    }

    /**
     * Sends an object as JSON. Fields of it that are NULL are missing in the JSON. If the server needs a real {@code null}, use a {@link com.google.gson.JsonObject} with a
     * {@link com.google.gson.JsonNull} in it.
     *
     * @param value A {@link JsonElement}, or any object that Gson can turn into JSON. Text that is JSON already has to get sent with {@link #jsonText(String)}.
     */
    @NotNull
    public static WebBody json(@NotNull Object value) {
        // Gson would leave out all null values of JSON elements
        return jsonText((value instanceof JsonElement element) ? element.toString() : WebContent.GSON.toJson(value));
    }

    /**
     * Sends text that is JSON already. Doesn't check if it is valid.
     */
    @NotNull
    public static WebBody jsonText(@NotNull String json) {
        return bytes(json.getBytes(StandardCharsets.UTF_8), "application/json");
    }

    /**
     * Sends fields like a simple form on a website.
     */
    @NotNull
    public static WebBody form(@NotNull Map<String, String> fields) {
        String form = fields.entrySet().stream().map(field -> WebUrls.encode(field.getKey()) + "=" + WebUrls.encode(field.getValue())).collect(Collectors.joining("&"));
        return bytes(form.getBytes(StandardCharsets.UTF_8), "application/x-www-form-urlencoded");
    }

    /**
     * Sends a file without loading it into the memory. Its type depends on its extension. The file gets opened while sending the request, so it has to stay there until then, and a missing file
     * makes the request fail.
     */
    @NotNull
    public static WebBody file(@NotNull Path file) {
        return new WebBody(ContentType.ofExtension(PathUtils.getExtension(file)).toString(), resources -> publishFile(file, resources));
    }

    @NotNull
    String getContentType() {
        return this.contentType;
    }

    /**
     * @param resources Gets everything that has to get closed when the request is over.
     * @return A new publisher every time, so the body can get sent again if a request gets redirected or tried again.
     */
    @NotNull
    BodyPublisher createPublisher(@NotNull Consumer<Closeable> resources) throws IOException {
        return this.publisherFactory.create(resources);
    }

    /**
     * Java's own publisher for files only closes them if they got sent completely, so on Windows, nobody could delete a file after its upload got cancelled.
     */
    @NotNull
    static BodyPublisher publishFile(@NotNull Path file, @NotNull Consumer<Closeable> resources) throws IOException {
        long size = Files.size(file);
        if (size == 0L) return HttpRequest.BodyPublishers.noBody();
        return HttpRequest.BodyPublishers.fromPublisher(HttpRequest.BodyPublishers.ofInputStream(() -> {
            try {
                InputStream in = Files.newInputStream(file);
                resources.accept(in);
                return in;
            } catch (IOException ex) {
                LOGGER.error("[PERSEPHONE] Failed to open file for upload: {}", file, ex);
                // Makes the request fail
                return null;
            }
        }), size);
    }

    @FunctionalInterface
    interface PublisherFactory {

        @NotNull BodyPublisher create(@NotNull Consumer<Closeable> resources) throws IOException;

    }

}
