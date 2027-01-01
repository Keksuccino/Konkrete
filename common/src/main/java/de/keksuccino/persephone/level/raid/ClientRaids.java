package de.keksuccino.persephone.level.raid;

import de.keksuccino.persephone.level.SessionValue;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.LinkedHashMap;
import java.util.function.Supplier;

/**
 * Keeps the raids the server told the client about. The active one is the raid whose raid bar appeared last, because the game only shows the one of the closest raid. The others only stay for a
 * moment when walking from one raid into another one.
 */
final class ClientRaids {

    private final SessionValue<LinkedHashMap<Integer, RaidSnapshot>> raids;

    /**
     * @param session See {@link SessionValue}.
     */
    ClientRaids(@NotNull Supplier<Object> session) {
        this.raids = new SessionValue<>(session);
    }

    /**
     * Only gets called in the main thread.
     *
     * @return The same event, but also with the state of the raid if it's gone now.
     */
    @NotNull
    RaidEvent apply(@NotNull RaidEvent event) {
        LinkedHashMap<Integer, RaidSnapshot> current = this.raids.get();
        // Always a new map, because other threads could read the old one right now
        LinkedHashMap<Integer, RaidSnapshot> updated = (current != null) ? new LinkedHashMap<>(current) : new LinkedHashMap<>();
        RaidEvent completeEvent = event;
        switch (event.type()) {
            // Adding it again moves it to the end, which makes it the active one
            case STARTED, ENTERED -> updated.putLast(event.raidId(), event.raid());
            case UPDATED, FINISHED -> updated.put(event.raidId(), event.raid());
            case LEFT, REMOVED -> completeEvent = new RaidEvent(event.type(), event.raidId(), updated.remove(event.raidId()), event.victory());
        }
        this.raids.set(updated);
        return completeEvent;
    }

    /**
     * Gets called when the server told everything about the current raids, also if there are none.
     */
    void markAsKnown() {
        if (this.raids.get() == null) this.raids.set(new LinkedHashMap<>());
    }

    boolean areKnown() {
        return this.raids.get() != null;
    }

    void clear() {
        this.raids.set(null);
    }

    @Nullable
    RaidSnapshot getActive() {
        LinkedHashMap<Integer, RaidSnapshot> current = this.raids.get();
        return ((current != null) && !current.isEmpty()) ? current.lastEntry().getValue() : null;
    }

}
