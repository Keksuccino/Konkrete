package de.keksuccino.persephone.media.video.vp9.frame;

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import java.util.ArrayDeque;

/**
 * Unused objects of one kind of {@link ParsedState}, shared by all frames of a decoder.
 */
@ApiStatus.Internal
public final class StatePool<T extends ParsedState> {

    private final ParsedState.Factory<T> factory;
    private final ArrayDeque<T> unused = new ArrayDeque<>();

    public StatePool(@NotNull ParsedState.Factory<T> factory) {
        this.factory = factory;
    }

    /**
     * Returns an object with leftovers of an older frame as content. The caller owns one reference to it.
     */
    @NotNull
    public synchronized T acquire() {
        T state = this.unused.pollFirst();
        if (state == null) state = this.factory.create(this);
        state.start();
        return state;
    }

    /**
     * Only for objects that the factory of this pool created.
     */
    @SuppressWarnings("unchecked")
    synchronized void recycle(@NotNull ParsedState state) {
        this.unused.addFirst((T) state);
    }

}
