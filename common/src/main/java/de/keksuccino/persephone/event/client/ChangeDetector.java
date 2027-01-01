package de.keksuccino.persephone.event.client;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Objects;

/**
 * Remembers a value and finds out when it changes, for everything that can only get noticed by comparing it after every tick. Has the same rules for all events that use it:
 *
 * <ul>
 *     <li>If the player already is in a world when something starts to listen, the first value there is no change.</li>
 *     <li>After joining a world, the first value is a change without an old value.</li>
 *     <li>Leaving a world is no change. Everything starts from the beginning in the next one.</li>
 * </ul>
 */
final class ChangeDetector<V> {

    private boolean started = false;
    /** If the next value is no change, because the player already was in the world at the start. */
    private boolean ignoresNextValue = false;
    @Nullable
    private Object session;
    @Nullable
    private V value;

    /**
     * Has to get called all the time, also while the player is in no world.
     *
     * @param currentSession A different object after every join, and NULL if the player is in no world.
     * @param currentValue NULL if nobody knows the value right now, which changes nothing. Gets ignored without a session.
     * @return NULL if nothing changed.
     */
    @Nullable
    Change<V> update(@Nullable Object currentSession, @Nullable V currentValue) {
        if (currentSession != this.session) {
            this.ignoresNextValue = !this.started;
            this.session = currentSession;
            this.value = null;
        }
        this.started = true;
        if ((currentSession == null) || (currentValue == null) || currentValue.equals(this.value)) return null;
        V previousValue = this.value;
        this.value = currentValue;
        if (this.ignoresNextValue) {
            this.ignoresNextValue = false;
            return null;
        }
        return new Change<>(previousValue, currentValue);
    }

    /**
     * @param currentSession See {@link #update}.
     * @return The last known value of this session, or NULL if there is none.
     */
    @Nullable
    V getValue(@Nullable Object currentSession) {
        return (currentSession == this.session) ? this.value : null;
    }

    /**
     * @param previous NULL if it's the first value after joining a world.
     */
    record Change<V>(@Nullable V previous, @NotNull V current) {

        Change {
            Objects.requireNonNull(current);
        }

    }

}
