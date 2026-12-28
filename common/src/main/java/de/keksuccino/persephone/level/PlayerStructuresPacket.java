package de.keksuccino.persephone.level;

import org.jetbrains.annotations.Nullable;
import java.util.List;

/**
 * Tells a client in which structures its player is. Always contains all of them, not only what changed.
 */
record PlayerStructuresPacket(@Nullable StructurePrecision precision, @Nullable List<String> structures) {
}
