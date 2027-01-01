package de.keksuccino.persephone.placeholder;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Arrays;
import java.util.Objects;
import java.util.function.Function;

/**
 * Resolves {@code $$name} references, the short way to use variables in texts. {@link PlaceholderParser} does this for every text, with the variables of all mods. Variables that only exist for one text
 * or one thing that runs are {@link LocalVariables}, which get handed over together with the text.
 *
 * <pre>{@code
 * Map<String, String> variables = new ConcurrentHashMap<>();
 * VariableReferences.addSource((text, nameStart) -> {
 *     String name = VariableReferences.findLongestName(text, nameStart, variables.keySet(), Function.identity());
 *     return (name != null) ? new VariableReferences.Reference(name.length(), variables.get(name)) : null;
 * });
 * }</pre>
 *
 * <p>Names can contain every character and can start with other names, like {@code coins} and {@code coins_record}. So the text gets read once from left to right,
 * and at every {@code $$} the longest name that starts right after it wins. {@code $$coins_record} therefore never resolves to the
 * value of {@code coins} followed by {@code _record}, no matter which other names exist or in which order they are stored. The same counts for
 * the variables of different mods, and for local ones. If two mods have a variable with the same name, the source that got added first wins. A local variable with the same name wins over both.</p>
 */
public final class VariableReferences {

    public static final String PREFIX = "$$";

    private static final Object SOURCES_LOCK = new Object();
    private static volatile Sources sources = new Sources(0L, new VariableSource[0]);

    private VariableReferences() {
    }

    // ---------------------------------------- Variables of All Mods ----------------------------------------

    /**
     * Adds variables that people can use as {@code $$name} in the texts of all mods. Call this once while the game starts.
     *
     * <p>If several sources have a variable with the same name, the source that got added first wins. New values of variables show up on their own, as soon as the
     * {@linkplain PlaceholderParser#getCachingDuration() caching duration} of the parser is over.</p>
     */
    public static void addSource(@NotNull VariableSource source) {
        Objects.requireNonNull(source);
        synchronized (SOURCES_LOCK) {
            VariableSource[] changed = Arrays.copyOf(sources.sources(), sources.sources().length + 1);
            changed[changed.length - 1] = source;
            sources = new Sources(sources.revision() + 1L, changed);
        }
        PlaceholderParser.clearCachedResults();
    }

    /**
     * Removes variables that got added with {@link #addSource(VariableSource)}. References to them stay in the texts as they are then.
     *
     * @param source Has to be the same object that got added, so keep it in a field if it's a lambda. Does nothing if it's unknown.
     */
    public static void removeSource(@NotNull VariableSource source) {
        synchronized (SOURCES_LOCK) {
            VariableSource[] changed = Arrays.stream(sources.sources()).filter(other -> other != source).toArray(VariableSource[]::new);
            if (changed.length == sources.sources().length) return;
            sources = new Sources(sources.revision() + 1L, changed);
        }
        PlaceholderParser.clearCachedResults();
    }

    /**
     * Replaces every reference to a variable of a mod with its value. Unknown references stay as they are. {@link PlaceholderParser} already does this for its texts, so
     * this is only for texts that don't get parsed.
     */
    @NotNull
    public static String resolve(@NotNull String text) {
        if (!text.contains(PREFIX)) return text;
        VariableSource[] current = sources.sources();
        return switch (current.length) {
            case 0 -> text;
            // The source resolves the whole text itself, so it can use the same state of its variables for all references
            case 1 -> current[0].resolve(text);
            default -> resolve(text, (in, nameStart) -> find(current, in, nameStart));
        };
    }

    /**
     * Like {@link #resolve(String)}, but with local variables too. At every {@code $$}, the longest name of all variables wins, and the local one if a variable of a mod has the same name.
     *
     * <p>Everything gets resolved at once, so references in values stay as they are, no matter where the values come from.</p>
     */
    @NotNull
    public static String resolve(@NotNull String text, @NotNull LocalVariables variables) {
        if (variables.isEmpty()) return resolve(text);
        VariableSource[] current = sources.sources();
        return resolve(text, (in, nameStart) -> {
            LocalVariables.Variable local = variables.find(in, nameStart);
            Reference shared = find(current, in, nameStart);
            if ((local == null) || ((shared != null) && (shared.nameLength() > local.name().length()))) return shared;
            // Getting a value can run any code, so only the variable that wins gets asked for it
            return new Reference(local.name().length(), local.getValue());
        });
    }

