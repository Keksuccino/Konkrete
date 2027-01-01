package de.keksuccino.persephone.level.raid;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Something that happened to a raid whose raid bar the player sees, see {@link ActiveRaid}.
 *
 * @param raidId The same for all events of a raid. A new one after the server restarted.
 * @param raid The new state of the raid. For {@link Type#LEFT} and {@link Type#REMOVED}, it's the last one that the player saw, or NULL if the client doesn't know it.
 * @param victory If the player's side won. Only has a meaning for {@link Type#FINISHED}.
 */
public record RaidEvent(@NotNull Type type, int raidId, @Nullable RaidSnapshot raid, boolean victory) {

    public enum Type {

        /** The raid started while the player was in its area. */
        STARTED(true),
        /** The player entered the area of a raid that was already going on. */
        ENTERED(true),
        /** The player left the area of a raid that is still going on. */
        LEFT(false),
        /** The raid ended in a victory or a defeat while the player was in its area. The raid bar still stays for about 30 seconds. */
        FINISHED(true),
        /** The state of the raid changed, for example because a wave spawned or a raider died. */
        UPDATED(true),
        /** The raid doesn't exist anymore, so there is no area left to leave. */
        REMOVED(false);

        private final boolean hasSnapshot;

        Type(boolean hasSnapshot) {
            this.hasSnapshot = hasSnapshot;
        }

        /**
         * @return If events of this type always come with a new state of the raid.
         */
        public boolean hasSnapshot() {
            return this.hasSnapshot;
        }

    }

}
