package de.keksuccino.persephone.properties;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import de.keksuccino.persephone.math.MathUtils;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;

/**
 * Turns values into text for saving them, and back.
 *
 * <pre>{@code
 * PropertyCodec<Identifier> codec = PropertyCodec.of(Identifier::tryParse);
 * }</pre>
 */
public interface PropertyCodec<T> {

    PropertyCodec<String> STRING = of(text -> text);
    /** Ignores upper case and spaces around the word. */
    PropertyCodec<Boolean> BOOLEAN = of(text -> {
        String word = text.trim();
        if (word.equalsIgnoreCase("true")) return Boolean.TRUE;
        return word.equalsIgnoreCase("false") ? Boolean.FALSE : null;
    });
    PropertyCodec<Integer> INTEGER = of(MathUtils::tryParseInt);
    PropertyCodec<Long> LONG = of(MathUtils::tryParseLong);
    /** Also accepts {@code NaN} and infinite numbers, so every float can get saved. */
    PropertyCodec<Float> FLOAT = of(text -> MathUtils.isFloat(text) ? Float.valueOf(text) : null);
    /** Also accepts {@code NaN} and infinite numbers, so every double can get saved. */
    PropertyCodec<Double> DOUBLE = of(text -> MathUtils.isDouble(text) ? Double.valueOf(text) : null);

    /**
     * Turns saved text back into a value. <b>Must never throw an exception for text that isn't valid.</b> With NULL, the property goes back to its default value. With an exception, it keeps the value
     * it has right now, and a {@link de.keksuccino.persephone.properties.types.ManualInputProperty} can throw the exception every time something reads its value.
     *
     * @return NULL if the text is no valid value
     */
    @Nullable
    T decode(@NotNull String text);

    /**
     * Turns a value into the text that gets saved.
     *
     * @return NULL if the value shouldn't get saved
     */
    @Nullable
    String encode(@NotNull T value);

    /**
     * Creates a codec out of two functions.
     *
     * @param decoder returns NULL for text that isn't valid and must not throw an exception, see {@link #decode(String)}
     * @param encoder see {@link #encode(Object)}
     */
    @NotNull
    static <T> PropertyCodec<T> of(@NotNull Function<String, T> decoder, @NotNull Function<T, String> encoder) {
        return new PropertyCodec<>() {

            @Override
            public @Nullable T decode(@NotNull String text) {
                return decoder.apply(text);
            }

            @Override
            public @Nullable String encode(@NotNull T value) {
                return encoder.apply(value);
            }

        };
    }

    /**
     * For values whose {@link Object#toString()} is the text to save.
     *
     * @param decoder returns NULL for text that isn't valid and must not throw an exception, see {@link #decode(String)}. So {@code MathUtils::tryParseInt} works, but {@code Integer::parseInt}
     *                doesn't.
     */
    @NotNull
    static <T> PropertyCodec<T> of(@NotNull Function<String, T> decoder) {
        return of(decoder, Object::toString);
    }

    /**
     * Saves every value as its name. Ignores upper case when it reads names.
     */
    @NotNull
    static <T> PropertyCodec<T> ofNames(@NotNull Collection<T> values, @NotNull Function<T, String> nameGetter) {
        List<T> knownValues = List.copyOf(values);
        return of(text -> {
            for (T value : knownValues) {
                if (nameGetter.apply(value).equalsIgnoreCase(text)) return value;
            }
            return null;
        }, nameGetter);
    }

    /**
     * Saves enum values as their lowercase {@link Enum#name() name}. Ignores upper case when it reads names.
     */
    @NotNull
    static <E extends Enum<E>> PropertyCodec<E> ofEnum(@NotNull Class<E> type) {
        return ofNames(List.of(type.getEnumConstants()), value -> value.name().toLowerCase(Locale.ROOT));
    }

    /**
     * Saves lists as JSON, like {@code ["first","second"]}, so entries can contain every character. Entries that are no valid value get left out when it reads lists.
     */
    @NotNull
    static <E> PropertyCodec<List<E>> ofList(@NotNull PropertyCodec<E> entryCodec) {
        return of(text -> {
            JsonElement json;
            try {
                json = JsonParser.parseString(text);
            } catch (JsonParseException ignored) {
                return null;
            }
            if (!json.isJsonArray()) return null;
            List<E> entries = new ArrayList<>(json.getAsJsonArray().size());
            for (JsonElement element : json.getAsJsonArray()) {
                E entry = element.isJsonPrimitive() ? entryCodec.decode(element.getAsString()) : null;
                if (entry != null) entries.add(entry);
            }
            return List.copyOf(entries);
        }, entries -> {
            JsonArray json = new JsonArray(entries.size());
            for (E entry : entries) {
                String text = entryCodec.encode(entry);
                if (text != null) json.add(text);
            }
            return json.toString();
        });
    }

}
