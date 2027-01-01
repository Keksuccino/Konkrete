package de.keksuccino.persephone.event.client;

import de.keksuccino.persephone.event.EventType;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * One source that multiple events share, because the same code notices all of them. It starts with the first listener of any of them, and stops when none of them has listeners anymore.
 *
 * <p>Because of that, the order of these events only depends on that code, and not on which event got its listeners first. That matters for events like leaving one place and entering the next one.</p>
 */
final class SharedSource {

    private final Supplier<Runnable> starter;
    private int activeEvents = 0;
    /** Only exists while the source runs. */
    @Nullable
    private Runnable stop;

    /**
     * @param starter Starts to look for all events, and returns what stops that again. Has the same rules as {@link EventType.Source#start}. Calling {@link EventType#fire} for events without listeners does nothing, so there is no need to check
     *                which ones have some.
     */
    SharedSource(@NotNull Supplier<Runnable> starter) {
        this.starter = Objects.requireNonNull(starter);
    }

    /**
     * Every event needs its own one.
     */
    @NotNull
    <T> EventType.Source<T> forEvent() {
        return event -> {
            this.addEvent();
            return this::removeEvent;
        };
    }

    private synchronized void addEvent() {
        if (this.activeEvents == 0) this.stop = this.starter.get();
        this.activeEvents++;
    }

    private synchronized void removeEvent() {
        this.activeEvents--;
        if ((this.activeEvents > 0) || (this.stop == null)) return;
        Runnable currentStop = this.stop;
        this.stop = null;
        currentStop.run();
    }

}
