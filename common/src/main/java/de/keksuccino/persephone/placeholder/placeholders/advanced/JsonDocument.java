package de.keksuccino.persephone.placeholder.placeholders.advanced;

import com.jayway.jsonpath.InvalidJsonException;
import com.jayway.jsonpath.JsonPath;
import com.jayway.jsonpath.ReadContext;
import de.keksuccino.persephone.placeholder.BoundedConcurrentCache;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Parsed JSON that remembers everything that already got read from it, because placeholders ask for the same few paths in every frame.
 *
 * <p>Texts of users depend on how the values look, so don't replace this with {@link de.keksuccino.persephone.json.JsonUtils}: objects are {@code {name=value}}, all matches of a path are one JSON array,
 * and {@code null} counts as error.</p>
 */
final class JsonDocument {

    /** Always the same text in every language, because texts of users can check for it. */
    static final String ERROR_TEXT = "§c[error while formatting JSON string]";

    private static final Logger LOGGER = LogManager.getLogger();
    private static final char QUOTE = '"';

    /** NULL if the JSON isn't valid. */
    @Nullable
    private final ReadContext json;
    private final BoundedConcurrentCache<String, String> valuesByPath = new BoundedConcurrentCache<>(256, 1_048_576L, (path, value) -> 64L + path.length() + value.length());

    private JsonDocument(@Nullable ReadContext json) {
        this.json = json;
    }

    /**
     * Never fails. Everything that gets read from invalid JSON is {@link #ERROR_TEXT}.
     */
    @NotNull
    static JsonDocument parse(@NotNull String json) {
        try {
            return new JsonDocument(JsonPath.parse(json));
        } catch (InvalidJsonException | IllegalArgumentException ex) {
            LOGGER.warn("[PERSEPHONE] The JSON for a placeholder isn't valid!", ex);
            return new JsonDocument(null);
        }
    }

    /**
     * @return The value at the path, or {@link #ERROR_TEXT} if there is none.
     */
    @NotNull
    String read(@NotNull String path) {
        if (this.json == null) return ERROR_TEXT;
        String value = this.valuesByPath.get(path);
        if (value == null) {
            value = readValue(this.json, path);
            this.valuesByPath.put(path, value);
        }
        return value;
    }

    @NotNull
    private static String readValue(@NotNull ReadContext json, @NotNull String path) {
        try {
            Object value = json.read(path);
            String text = (value != null) ? value.toString() : ERROR_TEXT;
            if (!text.isEmpty() && (text.charAt(0) == QUOTE) && (text.charAt(text.length() - 1) == QUOTE)) return (text.length() > 1) ? text.substring(1, text.length() - 1) : ERROR_TEXT;
            return text;
        } catch (RuntimeException ex) {
            // The library has a lot of exceptions for paths that aren't valid or don't exist
            LOGGER.warn("[PERSEPHONE] Can't read this path from the JSON for a placeholder: {} ({})", path, ex.getMessage());
            return ERROR_TEXT;
        }
    }

}
