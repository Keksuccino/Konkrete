package de.keksuccino.persephone.hud.check;

import org.jetbrains.annotations.NotNull;
import java.util.List;

/**
 * One difference between two snapshots of the HUD.
 *
 * @param kind What kind of change it is.
 * @param before The methods it is about in the old snapshot, as class and name without parameters.
 * @param after The methods it is about in the new snapshot.
 * @param text What happened, in one line.
 * @param details More lines about it.
 */
record SnapshotChange(@NotNull Kind kind, @NotNull List<String> before, @NotNull List<String> after, @NotNull String text, @NotNull List<String> details) {

    /** Ordered by how much a change matters for the mapping. */
    enum Kind {

        /** The HUD draws something that it didn't draw before. */
        ADDED,
        /** The HUD doesn't draw something anymore. */
        REMOVED,
        /** The same drawing is in another method now. */
        MOVED,
        /** The order of things is different, or they get called through other methods. */
        REORDERED,
        /** Methods have other parameters now. */
        PARAMETERS,
        /** Only positions, sizes, colors or texts are different. */
        DETAILS

    }

}
