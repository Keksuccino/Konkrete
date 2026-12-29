package de.keksuccino.persephone.web;

import de.keksuccino.persephone.file.PathUtils;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublisher;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Sends files and fields like a form with a file picker on a website. Files don't get loaded into the memory.
 *
 * <pre>{@code
 * WebBody body = new MultipartBody().field("title", "My screenshot").file("image", screenshotFile).build();
 * }</pre>
 */
public final class MultipartBody {

    private static final String LINE_BREAK = "\r\n";

    private final String boundary = "persephone-" + UUID.randomUUID();
    private final List<WebBody.PublisherFactory> parts = new ArrayList<>();

    /**
     * Adds a text, like a text field of the form.
     *
     * @param name The name of the form field that the server expects.
     */
    @NotNull
    public MultipartBody field(@NotNull String name, @NotNull String value) {
        return this.part(name, null, null, resources -> HttpRequest.BodyPublishers.ofString(value));
    }

    /**
     * Adds a file from the drive. The server gets to see its real file name and the type that fits to its extension. The file gets opened while sending the request, so it has to stay there until
     * then.
     *
     * @param name The name of the form field that the server expects, like {@code image}. Not the name of the file.
     */
    @NotNull
    public MultipartBody file(@NotNull String name, @NotNull Path file) {
        return this.part(name, file.getFileName().toString(), ContentType.ofExtension(PathUtils.getExtension(file)).toString(), resources -> WebBody.publishFile(file, resources));
    }

    /**
     * Adds a file that only exists in the memory.
     *
     * @param name The name of the form field that the server expects, like {@code image}. Not the name of the file.
     * @param fileName The name of the file that the server gets to see.
     * @param data Doesn't get copied, so don't change it until the request is done.
     * @param contentType The type of the data, like {@code image/png}.
     */
    @NotNull
    public MultipartBody file(@NotNull String name, @NotNull String fileName, byte @NotNull [] data, @NotNull String contentType) {
        return this.part(name, fileName, contentType, resources -> HttpRequest.BodyPublishers.ofByteArray(data));
    }

    @NotNull
    private MultipartBody part(@NotNull String name, @Nullable String fileName, @Nullable String contentType, @NotNull WebBody.PublisherFactory content) {
        StringBuilder header = new StringBuilder("--").append(this.boundary).append(LINE_BREAK);
        header.append("Content-Disposition: form-data; name=\"").append(escape(name)).append('"');
        if (fileName != null) header.append("; filename=\"").append(escape(fileName)).append('"');
        if (contentType != null) header.append(LINE_BREAK).append("Content-Type: ").append(contentType.replaceAll("[\\r\\n]", ""));
        header.append(LINE_BREAK).append(LINE_BREAK);
        this.parts.add(resources -> HttpRequest.BodyPublishers.ofString(header.toString()));
        this.parts.add(content);
        this.parts.add(resources -> HttpRequest.BodyPublishers.ofString(LINE_BREAK));
        return this;
    }

    /**
     * Same as what browsers do, so names can't end their quotes or add headers.
     */
    @NotNull
    private static String escape(@NotNull String name) {
        return name.replace("\r", "%0D").replace("\n", "%0A").replace("\"", "%22");
    }

    @NotNull
    public WebBody build() {
        List<WebBody.PublisherFactory> allParts = new ArrayList<>(this.parts);
        allParts.add(resources -> HttpRequest.BodyPublishers.ofByteArray(("--" + this.boundary + "--" + LINE_BREAK).getBytes(StandardCharsets.US_ASCII)));
        return new WebBody("multipart/form-data; boundary=" + this.boundary, resources -> {
            BodyPublisher[] publishers = new BodyPublisher[allParts.size()];
            for (int i = 0; i < publishers.length; i++) {
                publishers[i] = allParts.get(i).create(resources);
            }
            return HttpRequest.BodyPublishers.concat(publishers);
        });
    }

}
