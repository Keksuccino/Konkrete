package de.keksuccino.persephone.level.raid;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Decides which {@link RaidEvent}s the players of one raid need, based on the audience of the raid, which are the players that see its raid bar.
 *
 * <p>Players only get tracked while they are subscribed to raids, so the ones that subscribe later still get told about the raid they are in. All methods have to get called in the thread that ticks
 * the raid.</p>
 *
 * @param <P> The players. Has to compare them the same way as the collection of the raid bar does.
 */
final class RaidAudienceTracker<P> {

    /** The subscriptions of all players that know about the raid. */
    private final Map<P, Object> informedPlayers = new LinkedHashMap<>();
    /** Who was there when the raid started. Only has someone until the end of that tick. */
    private final Set<P> startingPlayers = new HashSet<>();
    private boolean awaitingFirstAudience = false;
    /** NULL until the first tick of raids that come from a save, because these can be over already. */
    @Nullable
    private Boolean wasOver;
    @Nullable
    private RaidSnapshot lastSnapshot;

    /**
     * Has to get called for raids that just started, so the players of their first audience count as being there when they started. Never call it for raids from a save.
     */
    void markAsNew() {
        this.awaitingFirstAudience = true;
        this.wasOver = false;
    }

    /**
     * Has to get called every time the raid updated the players of its raid bar.
     */
    void onAudienceUpdated(@NotNull Collection<P> audience) {
        if (!this.awaitingFirstAudience) return;
        this.awaitingFirstAudience = false;
        this.startingPlayers.addAll(audience);
    }

    /**
     * Has to get called at the end of every tick of the raid.
     *
     * @param audience Needs a fast {@code contains}.
     * @param subscriptions Returns the subscription of a player, or NULL if the player has none. If it is another object than before, the player forgot everything in the meantime.
     * @param over If the raid ended in a victory or a defeat.
     * @param snapshot Creates the current state of the raid. Only gets called if someone needs it.
     */
    void onTick(@NotNull Collection<P> audience, @NotNull Function<P, Object> subscriptions, boolean over, boolean victory, @NotNull Supplier<RaidSnapshot> snapshot, @NotNull Sink<P> sink) {
        boolean finishedNow = Boolean.FALSE.equals(this.wasOver) && over;
        this.wasOver = over;
        this.removeMissingPlayers(audience, subscriptions, sink);
        List<P> newPlayers = this.findNewPlayers(audience, subscriptions);
        if (this.informedPlayers.isEmpty() && newPlayers.isEmpty()) {
            this.lastSnapshot = null;
            this.startingPlayers.clear();
            return;
        }
        RaidSnapshot current = snapshot.get();
        if (finishedNow) {
            this.sendToInformed(RaidEvent.Type.FINISHED, current, victory, sink);
        } else if (!current.equals(this.lastSnapshot)) {
            this.sendToInformed(RaidEvent.Type.UPDATED, current, false, sink);
        }
        this.lastSnapshot = current;
        for (P player : newPlayers) {
            this.informedPlayers.put(player, subscriptions.apply(player));
            sink.send(player, this.startingPlayers.contains(player) ? RaidEvent.Type.STARTED : RaidEvent.Type.ENTERED, current, false);
        }
        // For everyone who subscribes later, the raid is one that was already going on
        this.startingPlayers.clear();
    }

    private void removeMissingPlayers(@NotNull Collection<P> audience, @NotNull Function<P, Object> subscriptions, @NotNull Sink<P> sink) {
        Iterator<Map.Entry<P, Object>> iterator = this.informedPlayers.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<P, Object> entry = iterator.next();
            P player = entry.getKey();
            boolean subscribed = subscriptions.apply(player) == entry.getValue();
            if (subscribed && audience.contains(player)) continue;
            iterator.remove();
            if (subscribed) sink.send(player, RaidEvent.Type.LEFT, null, false);
        }
    }

    @NotNull
    private List<P> findNewPlayers(@NotNull Collection<P> audience, @NotNull Function<P, Object> subscriptions) {
        List<P> newPlayers = List.of();
        for (P player : audience) {
            if (this.informedPlayers.containsKey(player) || (subscriptions.apply(player) == null)) continue;
            if (newPlayers.isEmpty()) newPlayers = new ArrayList<>(2);
            newPlayers.add(player);
        }
        return newPlayers;
    }

    private void sendToInformed(@NotNull RaidEvent.Type type, @NotNull RaidSnapshot snapshot, boolean victory, @NotNull Sink<P> sink) {
        for (P player : this.informedPlayers.keySet()) {
            sink.send(player, type, snapshot, victory);
        }
    }

    /**
     * Has to get called when the raid got stopped, which also happens some time after its end.
     */
    void onStopped(@NotNull Sink<P> sink) {
        List<P> players = List.copyOf(this.informedPlayers.keySet());
        this.informedPlayers.clear();
        this.startingPlayers.clear();
        this.awaitingFirstAudience = false;
        this.lastSnapshot = null;
        for (P player : players) {
            sink.send(player, RaidEvent.Type.REMOVED, null, false);
        }
    }

    @FunctionalInterface
    interface Sink<P> {

        /**
         * @param snapshot NULL if the type has none, see {@link RaidEvent.Type#hasSnapshot()}.
         */
        void send(@NotNull P player, @NotNull RaidEvent.Type type, @Nullable RaidSnapshot snapshot, boolean victory);

    }

}
