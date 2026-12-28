package de.keksuccino.persephone.level;

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.lang.ref.WeakReference;
import java.util.function.Supplier;

/**
 * A value that the server sent, and that is only valid until the player leaves. The server doesn't send anything when the player leaves, so the value remembers when it came and simply doesn't exist
 * anymore after that. Can get read in every thread.
 */
@ApiStatus.Internal
public final class SessionValue<T> {

    private final Supplier<Object> session;
    @Nullable
    private volatile Entry<T> entry;

    /**
     * @param session See {@link LevelTopicClient#getSession()}.
     */
    public SessionValue(@NotNull Supplier<Object> session) {
        this.session = session;
    }

    /**
     * @return NULL if there is no value for the current session.
     */
    @Nullable
    public T get() {
        Entry<T> current = this.entry;
        if (current == null) return null;
        Object currentSession = this.session.get();
        return ((currentSession != null) && (current.session.get() == currentSession)) ? current.value : null;
    }

    /**
     * @param value NULL removes the value.
     */
    public void set(@Nullable T value) {
        Object currentSession = this.session.get();
        this.entry = ((value != null) && (currentSession != null)) ? new Entry<>(new WeakReference<>(currentSession), value) : null;
    }

    private record Entry<T>(@NotNull WeakReference<Object> session, @NotNull T value) {
    }

}
