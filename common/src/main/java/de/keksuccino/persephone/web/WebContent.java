package de.keksuccino.persephone.web;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonParseException;
import com.google.gson.Strictness;
import de.keksuccino.persephone.file.FileUtils;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.lang.reflect.Type;
import java.net.URI;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/**
 * The complete answer of a server, loaded into the memory.
 *
 * @param url Where the content really came from, which can be a different URL than the requested one if the server redirected the request.
 * @param etag Identifies this version of the content, or NULL if the server doesn't support that.
 * @param lastModified When the content changed the last time, the way the server wrote it, or NULL if it didn't tell that.
 */
public record WebContent(@NotNull URI url, byte @NotNull [] bytes, @NotNull ContentType contentType, @Nullable String etag, @Nullable String lastModified) {

    // Not strict by default, so it would accept error pages and other text as JSON
    static final Gson GSON = new GsonBuilder().setStrictness(Strictness.STRICT).disableHtmlEscaping().create();

    /**
     * @return Only the information about the content.
     */
    @NotNull
    WebContent withoutBytes() {
        return new WebContent(this.url, new byte[0], this.contentType, this.etag, this.lastModified);
    }

    /**
     * Uses the encoding the server told, or UTF-8 if it didn't tell one. Never fails because of broken characters, they become replacement characters (�).
     */
    @NotNull
    public String text() {
        Charset charset = this.contentType.charset();
        if ((charset != null) && !charset.equals(StandardCharsets.UTF_8)) return new String(this.bytes, charset);
        try {
            // Also takes care of byte order marks
            return FileUtils.readText(new ByteArrayInputStream(this.bytes));
        } catch (IOException ex) {
            throw new IllegalStateException("Reading from the memory can't fail", ex);
        }
    }

    /**
     * @return A mutable list with all lines of the text.
     * @see #text()
     */
    @NotNull
    public List<String> lines() {
        return this.text().lines().collect(Collectors.toCollection(ArrayList::new));
    }

    /**
     * @throws IOException If the content is empty or no valid JSON.
     */
    @NotNull
    public JsonElement json() throws IOException {
        return this.json(JsonElement.class);
    }

    /**
     * Turns JSON into an object.
     *
     * @throws IOException If the content is empty, no valid JSON, or doesn't fit to the type.
     */
    @NotNull
    public <T> T json(@NotNull Type type) throws IOException {
        T value;
        try {
            value = GSON.fromJson(this.text(), type);
        } catch (JsonParseException ex) {
            throw new IOException("The answer has no valid JSON: " + WebUrls.hideSecrets(this.url), ex);
        }
        if (value == null) throw new IOException("The answer has no JSON: " + WebUrls.hideSecrets(this.url));
        return value;
    }

}
