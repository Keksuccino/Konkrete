package de.keksuccino.persephone.placeholder.placeholders.advanced;

import de.keksuccino.persephone.placeholder.BoundedConcurrentCache;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * Compiles regular expressions only once, because that takes a lot longer than using them.
 */
final class PatternCache {

    private final BoundedConcurrentCache<String, Optional<Pattern>> patterns = new BoundedConcurrentCache<>(256, 262_144L, (regex, pattern) -> 256L + regex.length());

    /**
     * @return NULL if the regular expression isn't valid.
     */
    @Nullable
    Pattern get(@NotNull String regex) {
        Optional<Pattern> pattern = this.patterns.get(regex);
        if (pattern == null) {
            pattern = compile(regex);
            this.patterns.put(regex, pattern);
        }
        return pattern.orElse(null);
    }

    @NotNull
    private static Optional<Pattern> compile(@NotNull String regex) {
        try {
            return Optional.of(Pattern.compile(regex));
        } catch (PatternSyntaxException ex) {
            return Optional.empty();
        }
    }

}
