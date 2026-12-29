package de.keksuccino.persephone.placeholder;

import org.jetbrains.annotations.NotNull;

/**
 * Makes the current thread read fresh values instead of cached ones. For code that changes a value and reads it again
 * right after that, for example a loop whose condition depends on something the loop itself changes.
 *
 * <p>Always use it with try-with-resources, so the scope also gets closed when the code throws:</p>
 * <pre>{@code
 * try (FreshValuesScope ignored = FreshValuesScope.enter()) {
 *     // Always calculates the result again
 *     String value = PlaceholderParser.replacePlaceholders(text);
 * }
 * }</pre>
 *
 * <p><b>Never use it for rendering or in every frame.</b> Every text gets parsed completely in here, and some
 * placeholders wait for their value, which blocks the thread.</p>
 *
 * <p>What is fresh inside of the scope, and what isn't:</p>
 * <ul>
 *     <li><b>Texts:</b> {@link PlaceholderParser} always replaces their placeholders again. It still caches the new
 *     results, so rendering gets them too.</li>
 *     <li><b>Local files:</b> Some placeholders, like {@code json} and {@code file_size}, read a changed file right
 *     away. Others, like {@code file_text}, still update it in the background.</li>
 *     <li><b>Web content and values from the server</b> stay cached, because a new one would still arrive later.</li>
 * </ul>
 *
 * <p>Own caches should follow the same rules:</p>
 * <ul>
 *     <li><b>Caches that keep a result for some time</b> must not return it while {@link #isActive()} is true, but
 *     should still store the new one.</li>
 *     <li><b>Caches whose entries never get outdated</b>, like compiled texts, can ignore the scope.</li>
 *     <li><b>Caches that load in the background</b> can ignore it too, because asking again would only start more
 *     loads. If a value can also get loaded right away, do that, like
 *     {@link de.keksuccino.persephone.placeholder.placeholders.PlaceholderFileCache#getFresh(String)}.</li>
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
     * For caches that keep a result for some time. They must not return it while this is true.
     *
     * @return If code of the current thread runs inside a fresh-values scope.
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
