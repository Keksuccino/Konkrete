package de.keksuccino.persephone.level;

import org.jetbrains.annotations.Nullable;
import java.util.Set;

/**
 * Tells the server which topics the client needs from now on. Replaces the ones the client asked for before.
 *
 * @param topics Contains NULL for topics that this version doesn't know.
 */
record LevelTopicsPacket(@Nullable Set<LevelTopic> topics) {
}
