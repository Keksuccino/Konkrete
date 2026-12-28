package de.keksuccino.persephone.placeholder.placeholders.nbt;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;

/**
 * Remembers the results of a parser, also for invalid texts. Forgets the ones first that nobody needed for the longest time. Not thread-safe.
 */
final class ParsedTexts<T> {

    private final Function<String, T> parser;
    private final Map<String, Optional<T>> results;

    /**
     * @param parser Returns NULL for invalid texts.
     */
    ParsedTexts(int maxTexts, @NotNull Function<String, T> parser) {
        this.parser = parser;
        this.results = new LinkedHashMap<>(16, 0.75F, true) {

            @Override
            protected boolean removeEldestEntry(@NotNull Map.Entry<String, Optional<T>> eldest) {
                return this.size() > maxTexts;
            }

        };
    }

    /**
     * @return NULL if the text is invalid.
     */
    @Nullable
    T get(@NotNull String text) {
        Optional<T> result = this.results.get(text);
        if (result == null) {
            result = Optional.ofNullable(this.parser.apply(text));
            this.results.put(text, result);
        }
        return result.orElse(null);
    }

}
