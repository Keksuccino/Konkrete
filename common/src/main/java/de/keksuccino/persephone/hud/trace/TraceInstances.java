package de.keksuccino.persephone.hud.trace;

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Finds out what an object is that tells apart the things that one method draws, see {@link TraceInstance}.
 */
@ApiStatus.Internal
public interface TraceInstances {

    /** Uses the object that has the method, and looks for an ID in its fields. */
    TraceInstances AUTOMATIC = new AutomaticTraceInstances();

    /**
     * Returns the class of the object, or something else that is always the same for it.
     */
    @NotNull
    String getType(@NotNull Object object);

    /**
     * Returns the ID that the mod gave the object.
     *
     * @return NULL if it has none. Then the {@link #getType(Object) type} and the order have to be enough.
     */
    @Nullable
    String getName(@NotNull Object object);

}
