package de.keksuccino.persephone.json;

import com.google.gson.JsonElement;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import de.keksuccino.persephone.properties.PropertyCodec;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;

/**
 * Turns objects into JSON texts and back, with the {@link Codec} of their class.
 */
public final class JsonCodecs {

    private static final Logger LOGGER = LogManager.getLogger();

    private JsonCodecs() {
    }

    /**
     * @return The JSON in a single line.
     * @throws IllegalStateException If the codec can't write the value.
     */
    @NotNull
    public static <T> String write(@NotNull Codec<T> codec, @NotNull T value) {
        return codec.encodeStart(JsonOps.INSTANCE, value).getOrThrow().toString();
    }

    /**
     * @param json Can have comments and missing quotes, because people also write such texts by hand.
     * @param description What the JSON has in it, for the message of the exception, like {@code quest}.
     * @throws IllegalArgumentException If the text is no valid JSON, or if the codec can't read it.
     */
    @NotNull
    public static <T> T read(@NotNull Codec<T> codec, @NotNull String json, @NotNull String description) {
        JsonElement element;
        try {
            element = JsonParser.parseString(json);
        } catch (JsonParseException ex) {
            throw new IllegalArgumentException("No valid JSON (" + description + ")", ex);
        }
        return codec.parse(JsonOps.INSTANCE, element).getOrThrow(error -> new IllegalArgumentException("Can't read the JSON (" + description + "): " + error));
    }

    /**
     * Saves values as JSON in a {@link de.keksuccino.persephone.properties.Property}. If the JSON is broken, that gets logged, and the property keeps its default value.
     *
     * @param description What the JSON has in it, for the log, like {@code quest}.
     */
    @NotNull
    public static <T> PropertyCodec<T> createPropertyCodec(@NotNull Codec<T> codec, @NotNull String description) {
        return PropertyCodec.of(json -> {
            try {
                return read(codec, json, description);
            } catch (IllegalArgumentException ex) {
                LOGGER.error("[PERSEPHONE] Failed to load this JSON ({}): {}", description, json, ex);
                return null;
            }
        }, value -> write(codec, value));
    }

}
