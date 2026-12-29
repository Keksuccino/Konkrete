package de.keksuccino.persephone.placeholder;

import org.jetbrains.annotations.NotNull;

/**
 * Marks code of the current thread that has to read fresh values, instead of values from caches that only exist to make rendering cheaper.
 *
 * <p>Rendering reads the same values every frame, so some caches serve a calculated value again for a short time.
 * Some code changes a value and reads it again right after that, for example a loop whose condition depends on something
 * the loop itself changes. Inside this scope, these caches must not serve old values.</p>
 *
 * <p>Usage, always with try-with-resources, so the scope also gets closed when the code throws:</p>
 * <pre>{@code
 * try (FreshValuesScope ignored = FreshValuesScope.enter()) {
 *     // Always calculates the result again
 *     String value = PlaceholderParser.replacePlaceholders(text);
 * }
 * }</pre>
 *
 * <p>{@link PlaceholderParser} follows this scope, and other caches should too:</p>
 * <ul>
 *     <li><b>Time-based result caches</b>, which serve an already calculated result for some time, must skip their lookup
 *     while {@link #isActive()} returns {@code true}, but still store the fresh result, so rendering keeps profiting from it.</li>
 *     <li><b>Content-only caches</b>, whose entries only depend on the text they belong to and never get outdated
 *     (whether a text contains placeholders, or compiled texts), stay active.</li>
 *     <li>Caches and cooldowns of <b>asynchronous loads</b> (files, downloads, values requested from the server) stay active too.
 *     Skipping them would only start more loads, the value would still arrive later.</li>
 * </ul>
 *
 * <p>Scopes nest: the scope stays active until every {@link #enter()} got closed again. Every thread has its own scope,
 * so a scope in another thread never affects rendering in the main thread, and the other way around.
 * Everything that runs in the thread while the scope is open is inside it, including parses that placeholders start
 * themselves while they get replaced.</p>
 */
public final class FreshValuesScope implements AutoCloseable {

    // One object per thread, which is also the handle enter() returns, so entering and closing never allocates
    private static final ThreadLocal<FreshValuesScope> SCOPES = ThreadLocal.withInitial(FreshValuesScope::new);

    // How many scopes are open in the thread this object belongs to. Only that thread ever reads or writes it.
    private int depth;

    private FreshValuesScope() {
    }

    /**
     * @return If code of the current thread runs inside a fresh-values scope, so time-based result caches must not serve cached values.
     */
    public static boolean isActive() {
        return SCOPES.get().depth > 0;
    }

    /**
     * Opens a fresh-values scope for the current thread. Close it with try-with-resources, in the same thread.
     */
    @NotNull
    public static FreshValuesScope enter() {
        FreshValuesScope scope = SCOPES.get();
        scope.depth++;
        return scope;
    }

    /**
     * Closes the scope opened by the {@link #enter()} call that returned this handle.
     * Call it exactly once per {@link #enter()} and only in the thread that called {@link #enter()}.
     *
     * @throws IllegalStateException If every scope of the thread is already closed.
     */
    @Override
    public void close() {
        if (this.depth <= 0) throw new IllegalStateException("Tried to close a fresh-values scope that is not open");
        this.depth--;
    }

}