    /**
     * Finds the variable with the longest name that starts at the given index of the text. Doesn't know {@link LocalVariables}.
     *
     * @param nameStart The index right after the {@code $$}.
     * @return NULL if no variable of any mod starts there.
     */
    @Nullable
    public static Reference find(@NotNull String text, int nameStart) {
        return find(sources.sources(), text, nameStart);
    }

    @Nullable
    private static Reference find(@NotNull VariableSource[] sources, @NotNull String text, int nameStart) {
        Reference longest = null;
        for (VariableSource source : sources) {
            Reference reference = source.find(text, nameStart);
            if ((reference != null) && ((longest == null) || (reference.nameLength() > longest.nameLength()))) longest = reference;
        }
        return longest;
    }

    /**
     * Returns another number whenever a variable of any mod changed, see {@link VariableSource#getRevision()}. Read it before resolving references,
     * so a change while they get resolved still shows up as a new number the next time.
     */
    public static long getRevision() {
        Sources current = sources;
        long revision = current.revision();
        for (VariableSource source : current.sources()) {
            revision = (revision * 31L) + source.getRevision();
        }
        return revision;
    }

    // ---------------------------------------- Own References ----------------------------------------

    /**
     * Replaces only the references that the lookup finds, and ignores all other variables. For own {@code $$} references, and for sources that override
     * {@link VariableSource#resolve(String)}.
     *
     * <p>Replacements are not searched for references again. If the lookup finds a reference with NULL as replacement, its {@code $$} and its whole name stay in the
     * text, and the search goes on behind the name.</p>
     *
     * @param lookup Gets asked for the reference at every {@code $$} that is not part of an earlier reference.
     */
    @NotNull
    public static String resolve(@NotNull String text, @NotNull ReferenceLookup lookup) {
        int prefixIndex = text.indexOf(PREFIX);
        StringBuilder resolved = null;
        int copiedUntil = 0;
        while (prefixIndex >= 0) {
            int nameStart = prefixIndex + PREFIX.length();
            Reference reference = lookup.find(text, nameStart);
            if (reference == null) {
                prefixIndex = text.indexOf(PREFIX, prefixIndex + 1);
                continue;
            }
            int nameEnd = nameStart + reference.nameLength();
            if (reference.replacement() != null) {
                if (resolved == null) resolved = new StringBuilder(text.length() + 16);
                resolved.append(text, copiedUntil, prefixIndex).append(reference.replacement());
                copiedUntil = nameEnd;
            }
            prefixIndex = text.indexOf(PREFIX, nameEnd);
        }
        if (resolved == null) return text;
        return resolved.append(text, copiedUntil, text.length()).toString();
    }

    /**
     * Finds the candidate with the longest name that starts at the given index of the text. Empty names never match.
     *
     * @return The candidate, or NULL if no name starts there.
     */
    @Nullable
    public static <T> T findLongestName(@NotNull String text, int nameStart, @NotNull Iterable<T> candidates, @NotNull Function<T, String> nameGetter) {
        T longest = null;
        int longestLength = 0;
        for (T candidate : candidates) {
            String name = nameGetter.apply(candidate);
            if ((name.length() > longestLength) && text.startsWith(name, nameStart)) {
                longest = candidate;
                longestLength = name.length();
            }
        }
        return longest;
    }

    @FunctionalInterface
    public interface ReferenceLookup {

        /**
         * Finds the reference with the longest name that starts at the given index of the text.
         *
         * @param nameStart The index right after the {@code $$}.
         * @return The reference that starts there, or NULL if there is none.
         */
        @Nullable
        Reference find(@NotNull String text, int nameStart);

    }

    /**
     * @param nameLength The length of the reference's name, without the {@code $$}.
     * @param replacement What the reference gets replaced with, or NULL to keep the reference as it is, so something else can still replace it later.
     */
    public record Reference(int nameLength, @Nullable String replacement) {
    }

    /**
     * Never changed after it got published. The revision grows whenever a source gets added or removed.
     */
    private record Sources(long revision, @NotNull VariableSource[] sources) {
    }

}
